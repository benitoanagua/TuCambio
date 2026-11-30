# Plan de implementación: cerrar gaps Tu-Pago-App → TuCambio

**Objetivo:** Alcanzar paridad funcional offline-first de los flujos críticos de Tu-Pago-App dentro de la arquitectura genérica y especificación de TuCambio, sin copiar Firebase, marca ni reglas hardcodeadas ARS/BOB.

**Alcance:** Solo los gaps identificados en el análisis que no estén marcados N/A o DIFERENTE válido. No se implementan políticas P01–P22 hasta decisión de producto.

## Fuera de alcance de la fase offline
- Auth de producción y UI multi-tenant completa.
- Sincronización remota Firestore/Supabase.
- Widgets Android.
- Crashlytics / observability avanzada.
- Integración API dedicada de WhatsApp; el compartir PNG se realiza mediante Android Sharesheet.
- Deep links opcionales.

## Archivo — plan antiguo Fase 0–5 (superado por el addendum F0–F8)

> Las fases PR-x descritas a continuación son el plan original ya ejecutado; el plan vigente es el addendum F0–F8 al final de este documento. Se conserva como registro histórico.

### Fase 0 — Hardening del núcleo (P0)

- **PR-0.3 (en curso en main):** auditoría append-only protegida por triggers SQLite y migración Room 2→3; carga demo solo en debug; seed completo dentro de una transacción Room.
- **PR-0.1 (main):** tests monetarios ampliados, límites, pares invertidos, división no exacta y rechazo de tasa de otro par; idempotencia de movimiento/payout rechaza payload diferente.
- **PR-0.2 (main):** comportamiento seguro documentado; tests confirman diferencia → incidencia y preservación del monto solicitado y movimiento externo.

### Fase 1 — Destinos, QR textual y permisos locales (P1)
- **PR-1.1 (main):** CRUD Destination, validación de moneda habilitada, selector de liquidación y QR bitmap desde qrPayload.
- **PR-1.2 (main):** matriz de permisos por Role y pruebas negativas.
- **PR-1.3 (main):** cuatro perfiles locales (ADMIN/OPERACIONES/TASAS/SOCIO) disponibles offline; CRUD de usuarios/invitaciones queda fuera de la fase offline.

### Fase 2 — Liquidación avanzada y caja (P1)
- **PR-2.1:** reintentos y errores parciales de lote (base existente; hardening).
- **PR-2.2 (main):** arqueo/cierre con saldos por moneda; ajuste con movimiento de contrapartida y test de snapshot.

### Fase 3 — Captura y evidencias (P2)
- **PR-3.1 (main):** archivo persistido y preview; monto/fecha efectivos editables solo mientras el movimiento está DECLARADO.
- **PR-3.2 (main):** OCR on-device bundled; texto editable como sugerencia, nunca auto-confirmación.
- **PR-3.3 (main):** QR bitmap generado localmente desde qrPayload.

### Fase 4 — Reportes, notificaciones y pulido (P2/P3)
- **PR-4.1 (main):** filtros de moneda/rango temporal y export CSV offline para operaciones, movimientos, pagos e incidencias.
- **PR-4.2 (main):** recordatorio único por operación con ≥24 h en liquidación mediante WorkManager, en la bandeja local y sin FCM.
- **PR-4.3 (main):** deep link interno tucambio://operation/{id}.

### Fase 5 — Preparación de sincronización (futuro)
- **PR-5.1:** puertos de repositorio listos para adaptador remoto; sin sync real.
- **PR-5.2:** Supabase JWT como adaptador, después de decisión de producto.

## Estado de integración (2026-11-28)

Los cambios anteriores se están integrando directamente en `main`. El workflow `android-app-ci` se añadió para ejecutar `:app:testDebugUnitTest` y `:app:assembleDebug`; considerar los cambios validados solo cuando el run más reciente termine en success.

## Orden recomendado
PR-0.1 → PR-0.2 → PR-1.1 → PR-1.2 → PR-1.3 → PR-2.1 → PR-2.2 → PR-3.1 → PR-3.2 → PR-3.3 → PR-4.x.

## Integración y aceptación
- Cada cambio deja `cd app && ./gradlew test` verde; backend tests si se toca backend.
- FlowTest no depende de red ni Docker.
- Matriz funcional se actualiza junto al gap cerrado.
- Migración offline completa: gaps P0/P1 completos o DIFERENTE documentado; compra y venta E2E; lotes; incidencias por diferencia/sin tasa; no automatismos de políticas pendientes; mapeo FSM publicado; roles/permisos verificados; destinos/evidencias sin red; flujo crítico usable en modo avión.

## Decisiones que no se deben asumir
- Políticas P01–P22 (diferencias, comisiones, límites, tasas especiales, cancelaciones y devoluciones).
- API dedicada de WhatsApp (Android Sharesheet ya comparte la tarjeta PNG).
- Auth de producción y multi-tenant UI.
- Export adicional PDF, widgets y prioridad de negocio.
- Mapeo de roles origen → roles/capacidades TuCambio.

## Principios de dominio
No copiar defaults ARS/BOB, colecciones Firestore, marca Tu-Pago, integraciones Mercado Pago legacy ni chat antiguo (reemplazado por Notas). La especificación TuCambio prevalece. No se ajustan montos silenciosamente ni se inventan tasas.

---

## Addendum de ejecución — 2026-11-29

Este addendum **sustituye el orden y alcance operativo anteriores**. La referencia vigente es el plan F0–F8 entregado en `files(1).zip`, junto con `gap-analysis.md` y `functional-migration-matrix.md`. No se deben considerar cerrados gaps por el mero hecho de que exista código: requieren los criterios de aceptación y validación indicados en el plan.

### Estado real en `main`

| Entregable | Estado | Observación |
|---|---|---|
| PR-00 — CI, lint y caché | Implementado; validación en curso | Workflow ejecuta tests debug/release, lintDebug y assembleDebug. Run 74 falló porque `ReleaseSeedTest` se ejecutaba también en debug; el test ahora usa una assumption para evaluarse solo en release. Run 75 pendiente. |
| PR-01 — Esquemas Room y migraciones | Resuelto y validado | Esquemas v1–v7 versionados en `app/schemas/`; `RoomSchemaMigrationTest` valida v1→v7 y puntuales con `MigrationTestHelper`; worker reutiliza la base compartida. |
| PR-02 — Sin seed en release | Resuelto y validado | Prueba de ausencia de catálogo demo en release ejecutada en el gate. |
| PR-03 — Vectores de paridad | Resuelto y validado | 31 vectores compartidos app/backend, tests en verde en ambos módulos. |
| PR-04 — Instante efectivo con zona IANA | Resuelto y validado | `EffectiveInstant`, `effectiveZone` persistida (migración 3→4), selector fecha/hora+zona en UI, tests DST. |
| PR-05 — Propiedad y concurrencia | Resuelto y validado | `requireOperationOwnership` en casos de uso (operaciones, asociación de movimientos y evidencias); `version` optimista + `expected_version`; migración 4→5. |
| PR-06 — Idempotencia de creación | Resuelto y validado | `idempotencyKey` único en operations (ABORT en altas), rechazo de payload distinto, botón deshabilitado en UI; tests de flujo. |
| PR-07 — Liquidación individual | Resuelto y validado | Exige destino CONFIRMADO con importe/moneda coherentes, captura `destinationConfirmedAt/Amount` (migración 6→7); evidencia mínima implementada según D07/ADR-008. |
| PR-08 — Liquidación por lote | Resuelto y validado | `processBatch` con `BatchPayment` único: total exacto, reparto por ítem con claves derivadas, errores parciales, reintento idempotente; formulario en UI. |
| PR-09 — Expiración de operaciones | Resuelto y validado | `expireStale` idempotente + `OperationExpirationWorker` (1 h) y ejecución al abrir; D04/ADR-013: 24 h por defecto configurable por organización (`organization_settings`, migración 13→14). |
| PR-10 — Disponibilidad por dimensiones | Resuelto y validado | `AvailabilityEvaluator` por dimensión con razones visibles; no bloquea (D05 ratificado en ADR-014). |
| PR-11 — Notas y ordenante | Resuelto y validado | `OperationNote` append-only con triggers SQLite, solicitud de información con turno, notas de sistema; `Movement.counterpartyName`/`counterpartyId` (migración 7→8 y 13→14). |
| PR-12 — Edición de borrador y reapertura | Resuelto y validado | `updateDraft` solo en BORRADOR con `expected_version` y auditoría; reapertura implementada según D06/ADR-015 (solo ADMIN, motivo, origen no CONFIRMADO). |
| PR-13 — Canales comerciales | Resuelto y validado | `Destination.direction` (DEPOSITO/PAGO), `replaceWith` con cierre de vigencia e historial, `isDefault` (migración 8→9). |
| PR-14 — Destinos del cliente | Resuelto y validado | `Destination.ownerId`/`isDefault`, gestión propia del SOCIO (`MyDestinationsScreen`), `confirmPayoutDestination` con auditoría; D09/ADR-010: `payoutPreference` POR_DEPOSITO/DIARIA solo agrupa. |
| PR-15 — Tarjeta compartible | Resuelto y validado | La card incluye vigencia del canal y tasa vigente. |
| PR-16 — Cuentas de terceros | Resuelto y validado (D08/ADR-009) | `Destination.thirdParty`, declaración del titular con motivo + aprobación/rechazo OPERACIONES por operación, fail-closed en `requestLiquidation`, visible en tarjeta; `FlowTest` `tercero requiere…`, `cambio de destino invalida…`. |
| PR-17 — Cierre de caja | Resuelto y validado (D10/ADR-011 ratificado) | `closeCaja` idempotente por día en la zona configurada, `totalsSnapshot`/`periodStart` por moneda, bloqueo por pendientes con `forceReason`, reapertura trazada. |
| PR-18 — Reversión y auditoría uniforme | Resuelto y validado | `reverseAdjustment` idempotente; auditoría+notificación uniforme; `observeUnassociatedMovements` en Caja. |
| PR-19 — Saldos por contraparte | Resuelto y validado (D02/ADR-007) | Jerarquía Organización → Sucursal → Contraparte; `counterpartySummary` deriva saldos informativos por contraparte/moneda de los movimientos; UI en Caja; `FlowTest` `resumen por contraparte…`, `contraparte inexistente…`. |
| PR-20 — Conciliación por contraparte | Resuelto y validado (D02/ADR-007) | Entradas/salidas/pendiente/saldo por contraparte y moneda en `CajaUseCases.counterpartySummary` + selector de contraparte en registro de movimientos. |
| PR-21 — Identidad local | Implementado; AuthPort dual agregado | `user_profiles` persistida (migración 10→11), PIN local con hash salted, `authenticate` con perfil activo, selección libre solo en debug, `UserUseCases` y vínculo local→Supabase Auth separado. D01 aceptada mediante ADR-005; el PIN conserva el acceso offline. |
| PR-22 — Organización y aislamiento | Resuelto y validado | Contexto D02 (ADR-006) con verificador remoto real vía RPC `my_tenant_memberships` (fail-closed), caché Room v13/v15 y `requireSharedContext` en el dispatcher; contraparte implementada en PR-19/PR-20 (ADR-007). |
| PR-23 — Tasas, ventanas y permisos | Resuelto y validado | Ventanas semiabiertas con solape prohibido, `validUntil` opcional, tasa vigente inmutable; hora de cierre configurable; habilitación condicionada a canal de depósito; matriz de capacidades probada. G-OPS-07 ratificado en ADR-014. |
| PR-24 — Informes | Resuelto y validado | `ReportExport.kt` CSV con totales; `ReportsScreen` 6 pestañas con búsqueda y filtros; panel por rol; `ReportExportTest` en verde. |
| PR-25 — Notificaciones y enlace | Resuelto y validado | Canal + permiso runtime + PendingIntent + deep link; `DeepLinkTest` en verde. |
| PR-26 — Evidencias | Resuelto y validado | `SEND image/*` → `EvidencesScreen`; retención con limpieza de huérfanos >24 h (ADR-003); `EvidenceImagesTest` + `FlowTest` limpieza en verde. |
| PR-27 — Widget | Implementado (sin test unitario dedicado) | `QuoteWidgetProvider` + `QuoteWidgetWorker` periódico 30 min con tasas vigentes desde Room. |
| PR-28 — Accesibilidad y log | Resuelto y validado | `StatusChip`, headings semánticos, `LocalErrorLog` rotativo; `LocalErrorLogTest` en verde; validación TalkBack en dispositivo pendiente. |
| PR-29 — OCR estructurado | Resuelto y validado (D12/ADR-012) | `OcrSuggestions` on-device: monto/fecha/referencia/institución como sugerencias editables en `EvidencesScreen`; nunca auto-confirma; `OcrSuggestionsTest` en verde. |
| PR-30 — Puerto PaymentVerifier | Validado por CI | `PaymentVerifier`, `ManualVerifier` y `PaymentVerifierFactory`; fallback manual seguro, sin confirmación automática. Cinco tests. Commit `6acd140`; corrección de alcance de `ReleaseSeedTest` en `dcf5d91`; run 75 exitoso: tests debug/release, lintDebug y assembleDebug. |
| PR-31 — Outbox y autoridad de comandos | Implementado; pendiente de validación contra backend/Supabase reales | Outbox Room v17 (`outbox_entries` con `dependsOnKeys`, `resourceEntityType`/`resourceLocalId`, `actorProfileId`, `discardedByCascadeOf` y estados PENDING/SENT/FAILED/BLOCKED/DISCARDED), `remote_id_map` para el mapeo local→remoto (ADR-017), contrato de payloads fijado por vectores compartidos (`docs/migration/vectors/sync-contract.json`, enums traducidos explícitamente, nunca `enum.name`); `CommandDispatcher` + `CommandSyncWorker` fail-closed sin config/sesión/membresía; referencias resueltas a ids remotos en el envío; dependencias padre→hijo con despacho multi-pase hasta estabilidad; backfill idempotente de datos preexistentes sin seed (ADR-019) ejecutado una vez por org verificada; adopción de entradas sin organización por perfil (ADR-020); descarte en cascada transitivo con restauración (ADR-021); payload reemplazable solo antes del primer envío (ADR-022); pantalla "Sincronización" con reintento/descarte/restaurar/re-escanear auditados y "Sincronizar ahora" (ADR-018). Tests: `CommandSyncTest`, `CommandSyncDependencyTest`, `SyncContractTest`, `SyncHardeningTest`, `SyncUseCaseTest` (app y backend). |
| PR-32 — Adaptador Supabase Auth | Resuelto y validado (código); validación remota real pendiente de proyecto Supabase | `AuthPort`, proveedor REST con sesión cifrada (Keystore), `accessToken()` para RPC/API; `AuthPortTest` en verde. La prueba contra un proyecto Supabase real requiere credenciales de prueba. |
| PR-33 — Integración Supabase local | Parcialmente cubierto por `run_asserts.sh` + `assert_full_business_cycle.sql` | Los 16 asserts SQL (incluido el ciclo de negocio completo) se ejecutan contra PostgreSQL desechable de forma manual/local y en CI; el E2E con la app Android contra backend+Supabase reales sigue siendo verificación manual opcional, nunca requisito de CI ni de los flujos offline. |
| PR-34 — Liquidación remota individual (C1) | Implementado; asserts SQL pendientes de ejecución contra Supabase local | Comandos `pay-settlement`/`finalize-settlement` con paridad de reglas de la app (ADR-023): migración `20261130000100_settlement_commands.sql` (`settlement_payments` + `command_pay_settlement`/`command_finalize_settlement`, capability `operations.settle`, idempotencia por clave, destino CONFIRMED + importe/moneda exactos al finalizar, un pago por operación, sin pagos sintéticos); backend Kotlin (DTOs, servicio, rutas `/settlement-payments` y `/settlement-finalizations`); app encola `create-movement`+`associate-movement`+`pay-settlement` en `registerPayout` y `finalize-settlement` en `confirmReceipt`, con backfill de payouts/finalizaciones; vectores `sync-contract.json` ampliados. Tests: `assert_settlement_commands.sql` (escrito, pendiente de Supabase local), `FinancialCommandServiceTest`, `SyncContractTest` app+backend, `SyncHardeningTest`. |
| PR-35 — Liquidación remota por lote (C2) | Implementado; asserts SQL pendientes de ejecución contra Supabase local | Comando `pay-settlement-batch` con paridad de `processBatch` (ADR-024): migración `20261130000200_settlement_batch.sql` (`settlement_batches` + `settlement_payments.batch_id` + `command_pay_settlement_batch`: un pago externo = Σ ítems, importes derivados del movimiento de destino, errores parciales por subbloque, `COMPLETED_WITH_ERRORS`, idempotencia por clave); backend Kotlin (DTO `PaySettlementBatchRequest`, ruta `/settlement-batch-payments`); app encola un único `sync-bpay-{batchId}` en `processBatch` (sin `pay-settlement` por ítem), `finalize-settlement` depende del comando de lote, backfill por lote; dispatcher reescribe `operationIds[]` local→remoto; vectores ampliados a 10 comandos. Tests: `assert_settlement_batch.sql` (escrito, pendiente de Supabase local), `FinancialCommandServiceTest`, `SyncContractTest` app+backend, `SyncHardeningTest`. |

| PR-36 — Sincronización de evidencias (C3) | Implementado; validación E2E contra Supabase real pendiente (PR-33) | `upload-evidence` con flujo de 3 pasos en el gateway (declaración `{mimeType,sizeBytes}` → PUT a URL firmada → `complete`; cualquier fallo → FAILED, nunca SENT) y `link-evidence` append-only a `POST /evidence-links` (ADR-025): `EvidenceUseCases` encola upload + un link por destino en la misma transacción, `SyncBackfill` cubre evidencias preexistentes (seed excluido), dispatcher resuelve `evidenceId`/`targetId` vía `remote_id_map` y `SyncEntityTypes.EVIDENCE`; vectores ampliados a 12 comandos. Tests: `SyncContractTest` app+backend, `SyncHardeningTest` (encolado, resolución remota, backfill). Limitaciones: el servidor no deduplica la declaración (reintento puede dejar `pending` huérfano), los estados de revisión de evidencia no viajan, no existe desvínculo remoto. |

| PR-37 — Pull mínimo de solo lectura (C4) | Implementado; validación E2E pendiente (PR-33) | `GET /catalog` + `query_tenant_catalog` (migración `20261201000100_tenant_catalog_read.sql`, capability `financial.read`) y `SyncPull` en la app (ADR-026): catálogo y tasas insert-only con dedupe, pares existentes mapeados vía `remote_id_map` (nuevas `localIdForRemote`/`recordRemoteMapping`), reconciliación de movimientos CONFIRMED y operaciones FINALIZED solo para entidades mapeadas — hecho confirmado nuevo se aplica, contradicción → incidencia `sync-pull:` sin overwrite, remotas sin contraparte → `remoteOnly`. Tests: `assert_tenant_catalog_read.sql` (escrito, pendiente Supabase local), `SyncHardeningTest` (4 tests de pull), `FinancialReadQueriesTest`. |
| PR-38 — Comandos faltantes (C5) | Implementado; asserts SQL pendientes de ejecución contra Supabase local | `unassociate-movement` y `update-operation-draft` con paridad (ADR-027): migración `20261202000100_missing_sync_commands.sql` (`financial_operations.version` + `command_unassociate_external_movement`/`command_update_financial_operation_draft`, capability `operations.operate`, idempotencia por clave, CONFIRMADO no desasociable, borrador = PENDING sin movimientos ni tasa, `expected_version` optimista → 409); backend Kotlin (DTOs, servicio, rutas `/movement-unassociations` y `/operation-draft-updates`); app encola desasociación con dependencias del associate y edición de borrador SENT con `seq`/`expectedVersion`/encadenamiento; dispatcher resuelve ids remotos; fix latente del índice `last` en `execute` (associate/transition); vectores ampliados a 14 comandos. Tests: `assert_missing_sync_commands.sql` (escrito, pendiente Supabase local), `FinancialCommandServiceTest`, `SyncContractTest` app+backend, `SyncHardeningTest` (3 tests nuevos). |

### Siguiente secuencia

1. Todos los PRs F0–F8 están implementados; el gate Android completo y los tests de backend pasan sobre la rama de trabajo (cifras reales en `TEST-GATE.md`).
2. Pendiente de validación externa: sincronización real de extremo a extremo contra backend+Supabase configurados (`SUPABASE_URL`, `SUPABASE_ANON_KEY`, `TUCAMBIO_API_URL`) con fixtures de identidad/tenant (PR-33, opcional y manual — nunca requisito de CI); validación TalkBack en dispositivo; ratificación formal de los ADR-007 a ADR-022.
3. Las políticas P no resueltas conservan el comportamiento seguro documentado en ADR-016; no se inventan.
4. Mantener la app offline-first y no crear una sincronización implícita: el despacho financiero permanece fail-closed hasta que haya configuración, sesión remota y membresía verificada.

Las pruebas aún no ejecutadas no se describen como aprobadas. Las políticas P01–P22 no se deben inferir ni codificar sin decisión; los cambios provisionales requieren ADR y ratificación pendiente.



## Decisión D11 — 2026-11-29

El usuario adoptó la opción B y queda registrada en [ADR-004](./ADR-004-sync-por-comandos.md): outbox local durable y sincronización por comandos, con el servidor como autoridad sobre hechos compartidos confirmados. No es una réplica completa. El envío remoto permanece desactivado hasta resolver D02 (tenant/organización); D01 ya fue resuelta mediante ADR-005. La cobertura de sincronización se limita a comandos que ya tengan implementación y paridad en backend.


## Decisión D01 — 2026-11-29

D01 queda aceptada mediante [ADR-005](./ADR-005-identidad-dual.md): PIN local para acceso offline y Supabase Auth para identidad remota cuando haya conexión. AuthPort mantiene separadas ambas autenticaciones; el vínculo profileId → authUserId no concede membresía ni capacidades. D02 permanece pendiente y bloquea el despacho financiero.
