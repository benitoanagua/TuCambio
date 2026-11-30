# Gate obligatorio de validación — migración TuCambio

**Estado:** **EJECUTADO Y APROBADO** el 2026-11-29 en `main`.

Evidencia:

- Esquemas Room v1–v4 versionados en `app/app/schemas/com.tucambio.app.data.local.TuCambioDatabase/` y expuestos como assets para tests.
- `RoomSchemaMigrationTest` valida v1→v4 (todas las migraciones) y v3→v4 con `MigrationTestHelper` sobre SQLite real: conserva datos y valida el esquema final; `MigrationTest` sigue cubriendo el SQL de cada migración de forma aislada.
- `SettlementReminderWorker` reutiliza `TuCambioApplication.container.database` (misma instancia, migraciones y callback de auditoría).
- `:app:testDebugUnitTest` (61 tests), `:app:testReleaseUnitTest`, `:app:lintDebug` y `:app:assembleDebug` en verde; `cd backend && ./gradlew test` en verde (incluye los 31 vectores de paridad compartidos).
- No hay `fallbackToDestructiveMigration`; `AppContainer` registra MIGRATION_1_2, MIGRATION_2_3 y MIGRATION_3_4.

La migración v3→v4 (`effectiveZone` en `movements`, PR-04/G-MON-01) se añadió después de cerrar este gate y quedó cubierta por los mismos mecanismos.

## Qué puede avanzar antes del gate

Se permiten cambios de documentación, revisión estática, preparación de contratos sin persistencia y correcciones localizadas que no alteren el esquema ni los invariantes financieros. No se deben introducir nuevas migraciones Room ni reactivar el procesamiento de lotes.

## Qué exige este gate

1. Generar los esquemas Room desde el proyecto Gradle y versionar los JSON de las versiones soportadas.
2. Probar la migración real desde el esquema v1 hasta v3 mediante `MigrationTestHelper`.
3. Comprobar que el worker de recordatorios utiliza la misma instancia de base de datos del contenedor.
4. Ejecutar los tests de debug y release, lint y ensamblado.
5. Resolver todos los fallos antes de comenzar PR-04 (fecha/hora efectiva y zona IANA), porque introduce una nueva columna y requiere una migración basada en un esquema anterior comprobado.

## Comandos

Desde la raíz del repositorio:

```bash
cd app
./gradlew --no-daemon :app:kspDebugKotlin
./gradlew --no-daemon \
  :app:testDebugUnitTest \
  :app:testReleaseUnitTest \
  :app:lintDebug \
  :app:assembleDebug
```

Después de la generación, revisar y versionar `app/app/schemas/*.json`. La prueba de migración debe abrir la versión 1 con el helper de Room, aplicar las migraciones registradas hasta la versión 3 y validar el esquema final. No basta con ejecutar SQL manual contra una base vacía.

## Criterio de salida

- Existen snapshots Room versionados y coherentes con `@Database(version = 3)`.
- La migración v1→v3 pasa con Room real y conserva los datos.
- Tests debug y release, lint y assembleDebug terminan correctamente.
- No hay `fallbackToDestructiveMigration`.
- No se han eliminado archivos ni se han incorporado artefactos `build/` o `.gradle/`.

**El criterio quedó cumplido el 2026-11-29.** PR-04 se ejecutó después con la migración v3→v4 validada por el mismo mecanismo (`RoomSchemaMigrationTest` cubre v1→v4 y v3→v4). Cualquier cambio futuro de esquema debe mantener este nivel de validación antes de darse por terminado.

## Reejecución tras PR-23 a PR-28 (2026-11-29, `main`)

- Esquemas Room v1–v12 versionados; `RoomSchemaMigrationTest` valida la cadena completa de migraciones hasta v12 con `MigrationTestHelper`.
- `:app:testDebugUnitTest` (~130 tests), `:app:testReleaseUnitTest`, `:app:lintDebug` y `:app:assembleDebug` en verde tras los cambios de PR-21 a PR-28.
- Cobertura añadida: `ReportExportTest`, `DeepLinkTest`, `EvidenceImagesTest`, `LocalErrorLogTest`, tests de ventanas de tasa y matriz de capacidades en `FlowTest`, limpieza de huérfanos de evidencias.


## Ejecución posterior — PR-30 (2026-11-29)

- Commit de PR-30: `6acd140c3e3b2aa37e86e631dbffcb1a1752d3d2`.
- Run 74: [Android CI](https://github.com/benitoanagua/TuCambio/actions/runs/46301033894) falló en `:app:testDebugUnitTest`: `ReleaseSeedTest` esperaba catálogo vacío también en la variante debug. La compilación Kotlin de PR-30 y sus tests compilaron; el test que falló fue `ReleaseSeedTest`. Lint y assembleDebug se omitieron por el fallo previo.
- Corrección: `ReleaseSeedTest` usa una assumption de JUnit para ejecutar la aserción de seed exclusivamente en release, que es el comportamiento que la prueba pretende garantizar. No se debilitó la aserción release ni se excluyó el test de la variante release.
- Commit de corrección: `dcf5d911684aedd8575f1fb5dd9c482e06328fe8`.
- Run 75: [Android CI](https://github.com/benitoanagua/TuCambio/actions/runs/46301941657) terminó en **success** sobre `dcf5d911684aedd8575f1fb5dd9c482e06328fe8`. Los pasos `Run unit tests`, `Run Android lint` y `Assemble debug APK` finalizaron correctamente. PR-30 queda validado.

El gate correspondiente a PR-30 está completo. Los cambios futuros de esquema o sincronización deberán ejecutar de nuevo los tests debug/release, lintDebug y assembleDebug; no heredan esta validación automáticamente.


## D01 / PR-32 — pendiente de validación

Se añadió AuthPort, vínculo de identidad remota en DataStore, proveedor Supabase Auth REST con sesión cifrada mediante Android Keystore y configuración por SUPABASE_URL + SUPABASE_ANON_KEY. La autenticación local por PIN permanece disponible si Supabase no está configurado o no hay red. Ejecutar tests debug/release, lint y assemble antes de declarar PR-32 validado. La prueba contra Supabase real requiere un proyecto y credenciales de prueba configurados; no se simula como aprobada.

## Reejecución — D02 contexto de organización (2026-11-29, `main`)

- Esquemas Room v1–v13 versionados; `RoomSchemaMigrationTest` valida la cadena completa hasta v13 y el caso puntual v12→v13 (tablas `organizations`, `organization_memberships`; la identidad remota vive en `ProfileRepository`/AuthPort según ADR-005/ADR-006).
- Nuevo `OrganizationContextTest`: dominio, persistencia (DataStore, offline), seguridad (manipulación del id, revocación, membresía ajena, ausencia de sesión, fail-closed de `requireSharedContext`).
- Migración SQL `20261129000100_my_memberships.sql` + `assert_my_memberships.sql` verificados en PostgreSQL 17 (Docker) junto a todas las migraciones y asserts existentes; registrado en `backend-ci.yml`.
- `:app:testDebugUnitTest`, `:app:testReleaseUnitTest`, `:app:lintDebug` y `:app:assembleDebug` en verde sobre el código D02 (BUILD SUCCESSFUL).

## Reejecución — decisiones D02–D12, PR-16/19/20/29 y PR-31 (2026-11-30, `main`)

- Esquemas Room **v1–v15** versionados; `RoomSchemaMigrationTest` valida la cadena completa de migraciones hasta v15 con `MigrationTestHelper`, incluidos los casos puntuales v11→v13, v12→v13 y v14→v15 (nuevas tablas `counterparties`, `organization_settings`, `outbox_entries`).
- Migraciones nuevas registradas en `AppContainer`: `MIGRATION_13_14` (contrapartes, `thirdParty` en destinos, campos de terceros en operaciones, `payoutPreference`, `organization_settings`) y `MIGRATION_14_15` (`outbox_entries` con `idempotencyKey` UNIQUE).
- Comando ejecutado: `cd app && ./gradlew --no-daemon :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:assembleDebug` → **BUILD SUCCESSFUL**.
- Tests reales contados desde `app/build/test-results`: **179 tests en `testDebugUnitTest`** (1 skipped: `ReleaseSeedTest` por assumption de variante) y **179 en `testReleaseUnitTest`** (0 skipped); **0 fallos** en ambas. Backend: **53 tests, 0 fallos** (ejecutado previamente sobre el mismo código de backend, sin cambios desde entonces).
- Nuevos tests: `CommandSyncTest` (7 casos: encolado idempotente, rechazo de payload distinto con misma clave, no-despatch sin configuración ni sesión, bloqueo por membresía revocada, reintento sin duplicar, aislamiento por organización), casos de reapertura/terceros/evidencia/contraparte/lote-diario en `FlowTest`, `OcrSuggestionsTest`, y el caso de migración v14→v15.
- Backend/supabase sin cambios en esta iteración; las migraciones SQL y asserts PostgreSQL 17 siguen verdes según la ejecución documentada en la sección D02.

### Pendiente de validación (no ejecutado)

- Sincronización real de comandos contra un backend + Supabase configurados (`SUPABASE_URL`, `SUPABASE_ANON_KEY`, `TUCAMBIO_API_URL`): requiere credenciales y fixtures de identidad/tenant; PR-33 queda como verificación opcional manual, nunca requisito de CI.
- Validación TalkBack en dispositivo físico.
- Ratificación formal de los ADR-007 a ADR-016 (estado provisional).

## Reejecución — contrato de sincronización, ids remotos y UI (rama `feat/sync-contract-ids`, 2026-11-30)

- Esquemas Room **v1–v16** versionados; `RoomSchemaMigrationTest` valida la cadena completa hasta v16 con `MigrationTestHelper` y el caso puntual v15→v16 (`remote_id_map`, columnas `dependsOnKeys`/`resourceEntityType`/`resourceLocalId`).
- Migración nueva: `MIGRATION_15_16` registrada en `AppContainer`. Sin `fallbackToDestructiveMigration`.
- Comando ejecutado: `cd app && ./gradlew --no-daemon :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:assembleDebug` → **BUILD SUCCESSFUL**.
- Tests reales contados desde `app/build/test-results/testDebugUnitTest` y `testReleaseUnitTest`: **195 tests en cada variante, 0 fallos** (1 skipped por assumption de variante en `ReleaseSeedTest`). Backend: `gradle test` → **BUILD SUCCESSFUL, 59 tests, 0 fallos** (Gradle 8.13 vía wrapper dist; aviso de versión deprecada, no bloqueante).
- Nuevos tests: `SyncContractTest` (app: payloads generados == vectores `docs/migration/vectors/sync-contract.json`; backend: deserialización en los Request DTO + enums permitidos leídos del SQL por regex + casos inválidos rechazados), `CommandSyncDependencyTest` (7 casos: mapeo tras éxito/replayed, referencias con ids remotos, BLOCKED por dependencia, padre FAILED→hijos BLOCKED, desbloqueo tras reintento, orden por dependencia, aislamiento por organización, sin red no cambia nada), `SyncUseCaseTest` (6 casos: permisos SOCIO/OPERACIONES, motivo de descarte, auditoría, reintento que resetea y desbloquea, "sincronizar ahora" con/sin configuración) y el caso de migración v15→v16.
- Backend/supabase sin cambios de migraciones SQL en esta iteración.

### Pendiente de validación (no ejecutado)

- Validación de extremo a extremo de la sincronización contra backend+Supabase reales (PR-33, opcional y manual): requiere `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `TUCAMBIO_API_URL` y fixtures de identidad/tenant. Los tests usan sender/gateway simulados con el contrato verificado por vectores; no se simuló una ejecución real.
- Run de CI remoto: la rama `feat/sync-contract-ids` se subió por SSH (push OK, HEAD `00d22f5`), pero `gh` no puede consultar api.github.com desde esta red (TLS handshake timeout, firewall). **Run de CI pendiente de confirmar** — no se da por verde; verificar en GitHub Actions los runs de `android-app-ci` y `backend-ci` sobre `00d22f5` cuando haya acceso.
- Ratificación formal de los ADR-007 a ADR-018.

## Reejecución — endurecimiento de sincronización H1–H4 (rama `feat/sync-hardening`, 2026-11-30)

- Esquemas Room **v1–v17** versionados; `RoomSchemaMigrationTest` cubre la cadena completa hasta v17 con `MigrationTestHelper` y el caso puntual v16→v17 (`outbox_entries.actorProfileId`, `discardedByCascadeOf`; migración `MIGRATION_16_17` registrada en `AppContainer`). Sin `fallbackToDestructiveMigration`.
- Comando ejecutado: `cd app && ./gradlew --no-daemon :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:assembleDebug` → **BUILD SUCCESSFUL** (APK y reporte de lint generados).
- Tests reales contados desde `app/build/test-results/testDebugUnitTest` y `testReleaseUnitTest`: **209 tests en cada variante, 0 fallos, 0 errores** (1 skipped por assumption de variante en `ReleaseSeedTest`). Backend no tocado en esta iteración; `backend/build/test-results/test`: **59 tests, 0 fallos** (ejecución previa sobre el mismo código de backend, sin cambios desde entonces).
- Nuevos tests: `SyncHardeningTest` (backfill de datos preexistentes sin seed, idempotencia, cadena completa en un ciclo, adopción por perfil, cascada de descarte/restauración, edición de payload pre/post envío, re-escanear auditado), caso de migración v16→v17 y caso de cadena con `createdAt` invertido en `CommandSyncDependencyTest`.
- Backend/supabase sin cambios de migraciones SQL en esta iteración.

### Pendiente de validación (no ejecutado)

- Validación de extremo a extremo contra backend+Supabase reales (PR-33, opcional y manual): requiere `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `TUCAMBIO_API_URL` y fixtures de identidad/tenant. Los tests usan sender/gateway simulados con el contrato verificado por vectores; no se simuló una ejecución real.
- Run de CI remoto: pendiente de confirmar en GitHub Actions los runs de `android-app-ci` y `backend-ci` sobre HEAD `4076a23ac27aa384df27f2194f8fbdf67d511d91` de `feat/sync-hardening` (push por SSH OK); no se da por verde sin URL/SHA/resultado.
- Ratificación formal de los ADR-007 a ADR-022.

## Reejecución — liquidación remota individual C1 (rama `feat/pay-settlement`, 2026-11-30)

- Migración SQL nueva: `supabase/migrations/20261130000100_settlement_commands.sql` (`settlement_payments` + `command_pay_settlement`/`command_finalize_settlement`, RLS, grants solo a `tucambio_backend`). Assert nuevo: `supabase/tests/assert_settlement_commands.sql` (**escrito, no ejecutado**: requiere Supabase local/PostgreSQL — pendiente de PR-33).
- Sin cambios de esquema Room (sigue v17; `17.json` ya versionado).
- Comando ejecutado: `cd app && ./gradlew --no-daemon :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:assembleDebug` → **BUILD SUCCESSFUL**.
- Tests reales contados desde `app/build/test-results/testDebugUnitTest` y `testReleaseUnitTest`: **211 tests en cada variante, 0 fallos, 0 errores** (1 skipped por assumption de variante en debug). Backend: `gradle test --rerun-tasks` (Gradle 8.13 vía wrapper dist) → **BUILD SUCCESSFUL, 60 tests, 0 fallos**.
- Nuevos tests: `SyncContractTest` (app y backend) con los vectores `pay-settlement`/`finalize-settlement`; `FinancialCommandServiceTest` con deserialización/validación de `PaySettlementRequest`/`FinalizeSettlementRequest`; `SyncHardeningTest` con encolado de `create-movement`+`associate-movement`+`pay-settlement` en `registerPayout`, `finalize-settlement` en `confirmReceipt` (vía `OperationUseCases`), backfill de payouts/finalizaciones y resolución de `operationId` local→remoto en el dispatcher.
- Vectores `docs/migration/vectors/sync-contract.json`: 9 comandos (antes 7).

### Pendiente de validación (no ejecutado)

- `supabase/tests/assert_settlement_commands.sql` contra PostgreSQL/Supabase local (Docker): escrito pero no ejecutado en esta iteración.
- Validación E2E contra backend+Supabase reales (PR-33, opcional y manual).
- Run de CI remoto: pendiente de confirmar en GitHub Actions los runs de `android-app-ci` y `backend-ci` sobre el HEAD de `feat/pay-settlement`; no se da por verde sin URL/SHA/resultado.
- Ratificación formal de los ADR-007 a ADR-023.

## Reejecución — liquidación por lote C2 (rama `feat/pay-settlement-batch`, 2026-11-30)

- Migración SQL nueva: `supabase/migrations/20261130000200_settlement_batch.sql` (`settlement_batches` + `settlement_payments.batch_id` + `command_pay_settlement_batch`). Assert nuevo: `supabase/tests/assert_settlement_batch.sql` (**escrito, no ejecutado**: requiere Supabase local/PostgreSQL — pendiente de PR-33).
- Sin cambios de esquema Room (sigue v17).
- Comandos ejecutados: `cd app && ./gradlew --no-daemon :app:testDebugUnitTest --tests '*SyncHardeningTest*' --tests '*SyncContractTest*'` → verde (SyncHardeningTest 16 tests, SyncContractTest 2, 0 fallos); `cd backend && gradle test` (Gradle 8.13 wrapper dist) → **BUILD SUCCESSFUL, 60 tests, 0 fallos**.
- Gate Android completo `cd app && ./gradlew --no-daemon :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:assembleDebug` → **BUILD SUCCESSFUL**. Tests reales contados desde `app/app/build/test-results`: **212 tests por variante (debug y release), 0 fallos, 0 errores** (1 skipped por assumption de variante en debug).
- Vectores `docs/migration/vectors/sync-contract.json`: 12 comandos (C3 añade `upload-evidence` y `link-evidence`, ADR-025).
- Lecturas backend: `/catalog` (C4, ADR-026), `/operations`, `/movements`, `/currency-rates`, `/events`.

### Pendiente de validación (no ejecutado)

- `supabase/tests/assert_settlement_batch.sql` contra PostgreSQL/Supabase local (Docker).
- Validación E2E contra backend+Supabase reales (PR-33, opcional y manual).
- Run de CI remoto: pendiente de confirmar en GitHub Actions los runs de `android-app-ci` y `backend-ci` sobre el HEAD de `feat/pay-settlement-batch`; no se da por verde sin URL/SHA/resultado.
- Ratificación formal de los ADR-007 a ADR-024.

## Reejecución — evidencias C3 (rama `feat/sync-evidences`, merge `bcb777b`)

- Sin migración Room nueva (sigue v17). Backend ya tenía el flujo de evidencias (`/evidence`, URL firmada, `/evidence/{id}/complete`, `/evidence-links`); el trabajo fue app + gateway.
- Comandos: `cd app && ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:assembleDebug` → BUILD SUCCESSFUL; `cd backend && gradle test` → verde. Tests nuevos en `SyncHardeningTest` (encolado upload+links, resolución remota, backfill de evidencias) y `SyncContractTest` (vectores a 12 comandos). El recuento exacto por iteración quedó absorbido en el total de C5 (221/variante); el detalle por commit está en el historial.
- Pendiente igual que el resto: asserts SQL no ejecutados (sin Supabase local), E2E real (PR-33), CI remoto sin confirmar, ratificación ADR-025.

## Reejecución — pull mínimo C4 (rama `feat/sync-pull`, merge `2dc11ad`)

- Migración SQL nueva: `supabase/migrations/20261201000100_tenant_catalog_read.sql` (`query_tenant_catalog`, `security definer`, capability `financial.read`). Assert nuevo: `supabase/tests/assert_tenant_catalog_read.sql` (**escrito, no ejecutado**: requiere Supabase local — pendiente de PR-33).
- Backend: rutas de lectura en `Application.kt` + `FinancialReadQueries.kt`. App: `SyncPull.kt` (catálogo/tasas/movimientos CONFIRMED/operaciones FINALIZED, reconciliación → incidencia `sync-pull:`, informe con conflictos/remoteOnly/failedSections) + métodos del gateway.
- Comandos: gate Android completo → BUILD SUCCESSFUL; `gradle test` backend → verde. 4 tests nuevos de pull en `SyncHardeningTest`.
- Pendiente: assert SQL sin ejecutar, E2E real (PR-33), CI remoto sin confirmar, ratificación ADR-026.

## Reejecución — comandos faltantes C5 (rama `feat/sync-missing-commands`)

- Migración SQL nueva: `supabase/migrations/20261202000100_missing_sync_commands.sql` (`financial_operations.version` + `command_unassociate_external_movement` + `command_update_financial_operation_draft`, `security definer`, capability `operations.operate`, idempotencia por clave, evento de dominio por comando). Assert nuevo: `supabase/tests/assert_missing_sync_commands.sql` (**escrito, no ejecutado**: requiere Supabase local — pendiente de PR-33).
- Sin cambios de esquema Room (sigue v17; `17.json` ya versionado).
- Backend: DTOs `UnassociateMovementRequest`/`UpdateOperationDraftRequest`, `PostgresFinancialCommandRepository`, `FinancialCommandService`, rutas `POST /movement-unassociations` y `POST /operation-draft-updates`; sqlState `40001` mapeado a 409 (antes caía en 503 → reintento infinito). Fix latente: `associateMovement`/`transitionMovement` no estaban en la tabla `last` de `execute` (la clave de idempotencia pisaba el último parámetro de negocio).
- App: `SyncPayloads.unassociateMovement`/`updateOperationDraft`, `OutboxRecorder.entryStatus`/`draftEditContext`, `updateDraft` encola el comando solo cuando `create-operation` está SENT (ADR-027), `unassociate` encola solo si había asociación local, dispatcher resuelve `movementId`/`operationId` vía `remote_id_map`.
- Comandos ejecutados: `cd app && ./gradlew --no-daemon :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:assembleDebug` → **BUILD SUCCESSFUL**; tests reales desde `app/build/test-results`: **221 tests por variante (debug y release), 0 fallos, 0 errores** (1 skipped por assumption en debug). Backend: `gradle test` → **BUILD SUCCESSFUL, 61 tests, 0 fallos**.
- Vectores `docs/migration/vectors/sync-contract.json`: 14 comandos (antes 12). ADR-027 registrado.
- Nuevos tests: `SyncHardeningTest` (`unassociate encola…`, `unassociate y update-draft resuelven ids remotos…`, `edicion tras sent…` actualizado a ADR-027), `FinancialCommandServiceTest.missingSyncCommandsForwardKeyAndHash`, `SyncContractTest` app+backend con los 2 vectores nuevos.

### Pendiente de validación (no ejecutado)

- `supabase/tests/assert_missing_sync_commands.sql` contra PostgreSQL/Supabase local (Docker).
- Validación E2E contra backend+Supabase reales (PR-33, opcional y manual).
- Run de CI remoto: pendiente de confirmar en GitHub Actions los runs de `android-app-ci` y `backend-ci` sobre el HEAD de `feat/sync-missing-commands`; no se da por verde sin URL/SHA/resultado.
- Ratificación formal de los ADR-007 a ADR-027.

## Reejecución — validación SQL real PR-33/C6 (rama `feat/pr33-integration`)

- Nuevo runner `supabase/tests/run_asserts.sh`: crea una base PostgreSQL desechable, aplica `bootstrap.sql` + las 26 migraciones en orden y ejecuta **todos** los `assert_*.sql`. Uso local: `ASSERT_PG_CONTAINER=<contenedor> supabase/tests/run_asserts.sh` o `DATABASE_URL=... supabase/tests/run_asserts.sh`. Manual, no requisito de los flujos offline.
- `backend-ci.yml` ahora invoca el runner (la lista hardcodeada anterior dejaba fuera los asserts de liquidación, lote, catálogo, comandos faltantes y ciclo completo).
- Resultado real: **16 asserts OK, 0 fallidos** contra PostgreSQL 17 en contenedor Docker (`tucambio-pg-test`), incluida la nueva `assert_full_business_cycle.sql` (ciclo completo crear → editar borrador → mover → verificar → liquidar → finalizar con replays idempotentes, eventos de dominio verificados).
- El runner destapó 4 asserts escritos pero nunca ejecutados; corregidos en esta rama:
  - `assert_settlement_commands.sql` / `assert_settlement_batch.sql`: cláusulas `exception when`/`when` duplicadas; los asserts verifican como rol postgres (los comandos son `security definer`) y reservan `set local role tucambio_backend` solo para las comprobaciones de denegación de DML.
  - `assert_tenant_catalog_read.sql`: el fixture del rol B necesitaba la capability `financial.read` y la moneda EUR del tenant B.
  - `assert_missing_sync_commands.sql`: lista de capabilities ajustada a las existentes.
- Migración correctiva `20261203000100_operation_draft_amount_mutability.sql`: el trigger `protect_financial_operation_facts` declaraba `requested_amount` inmutable siempre; ahora solo es inmutable fuera del estado borrador (misma guarda que `command_update_financial_operation_draft`). Sin ella el comando C5 fallaba en Postgres real.
- `bootstrap.sql` ahora es tolerante a roles ya existentes (necesario al reejecutar sobre el mismo cluster).
- Pendiente: sync E2E real contra backend+Supabase con fixtures de identidad/tenant (`SUPABASE_URL`, `SUPABASE_ANON_KEY`, `TUCAMBIO_API_URL`); CI remoto sin confirmar; ratificación formal de ADR-007 a ADR-027.
