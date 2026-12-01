-- Isolated, committed fixtures are required because the race participants
-- execute in independent PostgreSQL sessions.
insert into auth.users (id, email) values
  ('91000000-0000-0000-0000-000000000001', 'concurrency-a@example.test'),
  ('91000000-0000-0000-0000-000000000002', 'concurrency-b@example.test');
insert into public.tenants (id, name, slug, created_by_user_id) values
  ('92000000-0000-0000-0000-000000000001', 'Concurrency Test', 'concurrency-test',
   '91000000-0000-0000-0000-000000000001');
insert into public.tenant_memberships (id, tenant_id, user_id) values
  ('93000000-0000-0000-0000-000000000001', '92000000-0000-0000-0000-000000000001',
   '91000000-0000-0000-0000-000000000001'),
  ('93000000-0000-0000-0000-000000000002', '92000000-0000-0000-0000-000000000001',
   '91000000-0000-0000-0000-000000000002');
insert into public.tenant_roles (id, tenant_id, code, name) values
  ('94000000-0000-0000-0000-000000000001', '92000000-0000-0000-0000-000000000001',
   'concurrency-reviewer', 'Concurrency Reviewer');
insert into public.tenant_role_capabilities (tenant_id, role_id, capability_code)
values ('92000000-0000-0000-0000-000000000001',
        '94000000-0000-0000-0000-000000000001', 'movements.verify');
insert into public.membership_roles (tenant_id, membership_id, role_id) values
  ('92000000-0000-0000-0000-000000000001',
   '93000000-0000-0000-0000-000000000001',
   '94000000-0000-0000-0000-000000000001'),
  ('92000000-0000-0000-0000-000000000001',
   '93000000-0000-0000-0000-000000000002',
   '94000000-0000-0000-0000-000000000001');
insert into public.tenant_currencies (
  tenant_id, code, name, decimal_places, created_by_membership_id, created_by_user_id
) values (
  '92000000-0000-0000-0000-000000000001', 'USD', 'US Dollar', 2,
  '93000000-0000-0000-0000-000000000001', '91000000-0000-0000-0000-000000000001'
);
insert into public.external_movements (
  id, tenant_id, currency_code, amount, effective_at,
  created_by_membership_id, created_by_user_id
) values
  ('95000000-0000-0000-0000-000000000001',
   '92000000-0000-0000-0000-000000000001', 'USD', 25, now(),
   '93000000-0000-0000-0000-000000000001', '91000000-0000-0000-0000-000000000001');
insert into public.tenant_evidence (
  id, tenant_id, created_by_user_id, bucket_id, object_path, mime_type,
  expected_size_bytes, sha256, status, uploaded_at, verified_at
) values (
  '96000000-0000-0000-0000-000000000001',
  '92000000-0000-0000-0000-000000000001',
  '91000000-0000-0000-0000-000000000001',
  'operation-evidence',
  '92000000-0000-0000-0000-000000000001/96000000-0000-0000-0000-000000000001',
  'image/png', 8, decode(repeat('ef', 32), 'hex'), 'available', now(), now()),
  ('96000000-0000-0000-0000-000000000002',
   '92000000-0000-0000-0000-000000000001',
   '91000000-0000-0000-0000-000000000001',
   'operation-evidence',
   '92000000-0000-0000-0000-000000000001/96000000-0000-0000-0000-000000000002',
   'image/png', 8, decode(repeat('fa', 32), 'hex'), 'available', now(), now());