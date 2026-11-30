-- TuCambio M1.10: comandos de pago de destino y finalización de
-- liquidación, con paridad de reglas con la app (SettlementUseCases).
--
-- Regla replicada:
--  - registerPayout: la operación debe tener la tasa aplicada (origen
--    confirmado + tasa resuelta = equivalente remoto de EN_LIQUIDACION),
--    exactamente UN pago por operación, institución y referencia
--    obligatorias, pago no futuro (margen de reloj), y un movimiento de
--    destino DECLARED asociado con el mismo importe y moneda.
--  - confirmReceipt: la operación queda FINALIZED solo si el movimiento
--    de destino asociado está CONFIRMED y su importe/moneda coinciden
--    con el pago registrado. La evidencia mínima y las incidencias
--    abiertas siguen siendo regla local hasta la sincronización de
--    evidencias (limitación documentada en ADR-023).
--
-- Los comandos son tenant/actor scoped, capability-checked
-- ('operations.settle'), idempotentes por clave y registran su evento
-- en la misma transacción.

begin;

create table public.settlement_payments (
  id uuid primary key default gen_random_uuid(),
  tenant_id uuid not null,
  operation_id uuid not null,
  amount numeric(38, 18) not null,
  currency_code text not null,
  paid_at timestamptz not null,
  external_reference text,
  institution text not null,
  registered_by_membership_id uuid not null,
  registered_by_user_id uuid not null,
  created_at timestamptz not null default now(),
  constraint settlement_payments_amount_positive check (amount > 0),
  constraint settlement_payments_currency_length check (char_length(currency_code) between 3 and 12),
  constraint settlement_payments_institution_length check (char_length(btrim(institution)) between 1 and 120),
  constraint settlement_payments_reference_length check (
    external_reference is null or char_length(btrim(external_reference)) between 1 and 200
  ),
  constraint settlement_payments_tenant_id_unique unique (tenant_id, id),
  constraint settlement_payments_operation_unique unique (tenant_id, operation_id),
  constraint settlement_payments_operation_fk foreign key (tenant_id, operation_id)
    references public.financial_operations(tenant_id, id) on delete restrict,
  constraint settlement_payments_currency_fk foreign key (tenant_id, currency_code)
    references public.tenant_currencies(tenant_id, code) on delete restrict,
  constraint settlement_payments_author_fk foreign key (tenant_id, registered_by_membership_id, registered_by_user_id)
    references public.tenant_memberships(tenant_id, id, user_id) on delete restrict
);

create index settlement_payments_tenant_created_idx
  on public.settlement_payments(tenant_id, created_at desc);

-- Sin DML directo: solo los comandos SECURITY DEFINER.
alter table public.settlement_payments enable row level security;
revoke all on table public.settlement_payments from anon, authenticated, tucambio_backend;

create or replace function public.command_pay_settlement(
  p_actor_user_id uuid,
  p_tenant_id uuid,
  p_operation_id uuid,
  p_amount numeric,
  p_paid_at timestamptz,
  p_external_reference text,
  p_institution text,
  p_idempotency_key text,
  p_request_sha256 bytea
)
returns jsonb
language plpgsql
security definer
set search_path = pg_catalog, public
as $$
declare
  v_membership_id uuid;
  v_resource_id uuid;
  v_op record;
  v_destination record;
begin
  v_membership_id := public.assert_financial_command_actor(
    p_actor_user_id, p_tenant_id, 'operations.settle'
  );
  v_resource_id := public.claim_financial_command(
    p_tenant_id, p_actor_user_id, 'PAY_SETTLEMENT',
    p_idempotency_key, p_request_sha256
  );
  if v_resource_id is not null then
    return jsonb_build_object('resourceId', v_resource_id, 'replayed', true);
  end if;

  if p_amount is null or p_amount <= 0 then
    raise exception 'Settlement amount must be positive' using errcode = '22023';
  end if;
  if p_paid_at is null or p_paid_at > now() + interval '10 minutes' then
    raise exception 'Settlement paid_at is invalid or in the future' using errcode = '22023';
  end if;
  if p_institution is null or char_length(btrim(p_institution)) = 0
     or char_length(btrim(p_institution)) > 120 then
    raise exception 'Settlement institution is required' using errcode = '22023';
  end if;
  -- Paridad con registerPayout: referencia e institución son obligatorias.
  if p_external_reference is null or char_length(btrim(p_external_reference)) = 0 then
    raise exception 'Settlement reference is required' using errcode = '22023';
  end if;
  if char_length(p_external_reference) > 200 then
    raise exception 'Settlement reference is too long' using errcode = '22023';
  end if;

  select o.id, o.status, o.target_currency_code, o.applied_rate_id
    into v_op
  from public.financial_operations o
  where o.tenant_id = p_tenant_id and o.id = p_operation_id
  for update;

  if not found then
    raise exception 'Financial operation not found in tenant' using errcode = '23503';
  end if;
  if v_op.status in ('FINALIZED', 'CANCELLED', 'EXPIRED', 'REJECTED') then
    raise exception 'Financial operation is closed for settlement' using errcode = '23514';
  end if;
  -- Equivalente remoto de EN_LIQUIDACION: la tasa quedó aplicada cuando el
  -- movimiento de origen se confirmó (ver capture_verified_source_amount).
  if v_op.applied_rate_id is null then
    raise exception 'Operation has no applied rate; source is not confirmed' using errcode = '23514';
  end if;
  if exists (
    select 1 from public.settlement_payments sp
    where sp.tenant_id = p_tenant_id and sp.operation_id = p_operation_id
  ) then
    raise exception 'Settlement payment already registered for operation' using errcode = '23505';
  end if;

  -- El movimiento de destino declarado (creado y asociado por los
  -- comandos existentes) debe existir y coincidir en importe/moneda.
  select m.id, m.amount, m.currency_code, m.status
    into v_destination
  from public.operation_movements om
  join public.external_movements m
    on m.tenant_id = om.tenant_id and m.id = om.movement_id
  where om.tenant_id = p_tenant_id
    and om.operation_id = p_operation_id
    and om.movement_role = 'DESTINATION';

  if not found then
    raise exception 'Operation has no associated destination movement' using errcode = '23503';
  end if;
  if v_destination.currency_code <> v_op.target_currency_code
     or v_destination.amount <> p_amount then
    raise exception 'Destination movement does not match the settlement amount' using errcode = '23514';
  end if;

  insert into public.settlement_payments (
    tenant_id, operation_id, amount, currency_code, paid_at,
    external_reference, institution,
    registered_by_membership_id, registered_by_user_id
  ) values (
    p_tenant_id, p_operation_id, p_amount, v_op.target_currency_code,
    p_paid_at, nullif(btrim(p_external_reference), ''), btrim(p_institution),
    v_membership_id, p_actor_user_id
  ) returning id into v_resource_id;

  update public.financial_operations
  set status = 'IN_SETTLEMENT', updated_at = now()
  where tenant_id = p_tenant_id and id = p_operation_id
    and status <> 'IN_SETTLEMENT';

  perform public.finish_financial_command(
    p_tenant_id, p_actor_user_id, 'PAY_SETTLEMENT',
    p_idempotency_key, p_request_sha256, v_resource_id
  );

  insert into public.financial_domain_events (
    tenant_id, actor_membership_id, actor_user_id,
    entity_type, entity_id, event_type, payload
  ) values (
    p_tenant_id, v_membership_id, p_actor_user_id,
    'OPERATION', p_operation_id, 'SETTLEMENT_PAYMENT_REGISTERED',
    jsonb_build_object(
      'paymentId', v_resource_id,
      'amount', p_amount,
      'currency', v_op.target_currency_code,
      'destinationMovementId', v_destination.id
    )
  );

  return jsonb_build_object('resourceId', v_resource_id, 'replayed', false);
end;
$$;

create or replace function public.command_finalize_settlement(
  p_actor_user_id uuid,
  p_tenant_id uuid,
  p_operation_id uuid,
  p_idempotency_key text,
  p_request_sha256 bytea
)
returns jsonb
language plpgsql
security definer
set search_path = pg_catalog, public
as $$
declare
  v_membership_id uuid;
  v_resource_id uuid;
  v_op record;
  v_payment record;
  v_destination record;
begin
  v_membership_id := public.assert_financial_command_actor(
    p_actor_user_id, p_tenant_id, 'operations.settle'
  );
  v_resource_id := public.claim_financial_command(
    p_tenant_id, p_actor_user_id, 'FINALIZE_SETTLEMENT',
    p_idempotency_key, p_request_sha256
  );
  if v_resource_id is not null then
    return jsonb_build_object('resourceId', v_resource_id, 'replayed', true);
  end if;

  select o.id, o.status, o.target_currency_code
    into v_op
  from public.financial_operations o
  where o.tenant_id = p_tenant_id and o.id = p_operation_id
  for update;

  if not found then
    raise exception 'Financial operation not found in tenant' using errcode = '23503';
  end if;
  if v_op.status = 'FINALIZED' then
    -- Ya finalizada por otro camino: el comando es idempotente por clave,
    -- pero una segunda clave sobre una op FINALIZED es un conflicto.
    raise exception 'Financial operation is already finalized' using errcode = '23505';
  end if;
  if v_op.status <> 'IN_SETTLEMENT' then
    raise exception 'Operation is not in settlement' using errcode = '23514';
  end if;

  select sp.id, sp.amount, sp.currency_code
    into v_payment
  from public.settlement_payments sp
  where sp.tenant_id = p_tenant_id and sp.operation_id = p_operation_id;

  if not found then
    raise exception 'Settlement payment not registered for operation' using errcode = '23503';
  end if;

  -- Regla de confirmReceipt: el movimiento de destino CONFIRMED con
  -- importe y moneda coincidentes con el pago es requisito de cierre.
  select m.id, m.amount, m.currency_code, m.status
    into v_destination
  from public.operation_movements om
  join public.external_movements m
    on m.tenant_id = om.tenant_id and m.id = om.movement_id
  where om.tenant_id = p_tenant_id
    and om.operation_id = p_operation_id
    and om.movement_role = 'DESTINATION';

  if not found then
    raise exception 'Operation has no associated destination movement' using errcode = '23503';
  end if;
  if v_destination.status <> 'CONFIRMED' then
    raise exception 'Destination movement is not confirmed' using errcode = '23514';
  end if;
  if v_destination.currency_code <> v_op.target_currency_code
     or v_destination.amount <> v_payment.amount then
    raise exception 'Confirmed destination does not match the settlement payment' using errcode = '23514';
  end if;

  update public.financial_operations
  set status = 'FINALIZED', updated_at = now()
  where tenant_id = p_tenant_id and id = p_operation_id;

  perform public.finish_financial_command(
    p_tenant_id, p_actor_user_id, 'FINALIZE_SETTLEMENT',
    p_idempotency_key, p_request_sha256, p_operation_id
  );

  insert into public.financial_domain_events (
    tenant_id, actor_membership_id, actor_user_id,
    entity_type, entity_id, event_type, payload
  ) values (
    p_tenant_id, v_membership_id, p_actor_user_id,
    'OPERATION', p_operation_id, 'OPERATION_FINALIZED',
    jsonb_build_object(
      'paymentId', v_payment.id,
      'destinationMovementId', v_destination.id,
      'confirmedAmount', v_destination.amount
    )
  );

  v_resource_id := p_operation_id;
  return jsonb_build_object('resourceId', v_resource_id, 'replayed', false);
end;
$$;

revoke all on function public.command_pay_settlement(uuid, uuid, uuid, numeric, timestamptz, text, text, text, bytea)
  from public, anon, authenticated;
revoke all on function public.command_finalize_settlement(uuid, uuid, uuid, text, bytea)
  from public, anon, authenticated;

grant execute on function public.command_pay_settlement(uuid, uuid, uuid, numeric, timestamptz, text, text, text, bytea)
  to tucambio_backend;
grant execute on function public.command_finalize_settlement(uuid, uuid, uuid, text, bytea)
  to tucambio_backend;

commit;
