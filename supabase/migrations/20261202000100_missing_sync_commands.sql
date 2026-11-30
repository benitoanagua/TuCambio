-- TuCambio C5/ADR-027: comandos que faltaban para cerrar el ciclo sync.
-- 1) command_unassociate_external_movement: desvincula un movimiento de
--    su operación (espejo de la regla local: prohibido si el movimiento
--    está CONFIRMED). Idempotente por clave.
-- 2) command_update_financial_operation_draft: edición del monto
--    solicitado con expected_version optimista. Solo aplica mientras la
--    operación remota siga en PENDING sin movimientos asociados ni tasa
--    aplicada (equivalente remoto del borrador local); cualquier otra
--    situación es conflicto, no last-write-wins.
-- 3) financial_operations.version: contador optimista del servidor,
--    incrementado por cada edición de borrador remota.
begin;

alter table public.financial_operations
  add column if not exists version integer not null default 1;

create or replace function public.command_unassociate_external_movement(
  p_actor_user_id uuid,
  p_tenant_id uuid,
  p_movement_id uuid,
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
  v_status text;
begin
  v_membership_id := public.assert_financial_command_actor(p_actor_user_id, p_tenant_id, 'operations.operate');
  v_resource_id := public.claim_financial_command(p_tenant_id, p_actor_user_id, 'UNASSOCIATE_EXTERNAL_MOVEMENT', p_idempotency_key, p_request_sha256);
  if v_resource_id is not null then
    return jsonb_build_object('resourceId', v_resource_id, 'replayed', true);
  end if;

  select m.status into v_status
  from public.external_movements m
  where m.tenant_id = p_tenant_id and m.id = p_movement_id
  for update;
  if not found then
    raise exception 'External movement not found in tenant' using errcode = '23503';
  end if;
  if v_status = 'CONFIRMED' then
    raise exception 'A confirmed movement cannot be unassociated' using errcode = '23514';
  end if;

  delete from public.operation_movements om
  where om.tenant_id = p_tenant_id and om.movement_id = p_movement_id;
  if not found then
    raise exception 'External movement is not associated' using errcode = '23503';
  end if;

  perform public.finish_financial_command(p_tenant_id, p_actor_user_id, 'UNASSOCIATE_EXTERNAL_MOVEMENT',
    p_idempotency_key, p_request_sha256, p_movement_id);
  insert into public.financial_domain_events (
    tenant_id, actor_membership_id, actor_user_id, entity_type, entity_id, event_type
  ) values (
    p_tenant_id, v_membership_id, p_actor_user_id, 'MOVEMENT', p_movement_id, 'MOVEMENT_UNASSOCIATED'
  );

  return jsonb_build_object('resourceId', p_movement_id, 'replayed', false);
end;
$$;

create or replace function public.command_update_financial_operation_draft(
  p_actor_user_id uuid,
  p_tenant_id uuid,
  p_operation_id uuid,
  p_requested_amount numeric,
  p_expected_version integer,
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
begin
  v_membership_id := public.assert_financial_command_actor(p_actor_user_id, p_tenant_id, 'operations.operate');
  v_resource_id := public.claim_financial_command(p_tenant_id, p_actor_user_id, 'UPDATE_OPERATION_DRAFT', p_idempotency_key, p_request_sha256);
  if v_resource_id is not null then
    return jsonb_build_object('resourceId', v_resource_id, 'replayed', true);
  end if;

  if p_requested_amount is null or p_requested_amount <= 0 then
    raise exception 'Requested amount must be positive' using errcode = '23514';
  end if;
  if p_expected_version is null or p_expected_version < 1 then
    raise exception 'expected_version must be a positive integer' using errcode = '22023';
  end if;

  select o.status, o.version, o.applied_rate_id, o.source_effective_at
  into v_op
  from public.financial_operations o
  where o.tenant_id = p_tenant_id and o.id = p_operation_id
  for update;
  if not found then
    raise exception 'Financial operation not found in tenant' using errcode = '23503';
  end if;
  if v_op.status <> 'PENDING'
     or v_op.applied_rate_id is not null
     or v_op.source_effective_at is not null then
    raise exception 'Operation is no longer a draft' using errcode = '23514';
  end if;
  if exists (
    select 1 from public.operation_movements om
    where om.tenant_id = p_tenant_id and om.operation_id = p_operation_id
  ) then
    raise exception 'Operation already has associated movements' using errcode = '23514';
  end if;
  if v_op.version <> p_expected_version then
    raise exception 'Operation version conflict' using errcode = '40001';
  end if;

  update public.financial_operations o
  set requested_amount = p_requested_amount,
      updated_at = now(),
      version = o.version + 1
  where o.tenant_id = p_tenant_id and o.id = p_operation_id;

  perform public.finish_financial_command(p_tenant_id, p_actor_user_id, 'UPDATE_OPERATION_DRAFT',
    p_idempotency_key, p_request_sha256, p_operation_id);
  insert into public.financial_domain_events (
    tenant_id, actor_membership_id, actor_user_id, entity_type, entity_id, event_type,
    payload
  ) values (
    p_tenant_id, v_membership_id, p_actor_user_id, 'OPERATION', p_operation_id, 'OPERATION_DRAFT_UPDATED',
    jsonb_build_object('requestedAmount', p_requested_amount, 'version', v_op.version + 1)
  );

  return jsonb_build_object('resourceId', p_operation_id, 'replayed', false);
end;
$$;

revoke all on function public.command_unassociate_external_movement(uuid, uuid, uuid, text, bytea)
  from public, anon, authenticated;
revoke all on function public.command_update_financial_operation_draft(uuid, uuid, uuid, numeric, integer, text, bytea)
  from public, anon, authenticated;

grant execute on function public.command_unassociate_external_movement(uuid, uuid, uuid, text, bytea) to tucambio_backend;
grant execute on function public.command_update_financial_operation_draft(uuid, uuid, uuid, numeric, integer, text, bytea) to tucambio_backend;

commit;
