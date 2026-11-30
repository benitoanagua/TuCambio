-- TuCambio C4/ADR-026: lectura del catálogo del tenant (monedas y pares)
-- para el pull mínimo de sincronización. Solo lectura, capability
-- financial.read, sin DML para clientes.
begin;

create or replace function public.query_tenant_catalog(
  p_actor_user_id uuid,
  p_tenant_id uuid
)
returns jsonb
language plpgsql
security definer
set search_path = pg_catalog, public
as $$
declare
  v_currencies jsonb;
  v_pairs jsonb;
begin
  perform public.assert_financial_read_actor(p_actor_user_id, p_tenant_id);

  select coalesce(jsonb_agg(to_jsonb(c) order by c.code), '[]'::jsonb)
  into v_currencies
  from (
    select c.code, c.name, c.decimal_places, c.status
    from public.tenant_currencies c
    where c.tenant_id = p_tenant_id
  ) c;

  select coalesce(jsonb_agg(to_jsonb(p) order by p.created_at, p.id), '[]'::jsonb)
  into v_pairs
  from (
    select p.id, p.base_currency_code, p.quote_currency_code, p.status, p.created_at
    from public.tenant_currency_pairs p
    where p.tenant_id = p_tenant_id
  ) p;

  return jsonb_build_object('currencies', v_currencies, 'pairs', v_pairs);
end;
$$;

revoke all on function public.query_tenant_catalog(uuid, uuid) from public, anon, authenticated;
grant execute on function public.query_tenant_catalog(uuid, uuid) to tucambio_backend;

commit;
