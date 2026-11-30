-- C6/PR-33: ciclo de negocio completo a nivel de comandos SQL —
-- crear → editar borrador → mover → verificar → liquidar → finalizar,
-- con replay idempotente en los puntos clave. Un solo tenant, un actor
-- con todas las capacidades. Todo dentro de begin/rollback.
begin;

insert into auth.users (id, email) values
  ('68000000-0000-0000-0000-0000000000c1', 'cycle@example.test');

insert into public.tenants (id, name, slug, created_by_user_id) values
  ('69000000-0000-0000-0000-0000000000c1', 'Cycle', 'cycle', '68000000-0000-0000-0000-0000000000c1');

insert into public.tenant_memberships (id, tenant_id, user_id) values
  ('6a000000-0000-0000-0000-0000000000c1', '69000000-0000-0000-0000-0000000000c1', '68000000-0000-0000-0000-0000000000c1');

insert into public.tenant_roles (id, tenant_id, code, name) values
  ('6b000000-0000-0000-0000-0000000000c1', '69000000-0000-0000-0000-0000000000c1', 'cycle-admin', 'Cycle Admin');

insert into public.tenant_role_capabilities (tenant_id, role_id, capability_code)
select '69000000-0000-0000-0000-0000000000c1',
       '6b000000-0000-0000-0000-0000000000c1',
       c.code
from public.capabilities c
where c.code in ('settings.manage', 'rates.manage', 'operations.operate',
                 'movements.verify', 'operations.settle', 'financial.read');

insert into public.membership_roles (tenant_id, membership_id, role_id) values
  ('69000000-0000-0000-0000-0000000000c1',
   '6a000000-0000-0000-0000-0000000000c1',
   '6b000000-0000-0000-0000-0000000000c1');

do $$
declare
  v_actor uuid := '68000000-0000-0000-0000-0000000000c1';
  v_tenant uuid := '69000000-0000-0000-0000-0000000000c1';
  v_pair jsonb;
  v_operation jsonb;
  v_op_id uuid;
  v_draft jsonb;
  v_src jsonb;
  v_src_id uuid;
  v_dst jsonb;
  v_dst_id uuid;
  v_pay jsonb;
  v_fin jsonb;
  v_replay jsonb;
begin
  -- 1) CREAR: catálogo + operación borrador.
  perform public.command_create_tenant_currency(
    v_actor, v_tenant, 'USD', 'US Dollar', 2::smallint, 'cy-usd', decode(repeat('c1', 32), 'hex'));
  perform public.command_create_tenant_currency(
    v_actor, v_tenant, 'BOB', 'Boliviano', 2::smallint, 'cy-bob', decode(repeat('c2', 32), 'hex'));
  v_pair := public.command_create_currency_pair(
    v_actor, v_tenant, 'USD', 'BOB', 'cy-pair', decode(repeat('c3', 32), 'hex'));
  perform public.command_create_currency_rate(
    v_actor, v_tenant, (v_pair->>'resourceId')::uuid, 6.91, 6.96,
    '2026-01-01T00:00:00Z'::timestamptz, null,
    'cy-rate', decode(repeat('c4', 32), 'hex'));
  v_operation := public.command_create_financial_operation(
    v_actor, v_tenant, (v_pair->>'resourceId')::uuid, 'USD', 'BOB', 100.00,
    'cy-op', decode(repeat('c5', 32), 'hex'));
  v_op_id := (v_operation->>'resourceId')::uuid;

  -- Edición de borrador remoto (C5): 100 → 120, expected_version=1.
  v_draft := public.command_update_financial_operation_draft(
    v_actor, v_tenant, v_op_id, 120.00, 1,
    'cy-draft', decode(repeat('c6', 32), 'hex'));
  if (v_draft->>'resourceId')::uuid <> v_op_id then
    raise exception 'draft update must return the operation id';
  end if;

  -- 2) MOVER: movimiento de origen declarado y asociado.
  v_src := public.command_create_external_movement(
    v_actor, v_tenant, 'USD', 120.00,
    '2026-06-01T10:00:00Z'::timestamptz, 'DEP-1', 'depósito origen',
    'cy-mov-src', decode(repeat('c7', 32), 'hex'));
  v_src_id := (v_src->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op_id, v_src_id, 'ORIGIN',
    'cy-assoc-src', decode(repeat('c8', 32), 'hex'));

  -- 3) VERIFICAR: origen IN_VERIFICATION → CONFIRMED (aplica la tasa).
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_src_id, 'IN_VERIFICATION',
    'cy-tr-src-1', decode(repeat('c9', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_src_id, 'CONFIRMED',
    'cy-tr-src-2', decode(repeat('ca', 32), 'hex'));
  if not exists (
    select 1 from public.financial_operations
    where tenant_id = v_tenant and id = v_op_id
      and applied_rate_id is not null
      and applied_rate = 6.91
      and requested_amount = 120.00
  ) then
    raise exception 'Confirmed origin must apply the rate to the edited amount';
  end if;

  -- El borrador ya no es editable tras el avance (C5, expected_version).
  begin
    perform public.command_update_financial_operation_draft(
      v_actor, v_tenant, v_op_id, 130.00, 2,
      'cy-draft-late', decode(repeat('cb', 32), 'hex'));
    raise exception 'draft edit after rate application must fail';
  exception when sqlstate '23514' then
    null;
  end;

  -- 4) DESTINO: movimiento BOB por 120 × 6.91 = 829.20, verificado.
  v_dst := public.command_create_external_movement(
    v_actor, v_tenant, 'BOB', 829.20,
    '2026-06-15T12:00:00Z'::timestamptz, 'PAYOUT-1', 'pago destino',
    'cy-mov-dst', decode(repeat('cc', 32), 'hex'));
  v_dst_id := (v_dst->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    v_actor, v_tenant, v_op_id, v_dst_id, 'DESTINATION',
    'cy-assoc-dst', decode(repeat('cd', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_dst_id, 'IN_VERIFICATION',
    'cy-tr-dst-1', decode(repeat('ce', 32), 'hex'));
  perform public.command_transition_external_movement(
    v_actor, v_tenant, v_dst_id, 'CONFIRMED',
    'cy-tr-dst-2', decode(repeat('cf', 32), 'hex'));

  -- 5) LIQUIDAR: pago + replay idempotente.
  v_pay := public.command_pay_settlement(
    v_actor, v_tenant, v_op_id, 829.20, '2026-06-15T12:30:00Z'::timestamptz,
    'PAY-1', 'Banco X',
    'cy-pay', decode(repeat('d1', 32), 'hex'));
  v_replay := public.command_pay_settlement(
    v_actor, v_tenant, v_op_id, 829.20, '2026-06-15T12:30:00Z'::timestamptz,
    'PAY-1', 'Banco X',
    'cy-pay', decode(repeat('d1', 32), 'hex'));
  if v_replay->>'replayed' <> 'true'
     or (v_replay->>'resourceId')::uuid <> (v_pay->>'resourceId')::uuid then
    raise exception 'pay_settlement replay must return the same resource';
  end if;

  -- 6) FINALIZAR + replay.
  v_fin := public.command_finalize_settlement(
    v_actor, v_tenant, v_op_id, 'cy-fin', decode(repeat('d2', 32), 'hex'));
  v_replay := public.command_finalize_settlement(
    v_actor, v_tenant, v_op_id, 'cy-fin', decode(repeat('d2', 32), 'hex'));
  if v_replay->>'replayed' <> 'true' then
    raise exception 'finalize_settlement replay must be idempotent';
  end if;
  if not exists (
    select 1 from public.financial_operations
    where tenant_id = v_tenant and id = v_op_id and status = 'FINALIZED'
  ) then
    raise exception 'Operation must be FINALIZED';
  end if;

  -- Trazabilidad: eventos de dominio del ciclo completo.
  if (select count(*) from public.financial_domain_events
      where tenant_id = v_tenant
        and event_type in (
          'OPERATION_DRAFT_UPDATED', 'MOVEMENT_ASSOCIATED',
          'SETTLEMENT_PAYMENT_REGISTERED', 'OPERATION_FINALIZED')) < 5 then
    raise exception 'Business cycle must emit its domain events';
  end if;
end;
$$;

rollback;
