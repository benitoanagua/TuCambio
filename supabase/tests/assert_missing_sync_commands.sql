-- C5/ADR-027: desasociación remota y edición de borrador con
-- expected_version. Mismo fixture base que assert_financial_commands.
begin;

insert into auth.users (id, email) values
  ('68000000-0000-0000-0000-000000000001', 'commands-a@example.test'),
  ('68000000-0000-0000-0000-000000000002', 'commands-b@example.test');

insert into public.tenants (id, name, slug, created_by_user_id) values
  ('69000000-0000-0000-0000-000000000001', 'Commands A', 'commands-a', '68000000-0000-0000-0000-000000000001'),
  ('69000000-0000-0000-0000-000000000002', 'Commands B', 'commands-b', '68000000-0000-0000-0000-000000000002');

insert into public.tenant_memberships (id, tenant_id, user_id) values
  ('6a000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001', '68000000-0000-0000-0000-000000000001'),
  ('6a000000-0000-0000-0000-000000000002', '69000000-0000-0000-0000-000000000002', '68000000-0000-0000-0000-000000000002');

insert into public.tenant_roles (id, tenant_id, code, name) values
  ('6b000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001', 'financial-admin', 'Financial Admin');

insert into public.tenant_role_capabilities (tenant_id, role_id, capability_code)
select '69000000-0000-0000-0000-000000000001',
       '6b000000-0000-0000-0000-000000000001',
       c.code
from public.capabilities c
where c.code in ('settings.manage', 'operations.operate', 'movements.verify');

insert into public.membership_roles (tenant_id, membership_id, role_id) values
  ('69000000-0000-0000-0000-000000000001',
   '6a000000-0000-0000-0000-000000000001',
   '6b000000-0000-0000-0000-000000000001');

-- Los comandos son SECURITY DEFINER y la autorización se evalúa por
-- actor/tenant: el assert corre como propietario para poder verificar
-- las tablas (el rol tucambio_backend no tiene grants de tabla por
-- diseño; su EXECUTE ya quedó verificado con has_function_privilege).
do $$
declare
  v_usd jsonb;
  v_bob jsonb;
  v_pair jsonb;
  v_operation jsonb;
  v_operation2 jsonb;
  v_movement jsonb;
  v_movement2 jsonb;
  v_op_id uuid;
  v_op2_id uuid;
  v_mov_id uuid;
  v_mov2_id uuid;
  v_result jsonb;
  v_denied boolean;
  v_version integer;
  v_amount numeric;
begin
  -- Permisos: solo backend ejecuta los nuevos comandos.
  if has_function_privilege('anon',
       'public.command_unassociate_external_movement(uuid,uuid,uuid,text,bytea)', 'EXECUTE')
     or has_function_privilege('authenticated',
       'public.command_unassociate_external_movement(uuid,uuid,uuid,text,bytea)', 'EXECUTE') then
    raise exception 'unassociate must not be executable by client roles';
  end if;
  if has_function_privilege('anon',
       'public.command_update_financial_operation_draft(uuid,uuid,uuid,numeric,integer,text,bytea)', 'EXECUTE')
     or has_function_privilege('authenticated',
       'public.command_update_financial_operation_draft(uuid,uuid,uuid,numeric,integer,text,bytea)', 'EXECUTE') then
    raise exception 'draft update must not be executable by client roles';
  end if;
  if not has_function_privilege('tucambio_backend',
       'public.command_unassociate_external_movement(uuid,uuid,uuid,text,bytea)', 'EXECUTE')
     or not has_function_privilege('tucambio_backend',
       'public.command_update_financial_operation_draft(uuid,uuid,uuid,numeric,integer,text,bytea)', 'EXECUTE') then
    raise exception 'Backend role must execute the new commands';
  end if;

  v_usd := public.command_create_tenant_currency(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    'USD', 'US Dollar', 2::smallint, 'c5-usd', decode(repeat('11', 32), 'hex'));
  perform public.command_create_tenant_currency(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    'BOB', 'Boliviano', 2::smallint, 'c5-bob', decode(repeat('12', 32), 'hex'));
  v_pair := public.command_create_currency_pair(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    'USD', 'BOB', 'c5-pair', decode(repeat('13', 32), 'hex'));

  -- ── Edición de borrador ──────────────────────────────────────
  v_operation := public.command_create_financial_operation(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    (v_pair->>'resourceId')::uuid, 'USD', 'BOB', 100,
    'c5-op-1', decode(repeat('14', 32), 'hex'));
  v_op_id := (v_operation->>'resourceId')::uuid;

  -- Versión inicial = 1; expected_version incorrecto → conflicto.
  v_denied := false;
  begin
    perform public.command_update_financial_operation_draft(
      '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
      v_op_id, 150, 99, 'c5-draft-badver', decode(repeat('15', 32), 'hex'));
  exception when others then v_denied := true;
  end;
  if not v_denied then raise exception 'wrong expected_version must be rejected'; end if;

  -- Edición válida: 100 → 150, version 1→2.
  v_result := public.command_update_financial_operation_draft(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    v_op_id, 150, 1, 'c5-draft-1', decode(repeat('16', 32), 'hex'));
  if (v_result->>'resourceId')::uuid <> v_op_id or (v_result->>'replayed') <> 'false' then
    raise exception 'draft update must return the operation id';
  end if;
  select version, requested_amount into v_version, v_amount
  from public.financial_operations
  where tenant_id = '69000000-0000-0000-0000-000000000001' and id = v_op_id;
  if v_version <> 2 then raise exception 'version must increment to 2'; end if;
  if v_amount <> 150 then raise exception 'requested_amount must be updated'; end if;

  -- Replay idempotente: misma clave devuelve replayed.
  v_result := public.command_update_financial_operation_draft(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    v_op_id, 150, 1, 'c5-draft-1', decode(repeat('16', 32), 'hex'));
  if (v_result->>'replayed') <> 'true' then
    raise exception 'same key must replay the draft update';
  end if;

  -- Segunda edición exige version=2.
  v_denied := false;
  begin
    perform public.command_update_financial_operation_draft(
      '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
      v_op_id, 175, 1, 'c5-draft-stale', decode(repeat('17', 32), 'hex'));
  exception when others then v_denied := true;
  end;
  if not v_denied then raise exception 'stale expected_version must be rejected'; end if;

  -- Operación con movimiento asociado ya no es borrador.
  v_operation2 := public.command_create_financial_operation(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    (v_pair->>'resourceId')::uuid, 'USD', 'BOB', 50,
    'c5-op-2', decode(repeat('18', 32), 'hex'));
  v_op2_id := (v_operation2->>'resourceId')::uuid;
  v_movement := public.command_create_external_movement(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    'USD', 50, '2026-11-01T10:30:00Z', 'ref-c5', 'depósito',
    'c5-mov-1', decode(repeat('19', 32), 'hex'));
  v_mov_id := (v_movement->>'resourceId')::uuid;
  perform public.command_associate_external_movement(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    v_op2_id, v_mov_id, 'ORIGIN', 'c5-assoc-1', decode(repeat('20', 32), 'hex'));

  v_denied := false;
  begin
    perform public.command_update_financial_operation_draft(
      '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
      v_op2_id, 60, 1, 'c5-draft-linked', decode(repeat('21', 32), 'hex'));
  exception when others then v_denied := true;
  end;
  if not v_denied then raise exception 'op with movements must reject draft edit'; end if;

  -- ── Desasociación ────────────────────────────────────────────
  -- Desasociar el movimiento ORIGIN de op2.
  v_result := public.command_unassociate_external_movement(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    v_mov_id, 'c5-unassoc-1', decode(repeat('22', 32), 'hex'));
  if (v_result->>'resourceId')::uuid <> v_mov_id then
    raise exception 'unassociate must return the movement id';
  end if;
  if exists (select 1 from public.operation_movements
             where tenant_id = '69000000-0000-0000-0000-000000000001'
               and movement_id = v_mov_id) then
    raise exception 'association row must be deleted';
  end if;

  -- Replay idempotente.
  v_result := public.command_unassociate_external_movement(
    '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
    v_mov_id, 'c5-unassoc-1', decode(repeat('22', 32), 'hex'));
  if (v_result->>'replayed') <> 'true' then
    raise exception 'same key must replay the unassociate';
  end if;

  -- Movimiento no asociado → error (no silent success).
  v_denied := false;
  begin
    perform public.command_unassociate_external_movement(
      '68000000-0000-0000-0000-000000000001', '69000000-0000-0000-0000-000000000001',
      v_mov_id, 'c5-unassoc-2', decode(repeat('23', 32), 'hex'));
  exception when others then v_denied := true;
  end;
  if not v_denied then raise exception 'unassociating an unassociated movement must fail'; end if;

  -- Cross-tenant: actor de B no puede desasociar en tenant A.
  v_denied := false;
  begin
    perform public.command_unassociate_external_movement(
      '68000000-0000-0000-0000-000000000002', '69000000-0000-0000-0000-000000000001',
      v_mov_id, 'c5-unassoc-x', decode(repeat('24', 32), 'hex'));
  exception when others then v_denied := true;
  end;
  if not v_denied then raise exception 'cross-tenant unassociate must be denied'; end if;
end $$;

rollback;
