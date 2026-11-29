-- TuCambio D02: client-side discovery of the caller's tenant memberships.
--
-- The existing RLS read policies only expose rows of tenants where the
-- caller already has an ACTIVE membership in an ACTIVE tenant. That is
-- correct for tenant data, but it prevents the client from building its
-- organization list: memberships that are suspended/revoked, or tenants
-- that are suspended, become invisible and the app cannot distinguish
-- "no membership" from "membership no longer authorizes".
--
-- This SECURITY DEFINER function returns ONLY the caller's own
-- memberships (auth.uid()), including their status, so the client can
-- resolve the active-organization context and fail closed. It exposes no
-- other user's data and grants EXECUTE to `authenticated` only.

begin;

create or replace function public.my_tenant_memberships()
returns table (
  membership_id uuid,
  tenant_id uuid,
  tenant_name text,
  tenant_slug text,
  tenant_status text,
  membership_status text,
  joined_at timestamptz
)
language sql
stable
security definer
set search_path = pg_catalog, public, auth
as $$
  select
    m.id as membership_id,
    t.id as tenant_id,
    t.name as tenant_name,
    t.slug as tenant_slug,
    t.status as tenant_status,
    m.status as membership_status,
    m.joined_at
  from public.tenants t
  join public.tenant_memberships m on m.tenant_id = t.id
  where m.user_id = auth.uid()
  order by t.name, t.id;
$$;

comment on function public.my_tenant_memberships() is
  'D02: lists only the current authenticated user memberships (all statuses) for client-side organization context resolution. Read-only; never authorizes by itself.';

revoke all on function public.my_tenant_memberships()
  from public, anon;
grant execute on function public.my_tenant_memberships() to authenticated;

commit;
