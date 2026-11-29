-- D02 assertions: my_tenant_memberships() exposes only the caller's own
-- memberships (including suspended/revoked) and stays closed to anon.
begin;

insert into auth.users (id, email) values
  ('a1000000-0000-0000-0000-000000000001', 'owner-a@example.test'),
  ('a1000000-0000-0000-0000-000000000002', 'outsider@example.test');

insert into public.profiles (user_id, display_name) values
  ('a1000000-0000-0000-0000-000000000001', 'Owner A'),
  ('a1000000-0000-0000-0000-000000000002', 'Outsider');

insert into public.tenants (id, name, slug, created_by_user_id, status) values
  ('a2000000-0000-0000-0000-000000000001', 'Org Active', 'd02-active', 'a1000000-0000-0000-0000-000000000001', 'active'),
  ('a2000000-0000-0000-0000-000000000002', 'Org Suspended', 'd02-suspended', 'a1000000-0000-0000-0000-000000000001', 'suspended'),
  ('a2000000-0000-0000-0000-000000000003', 'Org Other', 'd02-other', 'a1000000-0000-0000-0000-000000000002', 'active'),
  ('a2000000-0000-0000-0000-000000000004', 'Org Revoked', 'd02-revoked', 'a1000000-0000-0000-0000-000000000001', 'active');

insert into public.tenant_memberships (id, tenant_id, user_id, status) values
  ('a3000000-0000-0000-0000-000000000001', 'a2000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000001', 'active'),
  ('a3000000-0000-0000-0000-000000000002', 'a2000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000001', 'suspended'),
  ('a3000000-0000-0000-0000-000000000003', 'a2000000-0000-0000-0000-000000000004', 'a1000000-0000-0000-0000-000000000001', 'revoked'),
  ('a3000000-0000-0000-0000-000000000004', 'a2000000-0000-0000-0000-000000000003', 'a1000000-0000-0000-0000-000000000002', 'active');

-- Function privileges: authenticated yes, anon no.
do $$
begin
  if not has_function_privilege('authenticated', 'public.my_tenant_memberships()', 'EXECUTE') then
    raise exception 'authenticated lacks EXECUTE on my_tenant_memberships';
  end if;
  if has_function_privilege('anon', 'public.my_tenant_memberships()', 'EXECUTE') then
    raise exception 'anon must not execute my_tenant_memberships';
  end if;
end;
$$;

set role authenticated;
select set_config('request.jwt.claim.sub', 'a1000000-0000-0000-0000-000000000001', true);

do $$
declare
  v_count int;
  v_statuses text[];
begin
  select count(*) into v_count from public.my_tenant_memberships();
  -- Two memberships in Org Active (one active, one revoked) + one suspended
  -- in Org Suspended; nothing from Org Other.
  if v_count <> 3 then
    raise exception 'expected 3 own memberships, got %', v_count;
  end if;

  select array_agg(distinct membership_status order by membership_status)
    into v_statuses from public.my_tenant_memberships();
  if v_statuses <> array['active','revoked','suspended']::text[] then
    raise exception 'unexpected membership statuses: %', v_statuses;
  end if;

  if exists (
    select 1 from public.my_tenant_memberships()
    where tenant_slug = 'd02-other'
  ) then
    raise exception 'function leaked another tenant membership';
  end if;

  if exists (
    select 1 from public.my_tenant_memberships()
    where tenant_slug = 'd02-suspended' and tenant_status <> 'suspended'
  ) then
    raise exception 'tenant status not reported correctly';
  end if;
end;
$$;

-- A different user sees only their own membership.
select set_config('request.jwt.claim.sub', 'a1000000-0000-0000-0000-000000000002', true);

do $$
declare
  v_count int;
begin
  select count(*) into v_count from public.my_tenant_memberships();
  if v_count <> 1 then
    raise exception 'outsider should see exactly 1 membership, got %', v_count;
  end if;
end;
$$;

reset role;

-- anon cannot execute the function at all.
set role anon;
do $$
begin
  begin
    perform * from public.my_tenant_memberships();
    raise exception 'anon executed my_tenant_memberships';
  exception
    when insufficient_privilege then null;
  end;
end;
$$;

reset role;
commit;
