-- M1.10 settlement commands: capability checks, tenant isolation,
-- amount/currency matching and idempotent replay.
begin;

insert into auth.users (id, email) values
  ('68000000-0000-0000-0000-000000000011', 'settle-a@example.test'),
  ('68000000-0000-0000-0000-000000000012', 'settle-b@example.test');

insert into public.tenants (id, name, slug, created_by_user_id) values
  ('69000000-0000-0000-0000-000000000011', 'Settle A', 'settle-a', '68000000-0000-0000-0000-000000000011'),
  ('69000000-0000-0000-0000-000000000012', 'Settle B', 'settle-b', '68000000-0000-0000-0000-000000000012');

insert into public.tenant_memberships (id, tenant_id, user_id) values
  ('6a000000-0000-0000-0000-000000000011', '69000000-0000-0000-0000-000000000011', '68000000-0000-0000-0000-000000000011'),
  ('6a000000-0000-0000-0000-000000000012', '69000000-0000-0000-0000-000000000012', '68000000-0000-0000-0000-000000000012');

insert into public.tenant_roles (id, tenant_id, code, name) values
  ('6b000000-0000-0000-0000-000000000011', '69000000-0000-0000-0000-000000000011', 'settle-admin', 'Settle Admin');

insert into public.tenant_role_capabilities (tenant_id, role_id, capability_code)
select '69000000-0000-0000-0000-000000000011',
       '6b000000-0000-0000-0000-000000000011',
       c.code
from public.capabilities c
where c.code in ('settings.manage', 'rates.manage', 'operations.operate',
                 'movements.verify', 'operations.settle', 'financial.read');

insert into public.membership_roles (tenant_id, membership_id, role_id) values
  ('69000000-0000-0000-0000-000000000011',
   '6a000000-0000-0000-0000-000000000011',
   '6b000000-0000-0000-0000-000000000011');

-- Los comandos son SECURITY DEFINER y la autorización se evalúa por
-- actor/tenant, no por el rol de sesión: el grueso del assert corre como
-- propietario para poder verificar las tablas. El rol tucambio_backend
-- (sin grants de tabla por diseño) se usa solo en la sección final de
-- denegación de DML directo.
do $$
declare
  v_actor uuid := '68000000-0000-0000-0000-000000000011';
  v_actor_b uuid := '68000000-0000-0000-0000-000000000012';
  v_tenant uuid := '69000000-0000-0000-0000-000000000011';
  v_tenant_b uuid := '69000000-0000-0000-0000-000000000012';
  v_currency jsonb;
  v_pair jsonb;
  v_rate jsonb;
  v_operation jsonb;
  v_op_id uuid;
  v_source_mov jsonb;
  v_source_mov_id uuid;
  v_dest_mov jsonb;
  v_dest_mov_id uuid;
  v_payment jsonb;
  v_payment_id uuid;
  v_final jsonb;
  v_replay jsonb;
  v_denied boolean;
  v_error boolean;
begin
  -- Privilegios: solo tucambio_backend ejecuta los comandos.
  if has_function_privilege('anon',
       'public.command_pay_settlement(uuid,uuid,uuid,numeric,timestamptz,text,text,text,bytea)', 'EXECUTE')
     or has_function_privilege('authenticated',
       'public.command_pay_settlement(uuid,uuid,uuid,numeric,timestamptz,text,text,text,bytea)', 'EXECUTE')
     or has_function_privilege('anon',
       'public.command_finalize_settlement(uuid,uuid,uuid,text,bytea)', 'EXECUTE')
     or has_function_privilege('authenticated',
       'public.command_finalize_settlement(uuid,uuid,uuid,text,bytea)', 'EXECUTE') then
    raise exception 'Settlement command functions must not be executable by client roles';
  end if;
  if not has_function_privilege('tucambio_backend',
       'public.command_pay_settlement(uuid,uuid,uuid,numeric,timestamptz,text,text,text,bytea)', 'EXECUTE')
     or not has_function_privilege('tucambio_backend',
       'public.command_finalize_settlement(uuid,uuid,uuid,text,bytea)', 'EXECUTE') then
    raise exception 'Backend role must be able to execute settlement commands';
  end if;

  -- Escenario base: USD→BOB, operación 100 USD, tasa 6.96 → destino 696 BOB.
  perform public.command_create_tenant_currency(
    v_actor, v_tenant, 'USD', 'Dólar', 2::smallint, 'st-cur-usd', decode(repeat('a1', 32), 'hex'));
  perform public.command_create_tenant_currency(
    v_actor, v_tenant, 'BOB', 'Boliviano', 2::smallint, 'st-cur-bob', decode(repeat('a2', 32), 'hex'));
  v_pair := public.command_create_currency_pair(
    v_actor, v_tenant, 'USD', 'BOB', 'st-pair', decode(repeat('a3', 32), 'hex'));
  perform public.command_create_currency_rate(
    v_actor, v_tenant,
    (v_pair->>'resourceId')::uuid, 6.91, 6.96,
    '2026-01-01T00:00:00Z'::timestamptz, null,
    'st-rate', decode(repeat('a4', 32), 'hex'));
  v_operation := public.command_create_financial_operation(
    v_actor, v_tenant,
    (v_pair->>'resourceId')::uuid, 'USD', 'BOB', 100.00,
    'st-op', decode(repeat('a5', 32), 'hex'));
  v_op_id := (v_operation->>'resourceId')::uuid;

  v_source_mov := public.command_create_external_movement(
    v_actor, v_tenant, 'USD', 100.00,
    '2026-06-01T10:00:00Z'::timestamptz, 'DEP-1', 'depósito origen',
    'st-mov-src', decode(repeat('a6', 32), 'hex'));
  v_source_mov_id := (v_source_mov->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op_id, v_source_mov_id, 'ORIGIN',
    'st-assoc-src', decode(repeat('a7', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_source_mov_id, 'IN_VERIFICATION',
    'st-tr-src-1', decode(repeat('a8', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_source_mov_id, 'CONFIRMED',
    'st-tr-src-2', decode(repeat('a9', 32), 'hex'));

  -- La confirmación del origen aplicó la tasa: precondición de pago.
  if not exists (
    select 1 from public.financial_operations
    where tenant_id = v_tenant and id = v_op_id and applied_rate_id is not null
  ) then
    raise exception 'Source confirmation did not apply the rate';
  end if;

  -- Pago rechazado sin movimiento de destino asociado.
  v_error := false;
  begin
    perform public.command_pay_settlement(
      v_actor, v_tenant, v_op_id, 696.00, now(), 'PAY-1', 'Banco X',
      'st-pay-early', decode(repeat('b1', 32), 'hex'));
  exception when sqlstate '23503' then
    v_error := true;
  end;
  if not v_error then
    raise exception 'pay_settlement without destination movement must fail';
  end if;

  -- Movimiento de destino declarado y asociado (como hace la app).
  v_dest_mov := public.command_create_external_movement(
    v_actor, v_tenant, 'BOB', 696.00,
    now(), 'PAYOUT-1', 'pago destino',
    'st-mov-dst', decode(repeat('b2', 32), 'hex'));
  v_dest_mov_id := (v_dest_mov->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op_id, v_dest_mov_id, 'DESTINATION',
    'st-assoc-dst', decode(repeat('b3', 32), 'hex'));

  -- Pago con importe distinto al del movimiento declarado → rechazo.
  v_error := false;
  begin
    perform public.command_pay_settlement(
      v_actor, v_tenant, v_op_id, 695.00, now(), 'PAY-1', 'Banco X',
      'st-pay-bad-amount', decode(repeat('b4', 32), 'hex'));
  exception when sqlstate '23514' then
    v_error := true;
  end;
  if not v_error then
    raise exception 'pay_settlement with mismatched amount must fail';
  end if;

  -- Pago válido.
  v_payment := public.command_pay_settlement(
    v_actor, v_tenant, v_op_id, 696.00, '2026-06-15T12:00:00Z'::timestamptz,
    'PAY-1', 'Banco X',
    'st-pay', decode(repeat('b5', 32), 'hex'));
  v_payment_id := (v_payment->>'resourceId')::uuid;
  if v_payment->>'replayed' <> 'false' then
    raise exception 'First pay_settlement must not be a replay';
  end if;

  -- Replay con la misma clave y payload → mismo recurso, sin duplicar.
  v_replay := public.command_pay_settlement(
    v_actor, v_tenant, v_op_id, 696.00, '2026-06-15T12:00:00Z'::timestamptz,
    'PAY-1', 'Banco X',
    'st-pay', decode(repeat('b5', 32), 'hex'));
  if v_replay->>'replayed' <> 'true'
     or (v_replay->>'resourceId')::uuid <> v_payment_id then
    raise exception 'pay_settlement replay must return the same resource';
  end if;
  if (select count(*) from public.settlement_payments
      where tenant_id = v_tenant and operation_id = v_op_id) <> 1 then
    raise exception 'Settlement payment must be unique per operation';
  end if;

  -- Misma clave con payload distinto → conflicto de idempotencia.
  v_error := false;
  begin
    perform public.command_pay_settlement(
      v_actor, v_tenant, v_op_id, 696.00, now(), 'PAY-OTRA', 'Banco X',
      'st-pay', decode(repeat('b6', 32), 'hex'));
  exception when sqlstate '23505' then
    v_error := true;
  end;
  if not v_error then
    raise exception 'Idempotency key reuse with different payload must fail';
  end if;

  -- Segundo pago con clave distinta sobre la misma operación → rechazo.
  v_error := false;
  begin
    perform public.command_pay_settlement(
      v_actor, v_tenant, v_op_id, 696.00, now(), 'PAY-2', 'Banco X',
      'st-pay-2', decode(repeat('b7', 32), 'hex'));
  exception when sqlstate '23505' then
    v_error := true;
  end;
  if not v_error then
    raise exception 'Second settlement payment for the same operation must fail';
  end if;

  -- Finalizar antes de confirmar el destino → rechazo.
  v_error := false;
  begin
    perform public.command_finalize_settlement(
      v_actor, v_tenant, v_op_id, 'st-fin-early', decode(repeat('c1', 32), 'hex'));
  exception when sqlstate '23514' then
    v_error := true;
  end;
  if not v_error then
    raise exception 'finalize_settlement before destination CONFIRMED must fail';
  end if;

  -- Confirmar el destino por el ciclo de transiciones.
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_dest_mov_id, 'IN_VERIFICATION',
    'st-tr-dst-1', decode(repeat('c2', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_dest_mov_id, 'CONFIRMED',
    'st-tr-dst-2', decode(repeat('c3', 32), 'hex'));

  -- Finalización válida → FINALIZED.
  v_final := public.command_finalize_settlement(
    v_actor, v_tenant, v_op_id, 'st-fin', decode(repeat('c4', 32), 'hex'));
  if (v_final->>'resourceId')::uuid <> v_op_id then
    raise exception 'finalize_settlement must return the operation id';
  end if;
  if not exists (
    select 1 from public.financial_operations
    where tenant_id = v_tenant and id = v_op_id and status = 'FINALIZED'
  ) then
    raise exception 'finalize_settlement must mark the operation FINALIZED';
  end if;

  v_replay := public.command_finalize_settlement(
    v_actor, v_tenant, v_op_id, 'st-fin', decode(repeat('c4', 32), 'hex'));
  if v_replay->>'replayed' <> 'true' then
    raise exception 'finalize_settlement replay must be idempotent';
  end if;

  -- Aislamiento: el actor del tenant B no puede pagar ni finalizar en A.
  v_denied := false;
  begin
    perform public.command_pay_settlement(
      v_actor_b, v_tenant, v_op_id, 1.00, now(), 'PAY-X', 'Banco Y',
      'st-pay-x', decode(repeat('d1', 32), 'hex'));
  exception when sqlstate '42501' then
    v_denied := true;
  end;
  if not v_denied then
    raise exception 'Cross-tenant pay_settlement must be denied';
  end if;

  v_denied := false;
  begin
    perform public.command_finalize_settlement(
      v_actor_b, v_tenant_b, v_op_id, 'st-fin-x', decode(repeat('d2', 32), 'hex'));
  exception when sqlstate '23503' then
    v_denied := true;
  when sqlstate '42501' then
    v_denied := true;
  end;
  if not v_denied then
    raise exception 'Cross-tenant finalize_settlement must be denied';
  end if;

  -- Eventos de auditoría emitidos.
  if (select count(*) from public.financial_domain_events
      where tenant_id = v_tenant
        and event_type in ('SETTLEMENT_PAYMENT_REGISTERED', 'OPERATION_FINALIZED')) <> 2 then
    raise exception 'Settlement commands must emit payment and finalization events';
  end if;
end;
$$;

-- La tabla no admite DML directo para el rol backend (sin grants).
set local role tucambio_backend;

do $$
begin
  begin
    insert into public.settlement_payments (
      tenant_id, operation_id, amount, currency_code, paid_at,
      external_reference, institution,
      registered_by_membership_id, registered_by_user_id
    ) values (
      '69000000-0000-0000-0000-000000000011',
      '00000000-0000-0000-0000-000000000000', 1.00, 'BOB', now(), 'X', 'Y',
      '6a000000-0000-0000-0000-000000000011',
      '68000000-0000-0000-0000-000000000011'
    );
    raise exception 'Direct insert into settlement_payments must be denied';
  exception when insufficient_privilege then
    null;
  end;
end;
$$;

rollback;
