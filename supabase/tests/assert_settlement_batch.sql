-- M1.11 settlement batch command: un solo pago externo = suma de ítems,
-- reparto por operación con batch_id, errores parciales por ítem,
-- idempotencia por clave y aislamiento de tenant.
begin;

insert into auth.users (id, email) values
  ('68000000-0000-0000-0000-000000000021', 'batch-a@example.test'),
  ('68000000-0000-0000-0000-000000000022', 'batch-b@example.test');

insert into public.tenants (id, name, slug, created_by_user_id) values
  ('69000000-0000-0000-0000-000000000021', 'Batch A', 'batch-a', '68000000-0000-0000-0000-000000000021'),
  ('69000000-0000-0000-0000-000000000022', 'Batch B', 'batch-b', '68000000-0000-0000-0000-000000000022');

insert into public.tenant_memberships (id, tenant_id, user_id) values
  ('6a000000-0000-0000-0000-000000000021', '69000000-0000-0000-0000-000000000021', '68000000-0000-0000-0000-000000000021'),
  ('6a000000-0000-0000-0000-000000000022', '69000000-0000-0000-0000-000000000022', '68000000-0000-0000-0000-000000000022');

insert into public.tenant_roles (id, tenant_id, code, name) values
  ('6b000000-0000-0000-0000-000000000021', '69000000-0000-0000-0000-000000000021', 'batch-admin', 'Batch Admin');

insert into public.tenant_role_capabilities (tenant_id, role_id, capability_code)
select '69000000-0000-0000-0000-000000000021',
       '6b000000-0000-0000-0000-000000000021',
       c.code
from public.capabilities c
where c.code in ('settings.manage', 'rates.manage', 'operations.operate',
                 'movements.verify', 'operations.settle', 'financial.read');

insert into public.membership_roles (tenant_id, membership_id, role_id) values
  ('69000000-0000-0000-0000-000000000021',
   '6a000000-0000-0000-0000-000000000021',
   '6b000000-0000-0000-0000-000000000021');

-- Los comandos son SECURITY DEFINER y la autorización se evalúa por
-- actor/tenant: el grueso del assert corre como propietario para poder
-- verificar las tablas; el rol tucambio_backend (sin grants) se usa solo
-- en la sección final de denegación de DML directo.
do $$
declare
  v_actor uuid := '68000000-0000-0000-0000-000000000021';
  v_actor_b uuid := '68000000-0000-0000-0000-000000000022';
  v_tenant uuid := '69000000-0000-0000-0000-000000000021';
  v_tenant_b uuid := '69000000-0000-0000-0000-000000000022';
  v_pair jsonb;
  v_rate jsonb;
  v_op1 jsonb; v_op1_id uuid;
  v_op2 jsonb; v_op2_id uuid;
  v_op3 jsonb; v_op3_id uuid;
  v_op4 jsonb; v_op4_id uuid;
  v_mov jsonb; v_mov_id uuid;
  v_dst jsonb; v_dst_id uuid;
  v_batch jsonb;
  v_batch_id uuid;
  v_replay jsonb;
  v_denied boolean;
  v_error boolean;
  v_seq int := 0;
begin
  -- Privilegios: solo tucambio_backend ejecuta el comando de lote.
  if has_function_privilege('anon',
       'public.command_pay_settlement_batch(uuid,uuid,uuid[],numeric,text,timestamptz,text,text,text,bytea)', 'EXECUTE')
     or has_function_privilege('authenticated',
       'public.command_pay_settlement_batch(uuid,uuid,uuid[],numeric,text,timestamptz,text,text,text,bytea)', 'EXECUTE') then
    raise exception 'Batch settlement command must not be executable by client roles';
  end if;
  if not has_function_privilege('tucambio_backend',
       'public.command_pay_settlement_batch(uuid,uuid,uuid[],numeric,text,timestamptz,text,text,text,bytea)', 'EXECUTE') then
    raise exception 'Backend role must be able to execute the batch command';
  end if;

  -- Escenario: USD→BOB tasa 6.96. op1=100 USD→696 BOB, op2=50 USD→348 BOB,
  -- op3=50 USD sin destino (ítem con error), op4=50 USD→348 BOB.
  perform public.command_create_tenant_currency(
    v_actor, v_tenant, 'USD', 'Dólar', 2::smallint, 'bt-cur-usd', decode(repeat('e1', 32), 'hex'));
  perform public.command_create_tenant_currency(
    v_actor, v_tenant, 'BOB', 'Boliviano', 2::smallint, 'bt-cur-bob', decode(repeat('e2', 32), 'hex'));
  v_pair := public.command_create_currency_pair(
    v_actor, v_tenant, 'USD', 'BOB', 'bt-pair', decode(repeat('e3', 32), 'hex'));
  perform public.command_create_currency_rate(
    v_actor, v_tenant,
    (v_pair->>'resourceId')::uuid, 6.91, 6.96,
    '2026-01-01T00:00:00Z'::timestamptz, null,
    'bt-rate', decode(repeat('e4', 32), 'hex'));

  -- Helper inline: crea operación + origen confirmado (aplica la tasa).
  -- op1
  v_op1 := public.command_create_financial_operation(
    v_actor, v_tenant, (v_pair->>'resourceId')::uuid, 'USD', 'BOB', 100.00,
    'bt-op-1', decode(repeat('e5', 32), 'hex'));
  v_op1_id := (v_op1->>'resourceId')::uuid;
  v_seq := v_seq + 1;
  v_mov := public.command_create_external_movement(
    v_actor, v_tenant, 'USD', 100.00,
    '2026-06-01T10:00:00Z'::timestamptz, 'DEP-1', 'origen op1',
    'bt-mov-s1', decode(repeat('e6', 32), 'hex'));
  v_mov_id := (v_mov->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op1_id, v_mov_id, 'ORIGIN',
    'bt-as1', decode(repeat('e7', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_mov_id, 'IN_VERIFICATION',
    'bt-t1', decode(repeat('e8', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_mov_id, 'CONFIRMED',
    'bt-t2', decode(repeat('e9', 32), 'hex'));
  v_dst := public.command_create_external_movement(
    v_actor, v_tenant, 'BOB', 696.00, now(), 'PAYOUT-1', 'destino op1',
    'bt-mov-d1', decode(repeat('ea', 32), 'hex'));
  v_dst_id := (v_dst->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op1_id, v_dst_id, 'DESTINATION',
    'bt-ad1', decode(repeat('eb', 32), 'hex'));

  -- op2 (50 USD → 348 BOB)
  v_op2 := public.command_create_financial_operation(
    v_actor, v_tenant, (v_pair->>'resourceId')::uuid, 'USD', 'BOB', 50.00,
    'bt-op-2', decode(repeat('ec', 32), 'hex'));
  v_op2_id := (v_op2->>'resourceId')::uuid;
  v_mov := public.command_create_external_movement(
    v_actor, v_tenant, 'USD', 50.00,
    '2026-06-01T10:00:00Z'::timestamptz, 'DEP-2', 'origen op2',
    'bt-mov-s2', decode(repeat('ed', 32), 'hex'));
  v_mov_id := (v_mov->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op2_id, v_mov_id, 'ORIGIN',
    'bt-as2', decode(repeat('ee', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_mov_id, 'IN_VERIFICATION',
    'bt-t3', decode(repeat('ef', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_mov_id, 'CONFIRMED',
    'bt-t4', decode(repeat('f0', 32), 'hex'));
  v_dst := public.command_create_external_movement(
    v_actor, v_tenant, 'BOB', 348.00, now(), 'PAYOUT-2', 'destino op2',
    'bt-mov-d2', decode(repeat('f1', 32), 'hex'));
  v_dst_id := (v_dst->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op2_id, v_dst_id, 'DESTINATION',
    'bt-ad2', decode(repeat('f2', 32), 'hex'));

  -- op3 (50 USD, SIN movimiento de destino → ítem con error)
  v_op3 := public.command_create_financial_operation(
    v_actor, v_tenant, (v_pair->>'resourceId')::uuid, 'USD', 'BOB', 50.00,
    'bt-op-3', decode(repeat('f3', 32), 'hex'));
  v_op3_id := (v_op3->>'resourceId')::uuid;
  v_mov := public.command_create_external_movement(
    v_actor, v_tenant, 'USD', 50.00,
    '2026-06-01T10:00:00Z'::timestamptz, 'DEP-3', 'origen op3',
    'bt-mov-s3', decode(repeat('f4', 32), 'hex'));
  v_mov_id := (v_mov->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op3_id, v_mov_id, 'ORIGIN',
    'bt-as3', decode(repeat('f5', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_mov_id, 'IN_VERIFICATION',
    'bt-t5', decode(repeat('f6', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_mov_id, 'CONFIRMED',
    'bt-t6', decode(repeat('f7', 32), 'hex'));

  -- op4 (50 USD → 348 BOB, para el lote con error parcial)
  v_op4 := public.command_create_financial_operation(
    v_actor, v_tenant, (v_pair->>'resourceId')::uuid, 'USD', 'BOB', 50.00,
    'bt-op-4', decode(repeat('f8', 32), 'hex'));
  v_op4_id := (v_op4->>'resourceId')::uuid;
  v_mov := public.command_create_external_movement(
    v_actor, v_tenant, 'USD', 50.00,
    '2026-06-01T10:00:00Z'::timestamptz, 'DEP-4', 'origen op4',
    'bt-mov-s4', decode(repeat('f9', 32), 'hex'));
  v_mov_id := (v_mov->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op4_id, v_mov_id, 'ORIGIN',
    'bt-as4', decode(repeat('fa', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_mov_id, 'IN_VERIFICATION',
    'bt-t7', decode(repeat('fb', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_mov_id, 'CONFIRMED',
    'bt-t8', decode(repeat('fc', 32), 'hex'));
  v_dst := public.command_create_external_movement(
    v_actor, v_tenant, 'BOB', 348.00, now(), 'PAYOUT-4', 'destino op4',
    'bt-mov-d4', decode(repeat('fd', 32), 'hex'));
  v_dst_id := (v_dst->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op4_id, v_dst_id, 'DESTINATION',
    'bt-ad4', decode(repeat('fe', 32), 'hex'));

  -- Lote con total incorrecto (1043 ≠ 696+348) → rechazo total.
  v_error := false;
  begin
    perform public.command_pay_settlement_batch(
      v_actor, v_tenant, array[v_op1_id, v_op2_id], 1043.00, 'BOB',
      '2026-06-15T12:00:00Z'::timestamptz, 'PAY-BAD', 'Banco X',
      'bt-batch-bad', decode(repeat('01', 32), 'hex'));
  exception when sqlstate '23514' then
    v_error := true;
  end;
  if not v_error then
    raise exception 'Batch payment not matching the item sum must fail';
  end if;

  -- Lote válido: op1 + op2, pago único 1044 BOB.
  v_batch := public.command_pay_settlement_batch(
    v_actor, v_tenant, array[v_op1_id, v_op2_id], 1044.00, 'BOB',
    '2026-06-15T12:00:00Z'::timestamptz, 'PAY-B1', 'Banco X',
    'bt-batch-1', decode(repeat('02', 32), 'hex'));
  v_batch_id := (v_batch->>'resourceId')::uuid;
  if v_batch->>'replayed' <> 'false' or (v_batch->>'paid')::int <> 2
     or (v_batch->>'errors')::int <> 0 then
    raise exception 'Valid batch must pay both items: %', v_batch;
  end if;
  if not exists (
    select 1 from public.settlement_batches
    where tenant_id = v_tenant and id = v_batch_id
      and amount = 1044.00 and status = 'COMPLETED'
  ) then
    raise exception 'Batch row must record the single external payment';
  end if;
  if (select count(*) from public.settlement_payments
      where tenant_id = v_tenant and batch_id = v_batch_id) <> 2 then
    raise exception 'Batch must create one payment row per operation';
  end if;
  if (select count(*) from public.settlement_payments
      where tenant_id = v_tenant
        and operation_id in (v_op1_id, v_op2_id)
        and amount in (696.00, 348.00)) <> 2 then
    raise exception 'Batch item amounts must come from destination movements';
  end if;
  if (select count(*) from public.financial_operations
      where tenant_id = v_tenant and id in (v_op1_id, v_op2_id)
        and status = 'IN_SETTLEMENT') <> 2 then
    raise exception 'Batch must move paid operations to IN_SETTLEMENT';
  end if;

  -- Replay misma clave+payload → mismo lote, sin duplicar pagos.
  v_replay := public.command_pay_settlement_batch(
    v_actor, v_tenant, array[v_op1_id, v_op2_id], 1044.00, 'BOB',
    '2026-06-15T12:00:00Z'::timestamptz, 'PAY-B1', 'Banco X',
    'bt-batch-1', decode(repeat('02', 32), 'hex'));
  if v_replay->>'replayed' <> 'true'
     or (v_replay->>'resourceId')::uuid <> v_batch_id then
    raise exception 'Batch replay must return the same resource';
  end if;
  if (select count(*) from public.settlement_payments
      where tenant_id = v_tenant and batch_id = v_batch_id) <> 2 then
    raise exception 'Batch replay must not duplicate payments';
  end if;

  -- Misma clave con payload distinto → conflicto de idempotencia.
  v_error := false;
  begin
    perform public.command_pay_settlement_batch(
      v_actor, v_tenant, array[v_op1_id, v_op2_id], 1044.00, 'BOB',
      '2026-06-15T12:00:00Z'::timestamptz, 'PAY-B1-OTRA', 'Banco X',
      'bt-batch-1', decode(repeat('03', 32), 'hex'));
  exception when sqlstate '23505' then
    v_error := true;
  end;
  if not v_error then
    raise exception 'Batch idempotency key reuse with different payload must fail';
  end if;

  -- Lote con error parcial: op3 (sin destino) + op4 (348 BOB).
  -- El pago cubre solo al pendiente (348); op3 se reporta ERROR.
  v_batch := public.command_pay_settlement_batch(
    v_actor, v_tenant, array[v_op3_id, v_op4_id], 348.00, 'BOB',
    '2026-06-15T12:00:00Z'::timestamptz, 'PAY-B2', 'Banco X',
    'bt-batch-2', decode(repeat('04', 32), 'hex'));
  if (v_batch->>'paid')::int <> 1 or (v_batch->>'errors')::int <> 1
     or v_batch->>'status' <> 'COMPLETED_WITH_ERRORS' then
    raise exception 'Partial batch must report per-item results: %', v_batch;
  end if;
  if not exists (
    select 1 from public.settlement_batches
    where tenant_id = v_tenant and id = (v_batch->>'resourceId')::uuid
      and status = 'COMPLETED_WITH_ERRORS'
  ) then
    raise exception 'Batch with item errors must be COMPLETED_WITH_ERRORS';
  end if;
  -- op4 quedó pagada; op3 sigue sin pago (no se perdió ni se inventó).
  if not exists (
    select 1 from public.settlement_payments
    where tenant_id = v_tenant and operation_id = v_op4_id
  ) or exists (
    select 1 from public.settlement_payments
    where tenant_id = v_tenant and operation_id = v_op3_id
  ) then
    raise exception 'Partial batch must pay valid items and skip invalid ones';
  end if;

  -- Reintento con clave nueva sobre ops ya pagadas → sin pendientes.
  v_error := false;
  begin
    perform public.command_pay_settlement_batch(
      v_actor, v_tenant, array[v_op1_id, v_op2_id], 1044.00, 'BOB',
      '2026-06-15T12:00:00Z'::timestamptz, 'PAY-B3', 'Banco X',
      'bt-batch-3', decode(repeat('05', 32), 'hex'));
  exception when sqlstate '23514' then
    v_error := true;
  end;
  if not v_error then
    raise exception 'Batch with only already-paid operations must fail';
  end if;

  -- Aislamiento: el actor del tenant B no puede liquidar en A.
  v_denied := false;
  begin
    perform public.command_pay_settlement_batch(
      v_actor_b, v_tenant, array[v_op1_id], 696.00, 'BOB',
      now(), 'PAY-X', 'Banco Y',
      'bt-batch-x', decode(repeat('06', 32), 'hex'));
  exception when sqlstate '42501' then
    v_denied := true;
  end;
  if not v_denied then
    raise exception 'Cross-tenant batch settlement must be denied';
  end if;

  -- Eventos: un SETTLEMENT_PAYMENT_REGISTERED por ítem pagado.
  if (select count(*) from public.financial_domain_events
      where tenant_id = v_tenant
        and event_type = 'SETTLEMENT_PAYMENT_REGISTERED') <> 3 then
    raise exception 'Batch must emit one payment event per paid item';
  end if;
end;
$$;

-- La tabla de lotes no admite DML directo para el rol backend.
set local role tucambio_backend;

do $$
begin
  begin
    insert into public.settlement_batches (
      tenant_id, amount, currency_code, paid_at,
      external_reference, institution,
      registered_by_membership_id, registered_by_user_id
    ) values (
      '69000000-0000-0000-0000-000000000021', 1.00, 'BOB', now(), 'X', 'Y',
      '6a000000-0000-0000-0000-000000000021',
      '68000000-0000-0000-0000-000000000021'
    );
    raise exception 'Direct insert into settlement_batches must be denied';
  exception when insufficient_privilege then
    null;
  end;
end;
$$;

rollback;
