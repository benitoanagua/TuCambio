#!/usr/bin/env bash
# Ejecuta todos los asserts SQL de supabase/tests contra una base de
# datos PostgreSQL desechable con bootstrap + todas las migraciones
# aplicadas en orden. No es parte de CI ni requisito de los flujos
# offline (PR-33): es validación manual de integración.
#
# Uso con psql local:
#   DATABASE_URL=postgres://postgres:postgres@localhost:5432/postgres \
#     supabase/tests/run_asserts.sh
#
# Uso con un contenedor Docker postgres (sin psql en el host):
#   ASSERT_PG_CONTAINER=tucambio-pg-test PGUSER=postgres \
#     supabase/tests/run_asserts.sh
#
# Variables:
#   DATABASE_URL        URL de mantenimiento (psql debe existir en PATH).
#   ASSERT_PG_CONTAINER Nombre del contenedor postgres para `docker exec`.
#   PGUSER              Usuario dentro del contenedor (defecto postgres).
#   PGDATABASE          Base de mantenimiento para crear la desechable
#                       (defecto postgres; solo con ASSERT_PG_CONTAINER).
#   KEEP_DB=1           No borrar la base al terminar (depuración).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TESTS_DIR="$ROOT/tests"
MIGRATIONS_DIR="$ROOT/migrations"
DB_NAME="tucambio_asserts_$$"
FAILED=()
PASSED=0

if [[ -n "${ASSERT_PG_CONTAINER:-}" ]]; then
  PGUSER="${PGUSER:-postgres}"
  MAINT_DB="${PGDATABASE:-postgres}"
  sql() { docker exec -i "$ASSERT_PG_CONTAINER" psql -U "$PGUSER" -d "$DB_NAME" -v ON_ERROR_STOP=1 "$@"; }
  sql_admin() { docker exec -i "$ASSERT_PG_CONTAINER" psql -U "$PGUSER" -d "$MAINT_DB" -v ON_ERROR_STOP=1 "$@"; }
elif [[ -n "${DATABASE_URL:-}" ]]; then
  # DATABASE_URL puede apuntar a una base concreta; la desechable se
  # crea a partir de la misma URL sin el path de base de datos.
  ADMIN_URL="${DATABASE_URL%/*}"
  if [[ "$ADMIN_URL" == *"://"* ]]; then
    sql() { psql "$ADMIN_URL/$DB_NAME" -v ON_ERROR_STOP=1 "$@"; }
  else
    sql() { psql "$ADMIN_URL" -d "$DB_NAME" -v ON_ERROR_STOP=1 "$@"; }
  fi
  sql_admin() { psql "$DATABASE_URL" -v ON_ERROR_STOP=1 "$@"; }
else
  echo "ERROR: define DATABASE_URL o ASSERT_PG_CONTAINER" >&2
  exit 2
fi

cleanup() {
  if [[ "${KEEP_DB:-0}" != "1" ]]; then
    sql_admin -c "drop database if exists \"$DB_NAME\"" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

echo "== Creando base desechable: $DB_NAME"
sql_admin -c "drop database if exists \"$DB_NAME\"" >/dev/null
sql_admin -c "create database \"$DB_NAME\"" >/dev/null

echo "== bootstrap.sql"
sql < "$TESTS_DIR/bootstrap.sql" >/dev/null

echo "== migraciones ($(ls "$MIGRATIONS_DIR"/*.sql | wc -l))"
for migration in "$MIGRATIONS_DIR"/*.sql; do
  name="$(basename "$migration")"
  if ! sql < "$migration" > /dev/null 2> "$migration.err"; then
    echo "FALLO migración $name" >&2
    cat "$migration.err" >&2
    rm -f "$migration.err"
    exit 1
  fi
  rm -f "$migration.err"
done
echo "Migraciones aplicadas OK."

for assert_file in "$TESTS_DIR"/assert_*.sql; do
  name="$(basename "$assert_file")"
  printf '== %s ... ' "$name"
  if sql < "$assert_file" > /dev/null 2> "$name.err"; then
    echo "OK"
    PASSED=$((PASSED + 1))
    rm -f "$name.err"
  else
    echo "FALLO"
    cat "$name.err" >&2
    FAILED+=("$name")
    rm -f "$name.err"
  fi
done

echo
echo "Resultado: $PASSED asserts OK, ${#FAILED[@]} fallidos."
if [[ ${#FAILED[@]} -gt 0 ]]; then
  printf 'Fallidos: %s\n' "${FAILED[@]}"
  exit 1
fi
