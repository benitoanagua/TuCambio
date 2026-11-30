-- C5/ADR-027: el trigger protect_financial_operation_facts declaraba
-- requested_amount inmutable siempre. La edición de borrador remota
-- (command_update_financial_operation_draft) necesita mutarlo, pero solo
-- mientras la operación siga siendo borrador equivalente: PENDING, sin
-- tasa aplicada, sin instante efectivo de origen y sin movimientos
-- asociados — la misma guarda que aplica el comando. Fuera de ese
-- estado el monto sigue siendo inmutable (55000).
begin;

create or replace function public.protect_financial_operation_facts()
returns trigger
language plpgsql
set search_path = pg_catalog, public
as $$
declare
  rate_row public.currency_rates%rowtype;
begin
  if new.tenant_id is distinct from old.tenant_id
     or new.id is distinct from old.id
     or new.pair_id is distinct from old.pair_id
     or new.source_currency_code is distinct from old.source_currency_code
     or new.target_currency_code is distinct from old.target_currency_code
     or new.created_by_membership_id is distinct from old.created_by_membership_id
     or new.created_by_user_id is distinct from old.created_by_user_id
     or new.created_at is distinct from old.created_at then
    raise exception 'Financial operation identity is immutable' using errcode = '55000';
  end if;

  if new.requested_amount is distinct from old.requested_amount
     and not (
       old.status = 'PENDING'
       and old.applied_rate_id is null
       and old.source_effective_at is null
       and not exists (
         select 1 from public.operation_movements om
         where om.tenant_id = old.tenant_id and om.operation_id = old.id
       )
     ) then
    raise exception 'Requested amount is immutable once the operation leaves draft' using errcode = '55000';
  end if;

  if old.applied_rate_id is not null and (
       new.applied_rate_id is distinct from old.applied_rate_id
       or new.applied_rate is distinct from old.applied_rate
       or new.source_effective_at is distinct from old.source_effective_at
  ) then
    raise exception 'An applied operation rate is immutable' using errcode = '55000';
  end if;

  if old.applied_rate_id is null and new.applied_rate_id is not null then
    if new.source_effective_at is null then
      raise exception 'A verified source movement instant is required to apply a rate' using errcode = '23514';
    end if;
    select * into rate_row from public.currency_rates r
    where r.tenant_id = new.tenant_id
      and r.pair_id = new.pair_id
      and r.id = new.applied_rate_id
      and tstzrange(r.valid_from, r.valid_until, '[)') @> new.source_effective_at;
    if not found or rate_row.buy_rate <> new.applied_rate and rate_row.sell_rate <> new.applied_rate then
      raise exception 'Applied rate must match a rate valid at the verified source instant' using errcode = '23514';
    end if;
  end if;
  return new;
end;
$$;

commit;
