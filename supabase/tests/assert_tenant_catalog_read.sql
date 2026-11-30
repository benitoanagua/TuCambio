-- C4/ADR-026: query_tenant_catalog — autorización, aislamiento y forma.
begin;

insert into auth.users (id, email) values
  ('81000000-0000-0000-0000-000000000001', 'cat-a@example.test'),
  ('81000000-0000-0000-0000-000000000002', 'cat-b@example.test'),
  ('81000000-0000-0000-0000-000000000003', 'cat-no@example.test');

insert into public.tenants (id, name, slug, created_by_user_id) values
  ('82000000-0000-0000-0000-000000000001', 'Cat Tenant A', 'cat-tenant-a', '81000000-0000-0000-0000-000000000001'),
  ('82000000-0000-0000-0000-000000000002', 'Cat Tenant B', 'cat-tenant-b', '81000000-0000-0000-0000-000000000002');

insert into public.tenant_memberships (id, tenant_id, user_id) values
  ('83000000-0000-0000-0000-000000000001', '82000000-0000-0000-0000-000000000001', '81000000-0000-0000-0000-000000000001'),
  ('83000000-0000-0000-0000-000000000002', '82000000-0000-0000-0000-000000000002', '81000000-0000-0000-0000-000000000002'),
  ('83000000-0000-0000-0000-000000000003', '82000000-0000-0000-0000-000000000001', '81000000-0000-0000-0000-000000000003');

insert into public.tenant_roles (id, tenant_id, code, name) values
  ('84000000-0000-0000-0000-000000000001', '82000000-0000-0000-0000-000000000001', 'financial-reader', 'Financial Reader'),
  ('84000000-0000-0000-0000-000000000002', '82000000-0000-0000-0000-000000000001', 'ordinary-member', 'Ordinary Member'),
  ('84000000-0000-0000-0000-000000000003', '82000000-0000-0000-0000-000000000002', 'financial-reader', 'Financial Reader');

insert into public.tenant_role_capabilities (tenant_id, role_id, capability_code) values
  ('82000000-0000-0000-0000-000000000001', '84000000-0000-0000-0000-000000000001', 'financial.read'),
  ('82000000-0000-0000-0000-000000000001', '84000000-0000-0000-0000-000000000002', 'operations.operate'),
  ('82000000-0000-0000-0000-000000000002', '84000000-0000-0000-0000-000000000003', 'financial.read');

insert into public.membership_roles (tenant_id, membership_id, role_id) values
  ('82000000-0000-0000-0000-000000000001', '83000000-0000-0000-0000-000000000001', '84000000-0000-0000-0000-000000000001'),
  ('82000000-0000-0000-0000-000000000001', '83000000-0000-0000-0000-000000000003', '84000000-0000-0000-0000-000000000002'),
  ('82000000-0000-0000-0000-000000000002', '83000000-0000-0000-0000-000000000002', '84000000-0000-0000-0000-000000000003');

insert into public.tenant_currencies (
  tenant_id, code, name, decimal_places, created_by_membership_id, created_by_user_id
) values
  ('82000000-0000-0000-0000-000000000001', 'USD', 'US Dollar', 2, '83000000-0000-0000-0000-000000000001', '81000000-0000-0000-0000-000000000001'),
  ('82000000-0000-0000-0000-000000000001', 'EUR', 'Euro', 2, '83000000-0000-0000-0000-000000000001', '81000000-0000-0000-0000-000000000001'),
  ('82000000-0000-0000-0000-000000000002', 'USD', 'US Dollar', 2, '83000000-0000-0000-0000-000000000002', '81000000-0000-0000-0000-000000000002'),
  ('82000000-0000-0000-0000-000000000002', 'EUR', 'Euro', 2, '83000000-0000-0000-0000-000000000002', '81000000-0000-0000-0000-000000000002');

insert into public.tenant_currency_pairs (
  id, tenant_id, base_currency_code, quote_currency_code,
  created_by_membership_id, created_by_user_id
) values
  ('85000000-0000-0000-0000-000000000001', '82000000-0000-0000-0000-000000000001', 'USD', 'EUR', '83000000-0000-0000-0000-000000000001', '81000000-0000-0000-0000-000000000001'),
  ('85000000-0000-0000-0000-000000000002', '82000000-0000-0000-0000-000000000002', 'USD', 'EUR', '83000000-0000-0000-0000-000000000002', '81000000-0000-0000-0000-000000000002');

do $$
declare
  v_result jsonb;
  v_count int;
begin
  -- Actor con financial.read en tenant A: ve solo su catálogo.
  v_result := public.query_tenant_catalog(
    '81000000-0000-0000-0000-000000000001',
    '82000000-0000-0000-0000-000000000001');
  assert jsonb_array_length(v_result -> 'currencies') = 2, 'catalog currencies count';
  assert jsonb_array_length(v_result -> 'pairs') = 1, 'catalog pairs count';
  assert (v_result -> 'pairs' -> 0 ->> 'base_currency_code') = 'USD', 'pair base';
  assert (v_result -> 'pairs' -> 0 ->> 'id') = '85000000-0000-0000-0000-000000000001', 'pair id';

  -- Actor del tenant B: aislamiento — solo ve su par y sus monedas.
  v_result := public.query_tenant_catalog(
    '81000000-0000-0000-0000-000000000002',
    '82000000-0000-0000-0000-000000000002');
  assert jsonb_array_length(v_result -> 'currencies') = 2, 'tenant B currencies';
  assert jsonb_array_length(v_result -> 'pairs') = 1, 'tenant B pairs';
  assert (v_result -> 'pairs' -> 0 ->> 'id') = '85000000-0000-0000-0000-000000000002', 'tenant B pair id';

  -- Actor sin financial.read: denegado.
  begin
    perform public.query_tenant_catalog(
      '81000000-0000-0000-0000-000000000003',
      '82000000-0000-0000-0000-000000000001');
    raise exception 'catalog read should be denied';
  exception when insufficient_privilege then
    null;
  end;

  -- Cross-tenant: actor de A consultando tenant B es denegado.
  begin
    perform public.query_tenant_catalog(
      '81000000-0000-0000-0000-000000000001',
      '82000000-0000-0000-0000-000000000002');
    raise exception 'cross-tenant catalog read should be denied';
  exception when insufficient_privilege then
    null;
  end;
end $$;

rollback;
