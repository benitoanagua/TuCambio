-- TuCambio M1.11: liquidación por lote en el servidor (C2), con paridad
-- de reglas con SettlementUseCases.processBatch de la app.
--
-- Regla replicada:
--  - UN solo pago externo cuyo importe es exactamente la suma de los
--    importes de destino de las operaciones pendientes del lote.
--  - Reparto por operación con una fila settlement_payments por ítem
--    (batch_id), nunca con pagos sintéticos: cada fila referencia el
--    movimiento de destino real declarado y asociado.
--  - Errores parciales: cada ítem se procesa en su propio subbloque
--    (savepoint implícito de PL/pgSQL); un ítem inválido se reporta en
--    el resultado sin abortar los demás ni perder operaciones.
--  - Reintento idempotente: misma clave + mismo hash = replay del
--    resultado almacenado; una clave nueva sobre operaciones ya pagadas
--    las reporta como OMITIDA (ya liquidadas) y exige que el total
--    siga coincidiendo con los pendientes.
--
-- Los comandos son tenant/actor scoped, capability-checked
-- ('operations.settle'), idempotentes por clave y registran su evento
-- en la misma transacción.

begin;

-- Pago externo único del lote (hecho bancario) y su estado agregado.
create table public.settlement_batches (
  id uuid primary key default gen_random_uuid(),
  tenant_id uuid not null,
  amount numeric(38, 18) not null,
  currency_code text not null,
  paid_at timestamptz not null,
  external_reference text not null,
  institution text not null,
  status text not null default 'COMPLETED'
    check (status in ('COMPLETED', 'COMPLETED_WITH_ERRORS')),
  registered_by_membership_id uuid not null,
  registered_by_user_id uuid not null,
  created_at timestamptz not null default now(),
  constraint settlement_batches_amount_positive check (amount > 0),
  constraint settlement_batches_currency_length check (char_length(currency_code) between 3 and 12),
  constraint settlement_batches_institution_length check (char_length(btrim(institution)) between 1 and 120),
  constraint settlement_batches_reference_length check (char_length(btrim(external_reference)) between 1 and 200),
  constraint settlement_batches_tenant_id_unique unique (tenant_id, id),
  constraint settlement_batches_currency_fk foreign key (tenant_id, currency_code)
    references public.tenant_currencies(tenant_id, code) on delete restrict,
  constraint settlement_batches_author_fk foreign key (tenant_id, registered_by_membership_id, registered_by_user_id)
    references public.tenant_memberships(tenant_id, id, user_id) on delete restrict
);

create index settlement_batches_tenant_created_idx
  on public.settlement_batches(tenant_id, created_at desc);

alter table public.settlement_batches enable row level security;
revoke all on table public.settlement_batches from anon, authenticated, tucambio_backend;

-- Cada pago por operación puede pertenecer a un lote (null = pago individual).
alter table public.settlement_payments
  add column batch_id uuid,
  add constraint settlement_payments_batch_fk foreign key (tenant_id, batch_id)
    references public.settlement_batches(tenant_id, id) on delete restrict;

create index settlement_payments_batch_idx
  on public.settlement_payments(tenant_id, batch_id)
  where batch_id is not null;

create or replace function public.command_pay_settlement_batch(
  p_actor_user_id uuid,
  p_tenant_id uuid,
  p_operation_ids uuid[],
  p_amount numeric,
  p_currency_code text,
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
  v_batch_id uuid;
  v_op_id uuid;
  v_op record;
  v_destination record;
  v_payment_id uuid;
  v_items jsonb := '[]'::jsonb;
  v_expected numeric := 0;
  v_pending int := 0;
  v_pending_ids uuid[] := '{}';
  v_paid int := 0;
  v_errors int := 0;
  v_skipped int := 0;
  v_item record;
  v_status text;
begin
  v_membership_id := public.assert_financial_command_actor(
    p_actor_user_id, p_tenant_id, 'operations.settle'
  );
  v_batch_id := public.claim_financial_command(
    p_tenant_id, p_actor_user_id, 'PAY_SETTLEMENT_BATCH',
    p_idempotency_key, p_request_sha256
  );
  if v_batch_id is not null then
    return jsonb_build_object('resourceId', v_batch_id, 'replayed', true);
  end if;

  -- Validación del pago externo único (mismas reglas que el pago individual;
  -- en el lote referencia e institución son siempre obligatorias).
  if p_operation_ids is null or cardinality(p_operation_ids) = 0 then
    raise exception 'Settlement batch requires at least one operation' using errcode = '22023';
  end if;
  if (select count(distinct x) from unnest(p_operation_ids) as x) <> cardinality(p_operation_ids) then
    raise exception 'Settlement batch contains duplicate operations' using errcode = '22023';
  end if;
  if p_amount is null or p_amount <= 0 then
    raise exception 'Settlement amount must be positive' using errcode = '22023';
  end if;
  if p_currency_code is null or char_length(p_currency_code) not between 3 and 12 then
    raise exception 'Settlement currency is required' using errcode = '22023';
  end if;
  if p_paid_at is null or p_paid_at > now() + interval '10 minutes' then
    raise exception 'Settlement paid_at is invalid or in the future' using errcode = '22023';
  end if;
  if p_institution is null or char_length(btrim(p_institution)) = 0
     or char_length(btrim(p_institution)) > 120 then
    raise exception 'Settlement institution is required' using errcode = '22023';
  end if;
  if p_external_reference is null or char_length(btrim(p_external_reference)) = 0 then
    raise exception 'Settlement reference is required' using errcode = '22023';
  end if;
  if char_length(p_external_reference) > 200 then
    raise exception 'Settlement reference is too long' using errcode = '22023';
  end if;

  -- Fase 1: clasificación y total esperado, en orden determinista de ids
  -- para evitar interbloqueos. Los ítems no pagables se reportan como
  -- ERROR y quedan fuera de la suma; los ya pagados como OMITIDA.
  for v_op_id in
    select distinct x as id from unnest(p_operation_ids) as x order by x
  loop
    v_item := null;
    select o.id, o.status, o.target_currency_code, o.applied_rate_id
      into v_op
    from public.financial_operations o
    where o.tenant_id = p_tenant_id and o.id = v_op_id
    for update;

    if not found then
      v_items := v_items || jsonb_build_object(
        'operationId', v_op_id, 'status', 'ERROR',
        'error', 'Financial operation not found in tenant');
      v_errors := v_errors + 1;
      continue;
    end if;
    if v_op.status in ('FINALIZED', 'CANCELLED', 'EXPIRED', 'REJECTED') then
      v_items := v_items || jsonb_build_object(
        'operationId', v_op_id, 'status', 'ERROR',
        'error', 'Financial operation is closed for settlement');
      v_errors := v_errors + 1;
      continue;
    end if;
    if v_op.applied_rate_id is null then
      v_items := v_items || jsonb_build_object(
        'operationId', v_op_id, 'status', 'ERROR',
        'error', 'Operation has no applied rate; source is not confirmed');
      v_errors := v_errors + 1;
      continue;
    end if;
    if exists (
      select 1 from public.settlement_payments sp
      where sp.tenant_id = p_tenant_id and sp.operation_id = v_op_id
    ) then
      v_items := v_items || jsonb_build_object(
        'operationId', v_op_id, 'status', 'OMITIDA');
      v_skipped := v_skipped + 1;
      continue;
    end if;

    select m.id, m.amount, m.currency_code, m.status
      into v_destination
    from public.operation_movements om
    join public.external_movements m
      on m.tenant_id = om.tenant_id and m.id = om.movement_id
    where om.tenant_id = p_tenant_id
      and om.operation_id = v_op_id
      and om.movement_role = 'DESTINATION';

    if not found then
      v_items := v_items || jsonb_build_object(
        'operationId', v_op_id, 'status', 'ERROR',
        'error', 'Operation has no associated destination movement');
      v_errors := v_errors + 1;
      continue;
    end if;
    if v_destination.currency_code <> v_op.target_currency_code
       or v_destination.currency_code <> p_currency_code then
      v_items := v_items || jsonb_build_object(
        'operationId', v_op_id, 'status', 'ERROR',
        'error', 'Destination movement currency does not match the batch payment');
      v_errors := v_errors + 1;
      continue;
    end if;

    v_expected := v_expected + v_destination.amount;
    v_pending := v_pending + 1;
    v_pending_ids := v_pending_ids || v_op_id;
  end loop;

  -- El pago único debe igualar exactamente la suma de los pendientes.
  if v_pending = 0 then
    raise exception 'Settlement batch has no payable operations' using errcode = '23514';
  end if;
  if p_amount <> v_expected then
    raise exception 'Batch payment % does not match the sum of items %',
      p_amount, v_expected using errcode = '23514';
  end if;

  -- Hecho externo único del lote.
  insert into public.settlement_batches (
    tenant_id, amount, currency_code, paid_at,
    external_reference, institution, status,
    registered_by_membership_id, registered_by_user_id
  ) values (
    p_tenant_id, p_amount, p_currency_code, p_paid_at,
    btrim(p_external_reference), btrim(p_institution), 'COMPLETED',
    v_membership_id, p_actor_user_id
  ) returning id into v_batch_id;

  -- Fase 2: reparto por operación pendiente, cada ítem en su propio
  -- subbloque para que un fallo no aborte a los demás (savepoint
  -- implícito de EXCEPTION). Los ERROR/OMITIDA de fase 1 no se reintentan.
  for v_item in
    select x as id from unnest(v_pending_ids) as x order by x
  loop
    begin
      -- Releer bajo el lock de fase 1 ya tomado; si otra vía registró el
      -- pago entre medias, el unique(tenant_id, operation_id) lo rechaza.
      select o.id, o.status, o.target_currency_code
        into v_op
      from public.financial_operations o
      where o.tenant_id = p_tenant_id and o.id = v_item.id
      for update;

      if v_op.status in ('FINALIZED', 'CANCELLED', 'EXPIRED', 'REJECTED') then
        raise exception 'Financial operation is closed for settlement' using errcode = '23514';
      end if;

      select m.id, m.amount, m.currency_code
        into v_destination
      from public.operation_movements om
      join public.external_movements m
        on m.tenant_id = om.tenant_id and m.id = om.movement_id
      where om.tenant_id = p_tenant_id
        and om.operation_id = v_item.id
        and om.movement_role = 'DESTINATION';

      if not found then
        raise exception 'Operation has no associated destination movement' using errcode = '23503';
      end if;
      if v_destination.currency_code <> v_op.target_currency_code then
        raise exception 'Destination movement does not match the operation currency' using errcode = '23514';
      end if;

      insert into public.settlement_payments (
        tenant_id, operation_id, amount, currency_code, paid_at,
        external_reference, institution, batch_id,
        registered_by_membership_id, registered_by_user_id
      ) values (
        p_tenant_id, v_item.id, v_destination.amount, v_op.target_currency_code,
        p_paid_at, btrim(p_external_reference), btrim(p_institution), v_batch_id,
        v_membership_id, p_actor_user_id
      ) returning id into v_payment_id;

      update public.financial_operations
      set status = 'IN_SETTLEMENT', updated_at = now()
      where tenant_id = p_tenant_id and id = v_item.id
        and status <> 'IN_SETTLEMENT';

      insert into public.financial_domain_events (
        tenant_id, actor_membership_id, actor_user_id,
        entity_type, entity_id, event_type, payload
      ) values (
        p_tenant_id, v_membership_id, p_actor_user_id,
        'OPERATION', v_item.id, 'SETTLEMENT_PAYMENT_REGISTERED',
        jsonb_build_object(
          'paymentId', v_payment_id,
          'batchId', v_batch_id,
          'amount', v_destination.amount,
          'currency', v_op.target_currency_code,
          'destinationMovementId', v_destination.id
        )
      );

      v_items := v_items || jsonb_build_object(
        'operationId', v_item.id, 'status', 'LIQUIDADA',
        'paymentId', v_payment_id);
      v_paid := v_paid + 1;
    exception when others then
      v_items := v_items || jsonb_build_object(
        'operationId', v_item.id, 'status', 'ERROR',
        'error', sqlerrm);
      v_errors := v_errors + 1;
    end;
  end loop;

  -- Los ítems ya clasificados en fase 1 (ERROR/OMITIDA) también cuentan
  -- en el resultado; los pendientes que fallaron en fase 2 se marcan.
  v_status := case when v_errors > 0 then 'COMPLETED_WITH_ERRORS' else 'COMPLETED' end;
  update public.settlement_batches
  set status = v_status
  where tenant_id = p_tenant_id and id = v_batch_id;

  perform public.finish_financial_command(
    p_tenant_id, p_actor_user_id, 'PAY_SETTLEMENT_BATCH',
    p_idempotency_key, p_request_sha256, v_batch_id
  );

  return jsonb_build_object(
    'resourceId', v_batch_id,
    'replayed', false,
    'status', v_status,
    'paid', v_paid,
    'errors', v_errors,
    'skipped', v_skipped,
    'items', v_items
  );
end;
$$;

revoke all on function public.command_pay_settlement_batch(uuid, uuid, uuid[], numeric, text, timestamptz, text, text, text, bytea)
  from public, anon, authenticated;

grant execute on function public.command_pay_settlement_batch(uuid, uuid, uuid[], numeric, text, timestamptz, text, text, text, bytea)
  to tucambio_backend;

commit;
