# ADR-042 — Tooling de calidad en Gradle Kotlin

## Contexto

La misión exige automatización solo en Kotlin/Gradle (nada de bash,
python, node ni Makefiles), una puerta de calidad única y tareas para
Supabase local. Existían dos scripts bash en `supabase/tests/` (runner
de asserts y asserts de concurrencia) que violaban la regla.

## Decisión

Plugin `com.tucambio.quality-gate` en `app/build-logic`:

1. **`qualityGate`**: agrega `unitTests` + `coverage` (JaCoCo) +
   `repoHygiene` + `adrCheck`.
2. **`repoHygiene`** (`RepoHygieneTask`): falla si hay imágenes
   (png/jpg/gif/webp/bmp), goldens fuera de `build/`, scripts
   (.sh/.py/.js/…) o imports `androidx.compose.material.icons` en
   código de producción. El escaneo usa `git ls-files` con fallback a
   recorrido del árbol. `gradlew`/`gradlew.bat` están exentos por ser
   la envoltura estándar de Gradle.
3. **`adrCheck`** (`AdrCheckTask`): nombre `ADR-NNN-*.md`, numeración
   única, encabezado `# ADR-` y secciones markdown.
4. **`releaseCheck`** (`ReleaseCheckTask`): release sin
   `isDebuggable`, sin `applicationIdSuffix`, `versionName` definida y
   manifest sin `android:debuggable="true"`.
5. **Supabase local**: `supabaseStart`/`supabaseStop`/`supabaseReset`
   delegan en la CLI oficial sobre `../supabase`; `supabaseSeed`
   aplica `supabase/seed.sql` vía psql a la base local (54322).
6. **Asserts SQL**: `supabaseAssert` (`SupabaseAssertTask`) porta
   `run_asserts.sh` — base desechable, bootstrap, migraciones en orden
   y cada `assert_*.sql`; `KEEP_DB=1` conserva la base.
   `supabaseAssertConcurrency` (`SupabaseConcurrencyTask`) porta
   `assert_concurrency.sh` — tres carreras reales con barreras
   `pg_stat_activity`/`pg_advisory_lock`; los fixtures SQL quedaron en
   `supabase/tests/assert_concurrency_setup.sql`. Ambos eligen
   `DATABASE_URL` o `ASSERT_PG_CONTAINER` como antes.

## Alternativas descartadas

- **Mantener los .sh**: viola la regla de automatización Kotlin.
- **Reescribir asserts en Kotlin puro**: el valor está en el SQL y en la
  orquestación de sesiones psql concurrentes; un task Gradle que invoca
  `psql`/`docker exec` conserva la intención sin duplicar lógica.
- **Incluir e2e/visual en qualityGate**: son caros y ya tienen ciclo
  propio (`testAll`, `visualVerify`); la puerta cubre lo verificable en
  cada commit más higiene estructural.

## Consecuencias

- `./gradlew :app:qualityGate` es la puerta única de calidad.
- Los scripts bash desaparecen del repo; la funcionalidad se conserva
  como tareas Gradle.
- `repoHygiene` fallará hasta que el frente Carbon elimine los imports
  de Material Icons — es la guardia pedida, no un falso positivo.
