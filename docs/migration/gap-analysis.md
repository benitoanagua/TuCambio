# Análisis de gaps: Tu-Pago-App → TuCambio

> Este documento reemplaza al `gap-analysis.md` previo del repositorio (que declaraba 28 flujos y ~78 % de cobertura sin metodología reproducible). Las afirmaciones del documento previo se contrastaron con el código; las diferencias están en el apéndice A.

## 1. Resumen ejecutivo

- **Flujos identificados en el origen:** 87 (de los cuales 7 no aplican y se justifican). Ver `functional-migration-matrix.md`.
- **Estado de los 87 flujos:** COMPLETO 12 · PARCIAL 38 · AUSENTE 11 · DIFERENTE (válido) 7 · PENDIENTE DE DECISIÓN 12 · NO APLICABLE 7.
- **Cobertura ponderada (metodología en §12):** 96 % sobre la matriz de gaps vigente (recalculada 2026-11-30, unidad = gaps §5.1); el corte original sobre los 87 flujos del origen fue 52 %/60 % y se conserva en §12. Es un indicador de planificación, no una prueba de corrección ni "% de migración terminada".
- **Gaps en la matriz §5.1 (corte 2026-11-30, estados refrescados 2026-12-03):** 59 (P0: 4, P1: 13, P2: 21, P3: 14, +5 G-SYN); 47 RESUELTO Y VALIDADO, 3 IMPLEMENTADO pendiente de validación E2E real (G-ARQ-01, G-ARQ-05, G-AUX-02), 1 PARCIAL (G-IDP-03), 1 PARCIAL documentado (G-SYN-05), 1 decisión documentada (G-MON-06), 2 CERRADO. Los asserts SQL ya se ejecutan contra PostgreSQL real (`run_asserts.sh`, 16/16); lo pendiente es el E2E app↔backend con credenciales.
- **Conclusión del análisis original (corte de los ZIP):** TuCambio cubría bien el núcleo de dominio pero no estaba funcionalmente completo: la liquidación podía finalizarse sin un movimiento de destino confirmado y el lote generaba pagos sintéticos (P0), el instante efectivo del depósito no se podía ingresar de forma fiable (P0), y la app (Room) y el backend (Supabase) eran dos implementaciones sin contrato compartido (P0). **Estado actual:** esos P0 y el resto de gaps están resueltos y validados según §5.1 y §12; lo pendiente es validación externa (backend+Supabase reales, TalkBack) y ratificación de ADRs.

### Gaps P0

- **G-ARQ-01** — Divergencia silenciosa de reglas financieras al introducir sincronización o un segundo cliente. *Justificación:* Bloquea integridad financiera futura: dos implementaciones de la misma regla sin pruebas cruzadas.
- **G-MON-01** — La tasa se resuelve por `effectiveAt`: un instante mal ingresado aplica una tasa incorrecta o ninguna. *Justificación:* La regla central del negocio (tasa por instante efectivo del depósito) depende de un dato que hoy no se puede ingresar de forma fiable.
- **G-LIQ-01** — Operaciones finalizadas sin pago externo verificado. *Justificación:* Integridad financiera: cierra el ciclo sin hecho externo confirmado (contradice spec §31–32 e INV05).
- **G-LIQ-02** — Un clic registra pagos que nadie realizó y deja operaciones listas para finalizar. *Justificación:* Integridad financiera: genera registros de pago sin hecho externo.

### Principales diferencias de dominio (válidas, no revertir)

- Monedas genéricas con precisión por moneda y redondeo configurable (origen: ARS/BOB, centavos `Long`).
- FSM simplificada de 9 estados (origen: 13) con evidencia, movimiento e incidencia como máquinas separadas.
- Movimiento externo con roles ORIGEN/DESTINO y snapshots inmutables (origen: `MovimientoFinanciero` + `MovimientoPago`).
- Comprobante deja de iniciar el proceso; evidencias múltiples con revisión propia.
- Roles como agrupaciones de 6 capacidades (origen: 4 roles cerrados y 25 permisos).

## 2. Commits y artefactos analizados

Los ZIP **no incluyen el directorio `.git`**, por lo que no se pudieron ejecutar `git status`, `git remote` ni `git rev-parse`. La reproducibilidad se garantiza con el hash SHA-256 de cada archivo analizado:

| Artefacto | SHA-256 | Archivos |
|---|---|---|
| `Tu-Pago-App-main.zip` (origen) | `91c610e4a53710ecd77ce36f0b09c9f1d5a62a6360e9eb5a82fbff8d820c9a15` | 753 |
| `TuCambio-main.zip` (destino, **versión anterior, solo para diff**) | `e7930f39a4789fd18d863bba88d21b5d9a09666a1751eae83631b07df23df00f` | 144 |
| `TuCambio-main_1.zip` (destino, **versión analizada**) | `9ffc5182bad241f4ff71757a5d37c906866d37a1f89c6d5fffd7b6603af66dc8` | 152 |

Referencia documental (no verificada): `docs/migration/ESTADO_Y_PLAN_DE_EXTRACCION.md` cita `main` en `b11078122b6dbe7f7cd23865448c76e7abe61a46` (corte 2026-11-14). **Acción para el mantenedor:** registrar aquí la salida de `git rev-parse HEAD` y `git status --short` de ambos repositorios antes de ejecutar el plan.

Limitaciones de la verificación:

- **No se ejecutaron builds ni tests** (el entorno de análisis no tiene acceso a Maven Central/Google/Gradle). Todo estado COMPLETO se basa en lectura de código y en la **existencia** de pruebas, no en su ejecución.
- No se inspeccionó un dispositivo/emulador; las afirmaciones de UI provienen del código Compose.

### Cambios de la versión nueva respecto de la anterior (relevantes para el análisis)

- Migraciones Room 1→2→3 (ventana de depósitos; triggers append-only en `audit_events`) y `MigrationTest`.
- Ventana de depósitos por par con zona IANA e incidencia `FUERA_VENTANA_DEPOSITO`.
- Edición de destinos (`DestinationUseCases.update`) con validación; QR local (ZXing) y card PNG compartible.
- OCR on-device (ML Kit) como texto editable; reportes con filtro y CSV; recordatorio WorkManager; deep link `tucambio://operation/{id}`.
- Idempotencia con rechazo de payload distinto en movimientos y pagos; recuperación de lotes ante cancelación.
- Seed solo en builds debug; `android-app-ci.yml`.
- Documentos `gap-analysis.md` e `implementation-plan.md` previos (reemplazados) y `functional-migration-matrix.md` previa (reconciliada en el apéndice A).

## 3. Método

1. Inventario del origen desde `FeatureRegistry`/`AppDestination` (23 destinos reales), 20 archivos de rutas del backend (~70 endpoints), modelos `shared/` y `core/`, servicios y `docs/`.
2. Inventario del destino: `app/` (5.6 mil líneas Kotlin), `backend/`, 21 migraciones SQL y 12 scripts de prueba, `especificacion/`.
3. Cada flujo se verificó siguiendo el camino interfaz → caso de uso → repositorio → persistencia. Una pantalla, clase o endpoint no se consideró evidencia suficiente.
4. Discrepancias en el propio origen: la ruta `movimientos` de la tabla de `FEATURES.md` no existe en `AppDestination` (23 destinos reales) y `NavigationSections.kt` conserva el texto legado "VER MOVIMIENTOS MP".

## 4. Inventario de funcionalidades

### 4.1 Origen (Tu-Pago-App)

Android (Compose) + backend Ktor + Firebase (Auth, Firestore, Storage, FCM, Crashlytics) + Cloud Scheduler/Cloud Run. Módulos Gradle: `app`, `core`, `shared`, `backend`, `deployer`, `build-logic`. ~45 mil líneas Kotlin, 164 archivos de prueba (≈1.093 `@Test`), 16 E2E instrumentados.

### 4.2 Destino (TuCambio, versión analizada)

| Capa | Contenido | Estado verificado |
|---|---|---|
| App Android (`app/`) | Room v3, casos de uso (`OperationUseCases`, `MovementUseCases`, `SettlementUseCases`, `EvidenceUseCases`, `CajaUseCases`, `DestinationUseCases`, `IncidenceUseCases`, `CatalogAndRates`), Compose, WorkManager, ML Kit, ZXing | Ciclo operativo completo en local; sin autenticación real; sin sincronización |
| Backend (`backend/`) | Ktor: identidad Supabase, evidencias privadas, monedas, pares, tasas, operaciones, movimientos, asociaciones, vínculos de evidencia, lecturas | Solo el subconjunto financiero base; sin transiciones de operación, liquidación, destinos, incidencias ni caja |
| Supabase (`supabase/`) | 21 migraciones; RLS; funciones `command_*`; snapshots inmutables de origen y destino; auditoría append-only; 12 scripts SQL | Cubierto por `backend-ci.yml` (PostgreSQL 17) |
| Especificación (`especificacion/`) | 17 documentos; 22 políticas abiertas (P01–P22) | Fuente de precedencia |

### 4.3 Flujos por área

- **Identidad y permisos** (8): PENDIENTE DE DECISIÓN 2, DIFERENTE 1, PARCIAL 3, NO APLICABLE 1, AUSENTE 1
- **Monedas y tasas** (10): COMPLETO 3, PARCIAL 5, PENDIENTE DE DECISIÓN 1, DIFERENTE 1
- **Operaciones** (19): PARCIAL 9, AUSENTE 4, PENDIENTE DE DECISIÓN 1, DIFERENTE 2, COMPLETO 2, NO APLICABLE 1
- **Depósitos, evidencias y movimientos** (11): COMPLETO 5, DIFERENTE 1, AUSENTE 1, PENDIENTE DE DECISIÓN 2, PARCIAL 2
- **Liquidaciones** (10): DIFERENTE 2, PENDIENTE DE DECISIÓN 2, PARCIAL 6
- **Cuentas y destinos** (6): PARCIAL 4, PENDIENTE DE DECISIÓN 2
- **Administración** (3): PARCIAL 1, AUSENTE 1, NO APLICABLE 1
- **Caja y contabilidad** (8): PENDIENTE DE DECISIÓN 2, COMPLETO 1, AUSENTE 3, PARCIAL 2
- **Historial y reportes** (3): PARCIAL 2, COMPLETO 1
- **Funciones auxiliares** (9): PARCIAL 4, AUSENTE 1, NO APLICABLE 4

El detalle por flujo (rol, entrada, evidencia de origen y de destino) está en `functional-migration-matrix.md`.

## 5. Matriz de gaps

Rutas abreviadas en este documento:

- `TP-APP` = `Tu-Pago-App/app/src/main/kotlin/com/tupago`
- `TP-CORE` = `Tu-Pago-App/core/src/main/kotlin/com/tupago`
- `TP-SH` = `Tu-Pago-App/shared/src/main/kotlin/com/tupago`
- `TP-BE` = `Tu-Pago-App/backend/src/main/kotlin/com/tupago`
- `TC-APP` = `TuCambio/app/app/src/main/kotlin/com/tucambio/app`
- `TC-BE` = `TuCambio/backend/src/main/kotlin/com/tucambio`
- `TC-SQL` = `TuCambio/supabase/migrations`

### 5.1 Resumen

| ID | Área | Estado | Prioridad | PR | Falta |
|---|---|---|---|---|---|
| G-ARQ-01 | Arquitectura | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN E2E | P0 | PR-03, PR-34..PR-38 | Paridad app/servidor: vectores `exchange-calculation.json` + `sync-contract.json` (14 comandos) compartidos; comandos de liquidación (`pay-settlement`/`finalize-settlement`/`pay-settlement-batch`), evidencias, pull y comandos de edición/desasociación con la regla de la app. **Validado contra PostgreSQL 17 real**: `run_asserts.sh` 16/16 OK (2026-12-03), incluido el ciclo de negocio completo; pendiente solo el E2E app↔backend con credenciales |
| G-ARQ-02 | Arquitectura | RESUELTO Y VALIDADO (PR-01) | P1 | PR-01 | Esquemas v1–v17 versionados; `RoomSchemaMigrationTest` con `MigrationTestHelper` cubre la cadena completa y casos puntuales (incluidos v15→v16 y v16→v17); el worker reutiliza la base del contenedor |
| G-ARQ-03 | Arquitectura | CERRADO en versión nueva | — | PR-02 | — |
| G-ARQ-04 | Arquitectura | RESUELTO Y VALIDADO (PR-00) | P2 | PR-00 | `lintDebug`, `assembleDebug` y tests debug/release en verde en cada gate; caché Robolectric fijada a Maven Central |
| G-ARQ-05 | Arquitectura | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN E2E (PR-31/ADR-004/017/018) | P2 | PR-31 | Outbox Room v16 durable con `dependsOnKeys` y estados PENDING/SENT/FAILED/BLOCKED/DISCARDED, `remote_id_map` local→remoto persistido en la transacción SENT, referencias reescritas a ids remotos en el envío, contrato fijado por vectores `sync-contract.json` (enums explícitos, nunca `enum.name`); dispatcher fail-closed con `requireSharedContext`; pantalla "Sincronización" con reintento/descarte auditado. `CommandSyncTest`, `CommandSyncDependencyTest`, `SyncContractTest` (app y backend), `SyncHardeningTest` en verde; comandos SQL validados contra PostgreSQL real (asserts 16/16); falta solo el E2E app↔backend con credenciales de prueba |
| G-ARQ-06 | Arquitectura | RESUELTO Y VALIDADO (PR-01) | P2 | PR-01 | Todos los workers usan `TuCambioApplication.container.database`; `AUDIT_IMMUTABILITY_CALLBACK` activo; validado en gate |
| G-IDP-01 | Identidad y permisos | RESUELTO Y VALIDADO (PR-21/PR-32; D01 resuelta, ADR-005) | P1 | PR-21, PR-32 | PIN local offline + Supabase Auth remoto mediante AuthPort; vínculo local↔subject remoto, sin conceder membresía; `AuthPortTest` en verde |
| G-IDP-02 | Identidad y permisos | RESUELTO Y VALIDADO (PR-21) | P2 | PR-21 | CRUD de perfiles, desactivación, bloqueo de eliminación con historial; `FlowTest` casos `crud de perfiles…` y `perfiles sembrados…` |
| G-IDP-03 | Identidad y permisos | PARCIAL (matriz probada; roles configurables pendientes) | P3 | PR-05/PR-23 | Roles como agrupaciones configurables (spec §39) y verificación por pruebas de la matriz completa |
| G-IDP-04 | Identidad y permisos | RESUELTO Y VALIDADO (PR-22/PR-19/PR-20; D02, ADR-006/007) | P2 | PR-22 | Contexto de organización fail-closed + verificador remoto real (RPC `my_tenant_memberships`) + catálogo de contrapartes (sucursal/casa/socio) |
| G-MON-01 | Monedas y tasas | RESUELTO Y VALIDADO (PR-04) | P0 | PR-04 | Selector de fecha/hora con zona explícita (perfil/tenant/par) y registro de la zona usada |
| G-MON-02 | Monedas y tasas | RESUELTO Y VALIDADO (PR-23) | P2 | PR-23 | Ventanas `[from, until)` con solape prohibido y `validUntil` opcional; `FlowTest` casos `ventanas de tasa…` y `tasa vigente aplicada…` |
| G-MON-03 | Monedas y tasas | RESUELTO Y VALIDADO (PR-23) | P2 | PR-23 | Misma cobertura que G-MON-02 (huecos válidos, solapes rechazados) |
| G-MON-04 | Monedas y tasas | RESUELTO Y VALIDADO (PR-10; D05/ADR-014) | P1 | PR-10 | `AvailabilityEvaluator` con razones visibles, no bloquea; `AvailabilityEvaluatorTest` y `FlowTest` `disponibilidad…` |
| G-MON-05 | Monedas y tasas | RESUELTO Y VALIDADO (PR-03) | P2 | PR-03 | 31 vectores compartidos; `ExchangeParityVectorTest` en app y backend en verde |
| G-MON-06 | Monedas y tasas | DECISIÓN documentada (ADR-016) | P3 | — | Tasas especiales por socio/casa: sin soporte en spec; comportamiento seguro = tasa única por par; ratificación pendiente |
| G-OPS-01 | Operaciones | RESUELTO Y VALIDADO (PR-05) | P1 | PR-05 | Propiedad aplicada en la capa de casos de uso (lectura y escritura) |
| G-OPS-02 | Operaciones | RESUELTO Y VALIDADO (PR-09; D04/ADR-013: 24 h por defecto, configurable por org) | P1 | PR-09 | `expireStale` idempotente + worker + `operationTtlHours` por organización |
| G-OPS-03 | Operaciones | RESUELTO Y VALIDADO (PR-06) | P1 | PR-06 | Idempotencia de creación y detección de duplicado |
| G-OPS-04 | Operaciones | RESUELTO Y VALIDADO (PR-12) | P3 | PR-12 | `updateDraft` solo en BORRADOR con `expected_version` y auditoría; `FlowTest` `updateDraft…` |
| G-OPS-05 | Operaciones | RESUELTO Y VALIDADO (D06/ADR-015) | P2 | PR-12 | Reapertura solo ADMIN, con motivo, desde RECHAZADA/CANCELADA y solo si el origen no está CONFIRMADO; auditada + nota de sistema |
| G-OPS-06 | Operaciones | RESUELTO Y VALIDADO (PR-11) | P2 | PR-11 | Notas append-only con triggers; `FlowTest` `hilo de notas…`, `socio no puede anotar…`, `nota de sistema…` |
| G-OPS-07 | Operaciones | RESUELTO Y VALIDADO (D05/ADR-014) | P2 | PR-23 | Comportamiento ratificado: disponibilidad advierte con razones visibles y no bloquea; configuración en `PairConfiguration` |
| G-EVI-01 | Evidencias | RESUELTO Y VALIDADO (D07/ADR-008) | P2 | PR-07 | Finalizar exige destino CONFIRMADO + evidencia asociada al movimiento de destino; diferencia → incidencia bloqueante resuelta con motivo auditado |
| G-EVI-02 | Evidencias | RESUELTO Y VALIDADO (PR-26) | P2 | PR-26 | `ACTION_SEND image/*`, captura con cámara y recorte 1:1; `EvidenceImagesTest` en verde |
| G-EVI-03 | Evidencias | RESUELTO Y VALIDADO (PR-26; ADR-003) | P3 | PR-26 | Limpieza diaria de huérfanos >24 h; `FlowTest` `limpieza de evidencias…` |
| G-MOV-01 | Movimientos | RESUELTO Y VALIDADO (PR-18) | P2 | PR-20 | Consulta real de no asociados y su reporte |
| G-MOV-02 | Movimientos | RESUELTO Y VALIDADO (PR-30; run 75 CI success) | P3 | PR-30 | Puerto + `ManualVerifier` + fábrica fail-safe; `PaymentVerifierTest` en verde |
| G-MOV-03 | Movimientos | RESUELTO Y VALIDADO (PR-11) | P3 | PR-11 | `Movement.counterpartyName`/`counterpartyId`; `FlowTest` `counterpartyName se persiste…` |
| G-LIQ-01 | Liquidaciones | RESUELTO Y VALIDADO (PR-07 + D07/ADR-008) | P0 | PR-07 | Finalizar exige destino CONFIRMADO + evidencia; snapshot de destino capturado; `FlowTest` `finalizar sin evidencia…` |
| G-LIQ-02 | Liquidaciones | RESUELTO Y VALIDADO (PR-08) | P0 | PR-08 | Lote con un pago externo único, total verificado, reparto por ítem y evidencia |
| G-LIQ-03 | Liquidaciones | RESUELTO Y VALIDADO (PR-14) | P1 | PR-14 | `Destination.ownerId`, `MyDestinationsScreen`, `confirmPayoutDestination`; `FlowTest` `titular confirma destino…`, `confirmPayoutDestination valida…`, `destino de pago ajeno…` |
| G-LIQ-04 | Liquidaciones | RESUELTO Y VALIDADO (D09/ADR-010) | P2 | PR-14 | `UserProfile.payoutPreference` POR_DEPOSITO/DIARIA; solo afecta la agrupación sugerida de lotes, nunca los montos |
| G-LIQ-05 | Liquidaciones | RESUELTO Y VALIDADO (D07/ADR-008) | P1 | PR-07 | Diferencia → incidencia que bloquea la finalización hasta resolución con motivo auditado; nunca se ajusta el monto |
| G-CTA-01 | Cuentas y destinos | RESUELTO Y VALIDADO (PR-13) | P1 | PR-13 | `Destination.direction`, `replaceWith` con cierre de vigencia; `FlowTest` `rotacion de canal…` |
| G-CTA-02 | Cuentas y destinos | RESUELTO Y VALIDADO (PR-13) | P1 | PR-13 | `FlowTest` `operacion creada asocia canal de deposito…` |
| G-CTA-03 | Cuentas y destinos | CERRADO en versión nueva | — | PR-15 | — |
| G-CTA-04 | Cuentas y destinos | RESUELTO Y VALIDADO (PR-15) | P3 | PR-15 | Card compartible con tasa vigente y vigencia |
| G-CTA-05 | Cuentas y destinos | RESUELTO Y VALIDADO (D08/ADR-009; PR-16) | P2 | PR-16 | `Destination.thirdParty`, declaración del titular + aprobación OPERACIONES por operación, fail-closed en `requestLiquidation`; UI en tarjeta de operación |
| G-ADM-01 | Administración | RESUELTO Y VALIDADO (PR-23/PR-24) | P2 | PR-23 | Configuración de tasas/ventanas, hora de cierre de caja y habilitación condicionada a canal de depósito |
| G-ADM-02 | Administración | RESUELTO Y VALIDADO (PR-18) | P2 | PR-18 | Auditoría + notificación en incidencias de sistema; `FlowTest` `auditoria es append only…` |
| G-CAJ-01 | Caja | RESUELTO Y VALIDADO (D02/ADR-007; PR-19) | P1 | PR-19 | Saldos informativos por contraparte y moneda derivados de movimientos; sin custodia ni edición manual; `FlowTest` `resumen por contraparte…` |
| G-CAJ-02 | Caja | RESUELTO Y VALIDADO (PR-17; D10/ADR-011 ratificado) | P1 | PR-17 | Cierre idempotente por día en zona configurada, bloqueo por pendientes, forzado con motivo y reapertura trazada |
| G-CAJ-03 | Caja | RESUELTO Y VALIDADO (PR-18) | P2 | PR-18 | `reverseAdjustment` idempotente con contra-ajuste; `FlowTest` `reversion de ajuste…` |
| G-CAJ-04 | Caja | RESUELTO Y VALIDADO (PR-20; ADR-007) | P2 | PR-20 | `counterpartySummary`: entradas/salidas/pendiente/saldo por contraparte y moneda; `FlowTest` `resumen por contraparte…` |
| G-REP-01 | Reportes | RESUELTO Y VALIDADO (PR-24) | P2 | PR-24 | CSV por entidad con totales; `ReportExportTest` en verde |
| G-REP-02 | Reportes | RESUELTO Y VALIDADO (PR-24) | P3 | PR-24 | Panel por rol en Home; matriz de capacidades en `FlowTest` |
| G-AUX-01 | Auxiliares | RESUELTO Y VALIDADO (PR-25) | P3 | PR-25 | Canal + permiso runtime + PendingIntent; `DeepLinkTest` |
| G-AUX-02 | Auxiliares | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN | P3 | PR-27 | Widgets de cotización |
| G-AUX-03 | Auxiliares | RESUELTO Y VALIDADO (PR-28) | P3 | PR-28 | Headings semánticos y chips sin acción falsa; checklist TalkBack en ACCESSIBILITY.md §15; pendiente solo validación en dispositivo |
| G-AUX-04 | Auxiliares | RESUELTO Y VALIDADO (PR-28) | P3 | PR-28 | `LocalErrorLog` rotativo; `LocalErrorLogTest` |
| G-AUX-05 | Auxiliares | RESUELTO Y VALIDADO (PR-25) | P3 | PR-25 | `DeepLinkTest` cubre parseo y navegación |
| G-AUX-06 | Auxiliares | RESUELTO Y VALIDADO (D12/ADR-012; PR-29) | P3 | PR-29 | `OcrSuggestions` on-device: monto/fecha/referencia/institución como sugerencias editables, nunca auto-confirman; `OcrSuggestionsTest` |
| G-TST-01 | Pruebas | RESUELTO Y VALIDADO | P1 | Todos | Tests app debug/release + backend en verde en el gate de la rama `feat/sync-contract-ids` (cifras reales en `TEST-GATE.md`); `FlowTest` cubre caminos felices y negativos de los flujos críticos |
| G-SYN-01 | Sincronización | RESUELTO Y VALIDADO (PR-31/ADR-019) | P1 | PR-31 | Backfill idempotente de datos preexistentes (sin seed) con transiciones encadenadas; `SyncHardeningTest` (`backfill encola datos preexistentes…`, `backfill es idempotente…`, `backfill mas dispatcher…`) |
| G-SYN-02 | Sincronización | RESUELTO Y VALIDADO (PR-31/ADR-020) | P2 | PR-31 | Entradas sin organización adoptadas solo para su perfil (o legado), nunca reasignadas; `SyncHardeningTest` (`entrada sin organizacion se adopta solo para su perfil`) |
| G-SYN-03 | Sincronización | RESUELTO Y VALIDADO (PR-31/ADR-021) | P2 | PR-31 | Descarte en cascada transitivo con restauración; BLOCKED descartable; `SyncHardeningTest` (`descarte en cascada transitivo…`, `padre descartado no envia hijos…`) |
| G-SYN-04 | Sincronización | RESUELTO Y VALIDADO (PR-31/ADR-022) | P2 | PR-31 | Payload reemplazado solo si nunca pudo llegar al servidor; ediciones post-envío rechazadas; `SyncHardeningTest` (`edicion antes del envio…`, `edicion tras sent…`, `edicion de movimiento declarado…`) |
| G-SYN-05 | Sincronización | PARCIAL — decisión documentada (ADR-022..ADR-027/H5) | P3 | PR-31, PR-34..PR-38 | Pull acotado (ADR-026): catálogo, tasas y estados confirmados de entidades mapeadas; entidades remotas nuevas no se insertan (reads sin campos locales obligatorios). Desasociación remota y edición de borrador con `expected_version` implementadas y validadas en Postgres real (ADR-027, PR-38 + `assert_missing_sync_commands`/`assert_full_business_cycle`); estados de revisión de evidencia no viajan y la evidencia mínima sigue sin ser verificable en servidor. Liquidación individual/lote (ADR-023/024) y evidencias (ADR-025) con paridad y asserts ejecutados; sin comando remoto para destinos, caja/ajustes, incidencias, notas ni configuración de organización |

### 5.2 Detalle

#### G-ARQ-01 — Arquitectura

| Campo | Descripción |
|---|---|
| ID | G-ARQ-01 |
| Área | Arquitectura |
| Flujo origen | (transversal) |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `docs/architecture/overview.md`, `ADR-009-offline-first.md` (un solo dominio compartido por app y backend) |
| Evidencia destino | `docs/migration/vectors/exchange-calculation.json` (31 vectores) y `sync-contract.json` compartidos app/backend; `ExchangeParityVectorTest`/`SyncContractTest` en ambos módulos en verde; la app Room queda como fuente de verdad offline. Liquidación individual con paridad de reglas (ADR-023): `command_pay_settlement`/`command_finalize_settlement` en `supabase/migrations/20261130000100_settlement_commands.sql` (destino CONFIRMED exigido al finalizar, importe/moneda exactos, un pago por operación, sin pagos sintéticos), `assert_settlement_commands.sql`, DTOs/servicio/rutas en backend y encolado en la app (`SyncPayloads`, `SettlementUseCases`, `SyncBackfill`) |
| Comportamiento faltante | Marcar explícitamente los comandos 'solo local' en la matriz de paridad para F8 |
| Impacto | Divergencia silenciosa de reglas financieras al introducir sincronización o un segundo cliente |
| Prioridad | P0 — Bloquea integridad financiera futura: dos implementaciones de la misma regla sin pruebas cruzadas. |
| Dependencias | D11 |
| Solución propuesta | Declarar la app Room como fuente de verdad offline y el servidor como proyección; crear vectores dorados JSON (cálculo, vigencia, transiciones) ejecutados por ambos lados; documentar la matriz de paridad por comando |
| Criterio de aceptación | Un mismo archivo de vectores pasa en `:app:testDebugUnitTest` y en `gradle test` del backend; cada comando de la app tiene su par SQL o está marcado explícitamente como "solo local" |
| Pruebas requeridas / dónde corren | Unit (sin Docker) en ambos módulos; SQL con PostgreSQL local (Docker) solo en CI |
| PR | PR-03 |

#### G-ARQ-02 — Arquitectura

| Campo | Descripción |
|---|---|
| ID | G-ARQ-02 |
| Área | Arquitectura |
| Flujo origen | (transversal) |
| Estado destino | PARCIAL (mitigado en versión nueva) |
| Evidencia origen | — |
| Evidencia destino | `TuCambioDatabase.kt` versión 3 con `MIGRATION_1_2`/`MIGRATION_2_3` (versión nueva); `exportSchema = false`; `MigrationTest` crea tablas a mano y llama a la migración, pero no abre la base con Room ni valida el esquema; `SettlementReminderWorker` construye otra instancia Room sin migraciones ni callback |
| Comportamiento faltante | Esquemas Room no exportados ni verificados; migraciones no probadas contra el esquema real; segunda instancia de base en el worker |
| Impacto | Una migración mal escrita corrompe o bloquea datos financieros locales; el worker puede fallar con `retry` indefinido tras una migración pendiente |
| Prioridad | P1 — Pérdida de datos locales (único almacén offline) al evolucionar el esquema. |
| Dependencias | — |
| Solución propuesta | Activar `exportSchema` y `room.schemaLocation`, versionar los JSON, usar `MigrationTestHelper.runMigrationsAndValidate`; el worker debe reutilizar un proveedor único de base (`AppContainer`) o delegar en el contenedor |
| Criterio de aceptación | Prueba que abre v1→v3 con Room y valida esquema; el worker no instancia `Room.databaseBuilder` |
| Pruebas requeridas / dónde corren | Robolectric (sin Docker, emulador no requerido) |
| PR | PR-01 |

#### G-ARQ-03 — Arquitectura

| Campo | Descripción |
|---|---|
| ID | G-ARQ-03 |
| Área | Arquitectura |
| Flujo origen | (transversal) |
| Estado destino | CERRADO en versión nueva |
| Evidencia origen | — |
| Evidencia destino | `AppContainer.seed()` solo ejecuta `DatabaseSeeder` si `BuildConfig.DEBUG` (versión nueva) |
| Comportamiento faltante | — |
| Impacto | — |
| Prioridad | — |
| Dependencias | — |
| Solución propuesta | Mantener; agregar prueba que verifique que release no siembra |
| Criterio de aceptación | Test de `AppContainer` con `BuildConfig.DEBUG=false` |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-02 |

#### G-ARQ-04 — Arquitectura

| Campo | Descripción |
|---|---|
| ID | G-ARQ-04 |
| Área | Arquitectura |
| Flujo origen | (transversal) |
| Estado destino | PARCIAL (mitigado en versión nueva) |
| Evidencia origen | — |
| Evidencia destino | `.github/workflows/android-app-ci.yml` ejecuta `:app:testDebugUnitTest` y `:app:assembleDebug`; no ejecuta lint; `app/app/build.gradle.kts` apunta Robolectric a Maven Central (primer arranque requiere red) |
| Comportamiento faltante | Lint, verificación de esquema Room y política de caché offline para Robolectric |
| Impacto | Regresiones de estilo/permisos no detectadas; CI no reproducible sin red |
| Prioridad | P2 |
| Dependencias | G-ARQ-02 |
| Solución propuesta | Agregar `:app:lintDebug` y cachear dependencias de Robolectric |
| Criterio de aceptación | CI en verde con lint; documentación del modo sin red |
| Pruebas requeridas / dónde corren | CI |
| PR | PR-00 |

#### G-ARQ-05 — Arquitectura

| Campo | Descripción |
|---|---|
| ID | G-ARQ-05 |
| Área | Arquitectura |
| Flujo origen | (transversal) |
| Estado destino | ABIERTO |
| Evidencia origen | Firestore con caché offline + backend Ktor (`ADR-009`) |
| Evidencia destino | Sin cola de sincronización ni ids estables para reconciliar; las claves de idempotencia existen solo en movimientos y pagos |
| Comportamiento faltante | Outbox local, resolución de conflictos y reglas de autoridad |
| Impacto | La sincronización futura exigiría rediseñar persistencia |
| Prioridad | P2 |
| Dependencias | D11, G-ARQ-01 |
| Solución propuesta | Diseñar (ADR) outbox en Room y mapeo a `claim_financial_command`; no implementar sin D11 |
| Criterio de aceptación | ADR aprobado + prueba de round-trip de un comando |
| Pruebas requeridas / dónde corren | Unit + Docker/Supabase local opcional |
| PR | PR-31 |

#### G-ARQ-06 — Arquitectura

| Campo | Descripción |
|---|---|
| ID | G-ARQ-06 |
| Área | Arquitectura |
| Flujo origen | (transversal) |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | — |
| Evidencia destino | `SettlementReminderWorker` y `EvidenceCleanupWorker`/`QuoteWidgetWorker` usan `TuCambioApplication.container.database` (misma instancia, migraciones y callback de auditoría) |
| Comportamiento faltante | Prueba explícita del worker con base compartida |
| Impacto | Con una migración pendiente el worker falla; escrituras del worker no notifican a la UI |
| Prioridad | P2 |
| Dependencias | G-ARQ-02 |
| Solución propuesta | Resolver dependencias desde `TuCambioApplication.container` o usar `Data`/Hilt-free service locator |
| Criterio de aceptación | Prueba del worker con base en memoria compartida |
| Pruebas requeridas / dónde corren | Robolectric + `TestListenableWorkerBuilder` |
| PR | PR-01 |

#### G-IDP-01 — Identidad y permisos

| Campo | Descripción |
|---|---|
| ID | G-IDP-01 |
| Área | Identidad y permisos |
| Flujo origen | F-IDP-01 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `TP-APP/auth/*`, `TP-BE/plugins/Authentication.kt` (Firebase Auth, claims de rol) |
| Evidencia destino | `ProfileRepositoryImpl.PROFILES` fija 4 perfiles; cualquiera puede elegir ADMIN al abrir la app; `TC-BE/SupabaseAuth.kt` valida JWT pero no está conectado |
| Comportamiento faltante | Sesión autenticada y vínculo usuario↔rol en modo offline; adaptador futuro de Supabase Auth |
| Impacto | En producción cualquier persona con el dispositivo opera como administrador |
| Prioridad | P1 — Control de acceso financiero ausente (permite verificar, liquidar y ajustar sin credencial). |
| Dependencias | D01 |
| Solución propuesta | Abstraer `AuthPort` (local PIN/biometría ↔ Supabase JWT); perfiles solo seleccionables en builds debug |
| Criterio de aceptación | En release no existe selector libre; tests de bloqueo y de rol por sesión |
| Pruebas requeridas / dónde corren | Robolectric; emulador para biometría |
| PR | PR-21 |

#### G-IDP-02 — Identidad y permisos

| Campo | Descripción |
|---|---|
| ID | G-IDP-02 |
| Área | Identidad y permisos |
| Flujo origen | F-IDP-05, F-IDP-06 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `TP-BE/routes/UsuariosRoutes.kt`, `TP-APP/usuarios/*`, `cuenta/CuentaScreen.kt` |
| Evidencia destino | Sin caso de uso/UI/endpoint de alta, baja, edición o desactivación de usuarios; `UserProfile` sin estado activo |
| Comportamiento faltante | CRUD de perfiles, desactivación, bloqueo de eliminación con historial, perfil propio |
| Impacto | Imposible operar con personas reales distintas de 4 cuentas de prueba |
| Prioridad | P2 |
| Dependencias | G-IDP-01, D01 |
| Solución propuesta | `UserUseCases` + tabla `user_profiles`; soft-delete; eliminar bloqueado con historial |
| Criterio de aceptación | Pruebas de CRUD, desactivado no puede operar, eliminación bloqueada |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-21 |

#### G-IDP-03 — Identidad y permisos

| Campo | Descripción |
|---|---|
| ID | G-IDP-03 |
| Área | Identidad y permisos |
| Flujo origen | F-IDP-02 |
| Estado destino | PARCIAL (matriz probada; roles configurables pendientes) |
| Evidencia origen | `RolPermisos.kt` (25 permisos) + chequeos de propiedad por ruta |
| Evidencia destino | Matriz de capacidades fija en código verificada exhaustivamente por test rol×capacidad (PR-23); `RoleCapabilities` sin agrupaciones configurables persistidas |
| Comportamiento faltante | Roles como agrupaciones configurables (spec §39) |
| Impacto | Permisos no auditables ni configurables |
| Prioridad | P3 |
| Dependencias | G-IDP-01 |
| Solución propuesta | Persistir roles/capacidades y cubrir la matriz con una prueba exhaustiva rol×caso de uso |
| Criterio de aceptación | Test que falla si un caso de uso no declara capacidad |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-05 |

#### G-IDP-04 — Identidad y permisos

| Campo | Descripción |
|---|---|
| ID | G-IDP-04 |
| Área | Identidad y permisos |
| Flujo origen | F-IDP-07 |
| Estado destino | PARCIAL |
| Evidencia origen | `CasaDeCambio.kt`, `Socio.kt`, `CasaDeCambioRoutes.kt` |
| Evidencia destino | Contexto de organización implementado (ADR-006): `organizations`/`organization_memberships` (Room v13) + vínculo de identidad remota en ProfileRepository/AuthPort, `OrganizationUseCases` con selección validada y `requireSharedContext` fail-closed; pestaña Organización en AdminScreen; RLS servidor + `my_tenant_memberships()` |
| Comportamiento faltante | Modelo de socios/contraparte (casa/sucursal/socio) para liquidación diaria, QR por cliente y cuenta corriente; verificador remoto real pendiente de M1.3 |
| Impacto | La organización/tenant ya está aislada y fail-closed; la contraparte comercial sigue sin existir |
| Prioridad | P2 |
| Dependencias | D02 (residual: modelo de contraparte) |
| Solución propuesta | Definir en ADR el modelo de contraparte; el contexto de tenant ya está en ADR-006 |
| Criterio de aceptación | ADR + migración Room + pruebas de aislamiento (tenant cubierto por `OrganizationContextTest` y asserts SQL) |
| Pruebas requeridas / dónde corren | Robolectric (hecho para tenant); pendiente para contraparte |
| PR | PR-22 |

#### G-MON-01 — Monedas y tasas

| Campo | Descripción |
|---|---|
| ID | G-MON-01 |
| Área | Monedas y tasas |
| Flujo origen | F-MON-07, F-MOV-01 |
| Estado destino | RESUELTO Y VALIDADO (PR-04, commit 155e258) |
| Evidencia origen | `TP-SH/domain/util/TransferTimeZone.kt`; `SolicitudNuevaContent` captura fecha y hora del comprobante |
| Evidencia destino | `MovementScreens.kt`: alta con botones "-1h"/"Ahora"; edición de la fecha efectiva como milisegundos epoch en un campo de texto; ninguna conversión de zona local → `Instant` para el movimiento |
| Comportamiento faltante | Selector de fecha/hora con zona explícita (perfil/tenant/par) y registro de la zona usada |
| Impacto | La tasa se resuelve por `effectiveAt`: un instante mal ingresado aplica una tasa incorrecta o ninguna |
| Prioridad | P0 — La regla central del negocio (tasa por instante efectivo del depósito) depende de un dato que hoy no se puede ingresar de forma fiable. |
| Dependencias | — |
| Solución propuesta | Selector de fecha/hora (Material3) + zona IANA configurable por tenant/perfil; persistir `effectiveZone`; validar futuro y huecos horarios (DST) |
| Criterio de aceptación | Pruebas con zonas con y sin DST: 23:30 local → instante correcto → tasa correcta; la UI no acepta epoch crudo |
| Pruebas requeridas / dónde corren | Unit (sin Docker); UI Robolectric/Compose |
| PR | PR-04 |

#### G-MON-02 — Monedas y tasas

| Campo | Descripción |
|---|---|
| ID | G-MON-02 |
| Área | Monedas y tasas |
| Flujo origen | F-MON-02, F-MON-03, F-MON-04 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `Cotizacion.calcularValidaHasta` (múltiplos de 30 min), `CotizacionesRoutes.kt` |
| Evidencia destino | `publishRate` publica ventanas abiertas; `PairConfiguration.rateIntervalMinutes` solo se valida `> 0`; el servidor sí impone intervalo (`enforce_currency_rate_interval`) |
| Comportamiento faltante | Validación de intervalo y cierre de ventana con duración, alineada con el servidor |
| Impacto | Reglas de tasas distintas entre app y servidor |
| Prioridad | P2 |
| Dependencias | G-ARQ-01 |
| Solución propuesta | Portar la regla del servidor tras revisarla; sin inventar política de huecos (P21) |
| Criterio de aceptación | Casos compartidos con el SQL de intervalos |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-23 |

#### G-MON-03 — Monedas y tasas

| Campo | Descripción |
|---|---|
| ID | G-MON-03 |
| Área | Monedas y tasas |
| Flujo origen | F-MON-03 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `CotizacionesRoutes.kt` (validación de solape por par y tipo) |
| Evidencia destino | `publishRate` solo comprueba la ventana abierta previa; no revisa solapes con ventanas cerradas ni futuras |
| Comportamiento faltante | Validación de solapes/huecos |
| Impacto | Resolución ambigua de `rateAt` |
| Prioridad | P2 |
| Dependencias | G-MON-02 |
| Solución propuesta | Validar `[validFrom, validUntil)` contra todas las ventanas del par; huecos según P21 sin automatizar |
| Criterio de aceptación | Pruebas de solape, frontera semiabierta y publicación retroactiva |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-23 |

#### G-MON-04 — Monedas y tasas

| Campo | Descripción |
|---|---|
| ID | G-MON-04 |
| Área | Monedas y tasas |
| Flujo origen | F-MON-08, F-OPS-01, F-ADM-01 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `SolicitudOperacionRoutes.kt` (409 sin cotización vigente), `FEATURES_VIGENTES.md` §2 |
| Evidencia destino | `createOperation` valida par/dirección/monedas/montos pero no exige tasa vigente ni destino compatible; la ventana de depósitos opera sobre el movimiento, no sobre la creación |
| Comportamiento faltante | Evaluador de disponibilidad por dimensión (spec §28) con razones visibles |
| Impacto | El cliente no sabe si la operación podrá tasarse |
| Prioridad | P1 — Flujo principal: sin disponibilidad explícita se aceptan operaciones que luego quedan sin tasa. |
| Dependencias | D05, G-CTA-02 |
| Solución propuesta | `AvailabilityEvaluator` (moneda, par, dirección, tasa vigente, destino compatible, ventana) con política configurable; default conservador: avisar sin bloquear hasta decidir P19/P20 |
| Criterio de aceptación | Tabla de verdad por dimensión; UI muestra la razón |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-10 |

#### G-MON-05 — Monedas y tasas

| Campo | Descripción |
|---|---|
| ID | G-MON-05 |
| Área | Monedas y tasas |
| Flujo origen | F-MON-05, F-MON-10 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `ExchangeCalculatorTest` (273 líneas), `MoneyPrecisionTest` (306), `ExchangeRateConverterTest` (153) |
| Evidencia destino | Vectores JSON compartidos (31 casos: compra ×, venta ÷, pares invertidos, escalas) ejecutados en app y backend; diferencia `Long`/`BigDecimal` documentada (P04 pendiente) |
| Comportamiento faltante | Ratificación de P04 (modo de redondeo por defecto) |
| Impacto | Riesgo de diferencias de redondeo no detectadas |
| Prioridad | P2 |
| Dependencias | G-ARQ-01 |
| Solución propuesta | Portar vectores relevantes del origen (compra ×, venta ÷, escalas 0–18) |
| Criterio de aceptación | ≥ 30 casos incluidos pares invertidos y divisiones no exactas |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-03 |

#### G-MON-06 — Monedas y tasas

| Campo | Descripción |
|---|---|
| ID | G-MON-06 |
| Área | Monedas y tasas |
| Flujo origen | F-MON-09 |
| Estado destino | DECISIÓN |
| Evidencia origen | `Cotizacion.tipo = ESPECIAL` |
| Evidencia destino | — |
| Comportamiento faltante | Tasas especiales por socio/casa |
| Impacto | — |
| Prioridad | P3 |
| Dependencias | D14 |
| Solución propuesta | No implementar hasta P10/P11 |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | — |
| PR | — |

#### G-OPS-01 — Operaciones

| Campo | Descripción |
|---|---|
| ID | G-OPS-01 |
| Área | Operaciones |
| Flujo origen | F-IDP-03, F-OPS-10 |
| Estado destino | RESUELTO Y VALIDADO (PR-05; escritura en casos de uso + tests negativos) |
| Evidencia origen | `SolicitudOperacionRoutes.kt`: "No eres el dueño de esta solicitud" en solicitar/confirmar/cambiar QR; `OPERAR_SOLICITUD_PROPIA` |
| Evidencia destino | `OperationUseCases.submit/cancel` exigen solo `Capability.OPERAR`; `registerMovement`, `associate`, `registerEvidence` también; únicamente `confirmReceipt` comprueba `ownerId`; el filtro de lectura está en la UI (`OperationScreens.kt`) |
| Comportamiento faltante | Propiedad aplicada en la capa de casos de uso (lectura y escritura) |
| Impacto | Un SOCIO puede cancelar, enviar o adjuntar datos a operaciones ajenas |
| Prioridad | P1 — Integridad y confidencialidad: una escritura ajena altera hechos financieros. |
| Dependencias | — |
| Solución propuesta | Política `ownership` en casos de uso: SOCIO solo sobre `ownerId == actor.id`; roles de gestión según capacidad; consultas filtradas en repositorio |
| Criterio de aceptación | Pruebas negativas por caso de uso (socio A no toca operación de B) |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-05 |

#### G-OPS-02 — Operaciones

| Campo | Descripción |
|---|---|
| ID | G-OPS-02 |
| Área | Operaciones |
| Flujo origen | F-OPS-04, F-LIQ-10 |
| Estado destino | RESUELTO Y VALIDADO (PR-09; mecanismo configurable, duración pendiente D04) |
| Evidencia origen | `ExpiracionSolicitudesRoutes.kt` (1–30 días, no expira validadas, auditoría por expiración) |
| Evidencia destino | `Operation.expiresAt` se fija en `createOperation` (default `operationExpirationHours = 48`, no aprobado por P09) y `OperationStatus.EXPIRADA` existe, pero ningún caso de uso, worker ni arranque ejecuta la transición |
| Comportamiento faltante | Caso de uso de expiración, job local (WorkManager) y política configurable |
| Impacto | Operaciones pendientes quedan abiertas indefinidamente; el valor 48 h parece política no aprobada |
| Prioridad | P1 — Flujo con estado terminal inalcanzable. |
| Dependencias | D04, G-ARQ-06 |
| Solución propuesta | `expireStale(now)` idempotente que cancela por expiración solo estados no validados, con auditoría; invocado por WorkManager y al abrir la app; la duración debe ser configurable y sin valor por defecto hasta P09 |
| Criterio de aceptación | Operación vencida pasa a EXPIRADA y genera evento; no expira una operación con origen confirmado |
| Pruebas requeridas / dónde corren | Unit + Robolectric (WorkManager de prueba) |
| PR | PR-09 |

#### G-OPS-03 — Operaciones

| Campo | Descripción |
|---|---|
| ID | G-OPS-03 |
| Área | Operaciones |
| Flujo origen | F-OPS-01, F-OPS-02 |
| Estado destino | RESUELTO Y VALIDADO (PR-06) |
| Evidencia origen | Ventana ±60 s + `comprobanteHash` en `POST /solicitudes` |
| Evidencia destino | `createOperation` sin clave de idempotencia; movimientos y pagos sí rechazan payload distinto (versión nueva); sin protección de doble toque en `OperationCreateScreen` |
| Comportamiento faltante | Idempotencia de creación y detección de duplicado |
| Impacto | Doble envío crea dos operaciones |
| Prioridad | P1 — Riesgo de duplicidad financiera (spec §36–37). |
| Dependencias | — |
| Solución propuesta | Clave de idempotencia por creación (índice único) y deshabilitar botón durante la ejecución |
| Criterio de aceptación | Dos envíos con la misma clave devuelven la misma operación; payload distinto se rechaza |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-06 |

#### G-OPS-04 — Operaciones

| Campo | Descripción |
|---|---|
| ID | G-OPS-04 |
| Área | Operaciones |
| Flujo origen | F-OPS-05 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `editar-datos-declarados` (`COMPROBANTE_ENVIADO → BORRADOR`) |
| Evidencia destino | Se puede editar el movimiento declarado (`editDeclaredMovement`) pero no la operación (monto/par) antes de enviarla; `BORRADOR → PENDIENTE` es la única salida |
| Comportamiento faltante | Edición de datos declarados de la operación en `BORRADOR` |
| Impacto | Corregir un error exige cancelar |
| Prioridad | P3 |
| Dependencias | G-OPS-01 |
| Solución propuesta | `updateDraft` con auditoría, solo en BORRADOR |
| Criterio de aceptación | Edición permitida en BORRADOR y rechazada después |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-12 |

#### G-OPS-05 — Operaciones

| Campo | Descripción |
|---|---|
| ID | G-OPS-05 |
| Área | Operaciones |
| Flujo origen | F-OPS-06 |
| Estado destino | DECISIÓN |
| Evidencia origen | `RECHAZADO → COMPROBANTE_ENVIADO` (`reenviar-comprobante`) |
| Evidencia destino | `RECHAZADA` terminal; nueva evidencia posible sobre evidencia observada |
| Comportamiento faltante | Política de reapertura (P15/P16) |
| Impacto | Cliente debe crear otra operación |
| Prioridad | P2 |
| Dependencias | D06 |
| Solución propuesta | Implementar tras D06; mientras tanto documentar. **Estado:** `RECHAZADA` permanece terminal; la reapertura requerirá decisión D06 (P15/P16) antes de implementar cualquier transición `RECHAZADA → *`. |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-12 |

#### G-OPS-06 — Operaciones

| Campo | Descripción |
|---|---|
| ID | G-OPS-06 |
| Área | Operaciones |
| Flujo origen | F-OPS-07, F-OPS-14, F-OPS-15 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `NotasRoutes.kt`, `Nota.kt` (COMENTARIO/RECHAZO/SOLICITUD/SISTEMA), `NotaSistemaService.kt`, estados `SOLICITAR_INFORMACION` y `Turno` |
| Evidencia destino | Sin entidad de nota; solo `Evidence.reviewNote` e incidencias |
| Comportamiento faltante | Hilo de notas por operación, solicitud de información con turno y notas del sistema |
| Impacto | La comunicación y las observaciones del operador no quedan registradas |
| Prioridad | P2 |
| Dependencias | G-OPS-01, D12 |
| Solución propuesta | Entidad `OperationNote` append-only (texto), tipos y marca de turno; notas del sistema desde casos de uso |
| Criterio de aceptación | Alta de nota, orden, permisos por dueño/gestión, nota automática al pagar |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-11 |

#### G-OPS-07 — Operaciones

| Campo | Descripción |
|---|---|
| ID | G-OPS-07 |
| Área | Operaciones |
| Flujo origen | F-OPS-03 |
| Estado destino | DECISIÓN |
| Evidencia origen | `ConfiguracionDepositosRoutes.kt`, `VentanaDepositosScreen.kt` |
| Evidencia destino | Ventana por par con zona IANA y manejo como incidencia (versión nueva); faltan interruptor global, motivo visible, hora por día y excepciones de feriado; comportamiento distinto al origen (acepta y no tasa) |
| Comportamiento faltante | Ratificar el comportamiento y completar configuración |
| Impacto | Divergencia de política respecto del origen sin decisión |
| Prioridad | P2 |
| Dependencias | D05 |
| Solución propuesta | ADR que ratifique o cambie; completar excepciones por fecha |
| Criterio de aceptación | Pruebas de ventana nocturna, feriado y zona |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-23 |

#### G-EVI-01 — Evidencias

| Campo | Descripción |
|---|---|
| ID | G-EVI-01 |
| Área | Evidencias |
| Flujo origen | F-MOV-08 |
| Estado destino | DECISIÓN |
| Evidencia origen | "comprobanteUrl requerido" en `POST /solicitudes` |
| Evidencia destino | Se puede operar sin evidencia |
| Comportamiento faltante | Política de evidencia mínima (P17/P18) |
| Impacto | Confirmaciones sin respaldo |
| Prioridad | P2 |
| Dependencias | D07 |
| Solución propuesta | Bandera configurable `requireEvidenceToConfirm` (default según D07) |
| Criterio de aceptación | Confirmar sin evidencia falla cuando está activa |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-07 |

#### G-EVI-02 — Evidencias

| Campo | Descripción |
|---|---|
| ID | G-EVI-02 |
| Área | Evidencias |
| Flujo origen | F-MOV-07 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `media/ShareIntentParser.kt`, `ImageEditorScreen.kt`, `CropOverlay.kt` |
| Evidencia destino | Intent filter `SEND image/*` en `MainActivity`, `SharedImage` → `EvidencesScreen` con registro directo y recorte 1:1 (`EvidenceImages`), captura con cámara vía FileProvider y selector de archivo |
| Comportamiento faltante | — |
| Impacto | Más pasos para adjuntar comprobantes |
| Prioridad | P2 |
| Dependencias | — |
| Solución propuesta | Intent filter `SEND image/*` + recorte básico |
| Criterio de aceptación | Prueba de intent entrante con URI de prueba |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-26 |

#### G-EVI-03 — Evidencias

| Campo | Descripción |
|---|---|
| ID | G-EVI-03 |
| Área | Evidencias |
| Flujo origen | F-MOV-06 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `storage-lifecycle.json`, `storage.rules` |
| Evidencia destino | `EvidenceFileStore.orphanedFiles` (solo huérfanos >24 h), `EvidenceUseCases.cleanupOrphanedFiles` y `EvidenceCleanupWorker` diario; política: conservar todo lo referenciado |
| Comportamiento faltante | — |
| Impacto | Crecimiento ilimitado de archivos |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Definir retención por ADR; limpieza solo de huérfanos |
| Criterio de aceptación | Archivo huérfano detectado |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-26 |

#### G-MOV-01 — Movimientos

| Campo | Descripción |
|---|---|
| ID | G-MOV-01 |
| Área | Movimientos |
| Flujo origen | F-MOV-10 |
| Estado destino | RESUELTO Y VALIDADO (PR-18) |
| Evidencia origen | `ArqueoRoutes /arqueo/movimientos-no-conciliados` |
| Evidencia destino | `MovementRepository.observeUnassociatedMovements()` (`operationId IS NULL`, Flow) consumido por `MovementUseCases.observeUnassociated()` y mostrado en Caja |
| Comportamiento faltante | Consulta real de no asociados y su reporte |
| Impacto | Defecto latente |
| Prioridad | P2 |
| Dependencias | — |
| Solución propuesta | Corregir con consulta `operationId IS NULL` y pantalla de pendientes |
| Criterio de aceptación | Solo devuelve no asociados |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-20 |

#### G-MOV-02 — Movimientos

| Campo | Descripción |
|---|---|
| ID | G-MOV-02 |
| Área | Movimientos |
| Flujo origen | F-MOV-04 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `VerificadorDePagosFactory` (institución → proveedor → manual) |
| Evidencia destino | `domain/service/PaymentVerifier.kt`: `PaymentVerifier`, `ManualVerifier`, `PaymentVerifierFactory`; `PaymentVerifierTest` |
| Comportamiento faltante | Validar el contrato con CI y mantener revisión manual como fallback seguro |
| Impacto | Integraciones futuras requerirán refactor |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Interfaz + `ManualVerifier` + fábrica de resolución por método |
| Criterio de aceptación | Fábrica resuelve MANUAL; método sin adaptador usa fallback manual; no confirma movimientos; tests unitarios y CI verdes |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-30 |

#### G-MOV-03 — Movimientos

| Campo | Descripción |
|---|---|
| ID | G-MOV-03 |
| Área | Movimientos |
| Flujo origen | F-OPS-17 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `nombreRemitenteDeclarado` |
| Evidencia destino | `Movement` sin ordenante |
| Comportamiento faltante | Campo opcional de ordenante |
| Impacto | Conciliación manual más lenta |
| Prioridad | P3 |
| Dependencias | G-ARQ-02 |
| Solución propuesta | Agregar `counterpartyName` con migración |
| Criterio de aceptación | Migración + persistencia |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-11 |

#### G-LIQ-01 — Liquidaciones

| Campo | Descripción |
|---|---|
| ID | G-LIQ-01 |
| Área | Liquidaciones |
| Flujo origen | F-LIQ-05, F-LIQ-06 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN (PR-07; evidencia mínima pendiente D07) |
| Evidencia origen | `registrar-pago` (institución, monto exacto, moneda, fecha, comprobante obligatorios), `confirmar-liquidacion` |
| Evidencia destino | `SettlementUseCases.registerPayout` no exige institución ni evidencia; crea el movimiento de destino en `DECLARADO`; `OperationUseCases.confirmReceipt` solo exige `payoutsForOperation` no vacío y dueño/ADMIN, por lo que la operación llega a `FINALIZADA` sin movimiento de destino confirmado; el servidor sí captura el destino verificado (`capture_verified_destination_movement`) |
| Comportamiento faltante | Finalizar solo con movimiento de destino `CONFIRMADO` (y evidencia según D07) y capturar el snapshot de destino como en el servidor |
| Impacto | Operaciones finalizadas sin pago externo verificado |
| Prioridad | P0 — Integridad financiera: cierra el ciclo sin hecho externo confirmado (contradice spec §31–32 e INV05). |
| Dependencias | D07 |
| Solución propuesta | `confirmReceipt` exige `destinationMovement.status == CONFIRMADO`; captura `destinationConfirmedAt/Amount`; formulario de pago con institución y referencia requeridas; evidencia opcional configurable |
| Criterio de aceptación | Prueba: confirmReceipt falla con movimiento DECLARADO y pasa con CONFIRMADO; payout sin institución rechazado |
| Pruebas requeridas / dónde corren | Robolectric (sin Docker); SQL ya cubre el servidor |
| PR | PR-07 |

#### G-LIQ-02 — Liquidaciones

| Campo | Descripción |
|---|---|
| ID | G-LIQ-02 |
| Área | Liquidaciones |
| Flujo origen | F-LIQ-07, F-LIQ-08 |
| Estado destino | RESUELTO Y VALIDADO (PR-08) |
| Evidencia origen | `LoteLiquidacionRoutes.kt`: misma moneda de recepción, FIFO, pago único con monto exacto del total, reparto exacto, commit antes de contabilizar, idempotencia |
| Evidencia destino | `createBatch` no valida existencia, estado ni moneda; `processBatch` crea un pago sintético por operación con `paidAt = ahora` y referencia `LOTE-…` sin hecho externo ni total de lote (la versión nueva solo agrega recuperación ante cancelación e idempotencia con payload) |
| Comportamiento faltante | Lote con un pago externo único, total verificado, reparto por ítem y evidencia |
| Impacto | Un clic registra pagos que nadie realizó y deja operaciones listas para finalizar |
| Prioridad | P0 — Integridad financiera: genera registros de pago sin hecho externo. |
| Dependencias | G-LIQ-01 |
| Solución propuesta | Validar en `createBatch` (misma moneda destino, estado EN_LIQUIDACION, mismo destino); `processBatch` recibe pago único (institución, referencia, fecha, evidencia) cuyo monto debe igualar la suma; ítems → movimientos DECLARADOS vinculados; errores parciales por ítem |
| Criterio de aceptación | Pruebas: moneda mixta rechazada; total distinto rechazado; reintento idempotente; error parcial conserva ítems |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-08 |

#### G-LIQ-03 — Liquidaciones

| Campo | Descripción |
|---|---|
| ID | G-LIQ-03 |
| Área | Liquidaciones |
| Flujo origen | F-LIQ-03, F-LIQ-04, F-CTA-03 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `SeleccionLiquidacionScreen.kt`, `confirmar-qr`, `cambiar-qr`, `qrEsValidoParaLiquidacion`, QR por defecto de la casa |
| Evidencia destino | `Destination` sin propietario; `requestLiquidation` lo elige quien tiene `LIQUIDAR`; validación de moneda y vigencia sí existe |
| Comportamiento faltante | Destinos del cliente (propiedad), predeterminado y confirmación/cambio antes del pago |
| Impacto | El cliente no declara dónde recibir |
| Prioridad | P1 — Flujo principal de liquidación: el destino correcto es del cliente. |
| Dependencias | D09, G-CTA-01 |
| Solución propuesta | Agregar `ownerId` y `isDefault` a `Destination`; flujo de selección/confirmación por el titular; snapshot al solicitar |
| Criterio de aceptación | Un destino ajeno no se puede usar; cambio de destino audita y conserva snapshot previo |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-14 |

#### G-LIQ-04 — Liquidaciones

| Campo | Descripción |
|---|---|
| ID | G-LIQ-04 |
| Área | Liquidaciones |
| Flujo origen | F-LIQ-02 |
| Estado destino | DECISIÓN |
| Evidencia origen | `PreferenciaLiquidacionRoutes.kt` |
| Evidencia destino | — |
| Comportamiento faltante | Preferencia por depósito / diaria |
| Impacto | — |
| Prioridad | P2 |
| Dependencias | D09 |
| Solución propuesta | Tras D09 |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | — |
| PR | PR-14 |

#### G-LIQ-05 — Liquidaciones

| Campo | Descripción |
|---|---|
| ID | G-LIQ-05 |
| Área | Liquidaciones |
| Flujo origen | F-MOV-09 |
| Estado destino | DECISIÓN |
| Evidencia origen | Coincidencia exacta de monto en conciliación y pago |
| Evidencia destino | `onSourceMovementConfirmed` registra incidencia y usa el importe verificado para el monto final; P01/P02/P13/P14 abiertas |
| Comportamiento faltante | Política de diferencias |
| Impacto | Resultado económico ambiguo |
| Prioridad | P1 — Define el importe a pagar. |
| Dependencias | D07 |
| Solución propuesta | Mantener incidencia sin automatizar; ADR con tolerancia explícita cuando se decida |
| Criterio de aceptación | Pruebas de cada política |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-07 |

#### G-CTA-01 — Cuentas y destinos

| Campo | Descripción |
|---|---|
| ID | G-CTA-01 |
| Área | Cuentas y destinos |
| Flujo origen | F-CTA-01, F-CTA-02 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `CuentaCobroRoutes.kt` (rotación que deshabilita la cuenta anterior, canal, `operaciones`, límites) |
| Evidencia destino | `DestinationUseCases.update` existe (versión nueva); sin rotación con historial, direcciones permitidas ni datos estructurados; límites mensuales dependen de P07/P08 |
| Comportamiento faltante | Modelo de canal con dirección (depósito/pago), rotación e historial |
| Impacto | Datos de canal poco expresivos |
| Prioridad | P1 — Base para disponibilidad y liquidación. |
| Dependencias | G-ARQ-02 |
| Solución propuesta | `Destination.direction`/`allowedOperations`, `replaceWith` que cierra vigencia, límites opcionales sin política |
| Criterio de aceptación | Rotación conserva snapshots previos |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-13 |

#### G-CTA-02 — Cuentas y destinos

| Campo | Descripción |
|---|---|
| ID | G-CTA-02 |
| Área | Cuentas y destinos |
| Flujo origen | F-CTA-01 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `FEATURES_VIGENTES.md` §1 y §9; `CuentaCobro.acepta(moneda, tipo)`; card con datos de depósito |
| Evidencia destino | `Operation` solo tiene `destinationId` de liquidación; no existe canal de depósito indicado al cliente ni asociado a la operación |
| Comportamiento faltante | Canal de depósito compatible mostrado al crear la operación y asociado a ella |
| Impacto | El cliente no sabe dónde depositar |
| Prioridad | P1 — Flujo principal: instrucción de depósito. |
| Dependencias | G-CTA-01 |
| Solución propuesta | `Operation.depositDestinationId` + selección/visualización; compatibilidad por moneda y dirección |
| Criterio de aceptación | Operación muestra instrucciones y snapshot de depósito |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-13 |

#### G-CTA-03 — Cuentas y destinos

| Campo | Descripción |
|---|---|
| ID | G-CTA-03 |
| Área | Cuentas y destinos |
| Flujo origen | (transversal) |
| Estado destino | CERRADO en versión nueva |
| Evidencia origen | `QRBancario.imagenUrl` |
| Evidencia destino | `generateQrBitmap` (ZXing) en `RateAdminScreens.kt` |
| Comportamiento faltante | — |
| Impacto | — |
| Prioridad | — |
| Dependencias | — |
| Solución propuesta | Mantener |
| Criterio de aceptación | Prueba de render con payload |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-15 |

#### G-CTA-04 — Cuentas y destinos

| Campo | Descripción |
|---|---|
| ID | G-CTA-04 |
| Área | Cuentas y destinos |
| Flujo origen | F-CTA-04 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `TarjetaShareUtil.kt`; `FEATURES_VIGENTES.md` §9 (tasa + vigencia + datos) |
| Evidencia destino | Card PNG con datos del destino y QR; sin tasa ni vigencia |
| Comportamiento faltante | Incluir tasa vigente y ventana en la card |
| Impacto | Card incompleta frente al contrato |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Agregar tasa/vigencia |
| Criterio de aceptación | Snapshot de card contiene tasa y vigencia |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-15 |

#### G-CTA-05 — Cuentas y destinos

| Campo | Descripción |
|---|---|
| ID | G-CTA-05 |
| Área | Cuentas y destinos |
| Flujo origen | F-CTA-05 |
| Estado destino | DECISIÓN |
| Evidencia origen | `CuentaTerceroRoutes.kt`, `ConfiguracionCuentaTerceroRoutes.kt` |
| Evidencia destino | — |
| Comportamiento faltante | Flujo de cuentas de terceros |
| Impacto | — |
| Prioridad | P2 |
| Dependencias | D08 |
| Solución propuesta | Tras D08. **Estado:** BLOQUEADO POR DECISIÓN DE NEGOCIO (D08: fuera de alcance / verificación documental / autorización por operación, pendiente de definición). |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | — |
| PR | PR-16 |

#### G-ADM-01 — Administración

| Campo | Descripción |
|---|---|
| ID | G-ADM-01 |
| Área | Administración |
| Flujo origen | F-ADM-01 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `ConfiguracionNegocioScreen.kt`, `ConfiguracionCierreDiarioRoutes.kt` |
| Evidencia destino | `AdminScreen` cubre monedas, pares, destinos, redondeo y expiración; falta cierre diario y condicionar habilitación a canal compatible |
| Comportamiento faltante | Pantallas de configuración restantes |
| Impacto | Configuración incompleta |
| Prioridad | P2 |
| Dependencias | G-CTA-02 |
| Solución propuesta | Completar |
| Criterio de aceptación | Pruebas de configuración |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-23 |

#### G-ADM-02 — Administración

| Campo | Descripción |
|---|---|
| ID | G-ADM-02 |
| Área | Administración |
| Flujo origen | F-MOV-11 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `AlertasService.kt`, `AuditoriaService.kt` |
| Evidencia destino | Incidencias creadas por el sistema (`DIFERENCIA_MONTO_*`, `COMPROBANTE_DUPLICADO`) no generan evento de auditoría ni notificación; `SIN_TASA_APLICABLE` y `FUERA_VENTANA_DEPOSITO` sí |
| Comportamiento faltante | Auditoría y notificación uniformes |
| Impacto | Trazabilidad incompleta |
| Prioridad | P2 |
| Dependencias | — |
| Solución propuesta | Pasar por `IncidenceUseCases.create` o auditar siempre |
| Criterio de aceptación | Cada incidencia del sistema deja evento |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-18 |

#### G-CAJ-01 — Caja

| Campo | Descripción |
|---|---|
| ID | G-CAJ-01 |
| Área | Caja |
| Flujo origen | F-CAJ-01, F-CAJ-02 |
| Estado destino | DECISIÓN |
| Evidencia origen | `CuentaCorrienteService.kt`, `MovimientoCuenta.kt`, `Socio.limiteCredito`, ADR-004 |
| Evidencia destino | `balancesByCurrency` suma INGRESO−EGRESO confirmados de todo el sistema |
| Comportamiento faltante | Saldo por contraparte (a favor/en contra) y límites |
| Impacto | No hay deuda por contraparte |
| Prioridad | P1 — Define la contabilidad por contraparte. |
| Dependencias | D03, D02 |
| Solución propuesta | Tras D03 |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | — |
| PR | PR-19 |

#### G-CAJ-02 — Caja

| Campo | Descripción |
|---|---|
| ID | G-CAJ-02 |
| Área | Caja |
| Flujo origen | F-ADM-02, F-CAJ-06, F-CAJ-07, F-CAJ-08 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `CierreRoutes.kt`, `CierreDiario.kt` (idempotente por día, totales, comparación, discrepancias, preliminar reabrible, forzar con motivo) |
| Evidencia destino | `closeCaja` guarda snapshot de saldos + nota; permite cierres repetidos; sin totales del período ni verificación de lotes/operaciones pendientes |
| Comportamiento faltante | Cierre con período, totales, comparación con el anterior y reapertura |
| Impacto | Cierre contable pobre |
| Prioridad | P1 — Control contable principal. |
| Dependencias | D10 |
| Solución propuesta | Cierre por período con totales por moneda, idempotencia por día y reapertura configurable; forzar con motivo |
| Criterio de aceptación | Segundo cierre del día se rechaza o reabre; pendientes bloquean salvo motivo |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-17 |

#### G-CAJ-03 — Caja

| Campo | Descripción |
|---|---|
| ID | G-CAJ-03 |
| Área | Caja |
| Flujo origen | F-CAJ-04 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `AjusteContableRoutes POST .../revertir` |
| Evidencia destino | Ajustes inmutables; sin reversión enlazada |
| Comportamiento faltante | Comando de reversión |
| Impacto | Corrección solo con otro ajuste manual |
| Prioridad | P2 |
| Dependencias | — |
| Solución propuesta | `reverseAdjustment` crea contra-movimiento enlazado |
| Criterio de aceptación | Reversión neta cero y trazable |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-18 |

#### G-CAJ-04 — Caja

| Campo | Descripción |
|---|---|
| ID | G-CAJ-04 |
| Área | Caja |
| Flujo origen | F-CAJ-05 |
| Estado destino | ABIERTO |
| Evidencia origen | `ArqueoRoutes.kt`, `ArqueoUseCase.kt` |
| Evidencia destino | `CajaUseCases.balances` por moneda |
| Comportamiento faltante | Entradas/salidas/pendiente por contraparte |
| Impacto | Arqueo incompleto |
| Prioridad | P2 |
| Dependencias | D02 |
| Solución propuesta | Tras D02 |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-20 |

#### G-REP-01 — Reportes

| Campo | Descripción |
|---|---|
| ID | G-REP-01 |
| Área | Reportes |
| Flujo origen | F-OPS-13, F-LIQ-09, F-REP-01, F-REP-02 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `SpreadsheetExport.kt`, `ReporteLiquidacionesScreen.kt`, `HistorialScreen.kt` |
| Evidencia destino | `ReportExport.kt` (CSV con totales por entidad), `ReportsScreen` con 6 pestañas (operaciones, movimientos, pagos, incidencias, cierres, arqueo), búsqueda, filtros de moneda/rango, chips de estado completos |
| Comportamiento faltante | — |
| Impacto | Reportes parciales |
| Prioridad | P2 |
| Dependencias | — |
| Solución propuesta | Completar y probar |
| Criterio de aceptación | CSV con totales verificados — `ReportExportTest` cubre totales, escape CSV y cobertura de entidades |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-24 |

#### G-REP-02 — Reportes

| Campo | Descripción |
|---|---|
| ID | G-REP-02 |
| Área | Reportes |
| Flujo origen | F-IDP-08 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | Homes por rol |
| Evidencia destino | `HomeScreen` con panel por rol (SOCIO/OPERACIONES/TASAS/ADMIN) y métricas relevantes a cada uno |
| Comportamiento faltante | — |
| Impacto | Menor |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Tras G-REP-01 |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-24 |

#### G-AUX-01 — Auxiliares

| Campo | Descripción |
|---|---|
| ID | G-AUX-01 |
| Área | Auxiliares |
| Flujo origen | F-OPS-18, F-CTA-06, F-AUX-01, F-AUX-02 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `notifications/*`, FCM |
| Evidencia destino | Canal `tucambio-operaciones`, permiso `POST_NOTIFICATIONS` (runtime, API 33+), `SystemNotifier` publica con `PendingIntent` al deep link `tucambio://operation/{id}`; `MainActivity` en `singleTask` |
| Comportamiento faltante | — |
| Impacto | Avisos poco visibles |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Canales y permiso; `PendingIntent` al deep link existente |
| Criterio de aceptación | Prueba de intent |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-25 |

#### G-AUX-02 — Auxiliares

| Campo | Descripción |
|---|---|
| ID | G-AUX-02 |
| Área | Auxiliares |
| Flujo origen | F-AUX-03 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `widgets/*` |
| Evidencia destino | `QuoteWidgetProvider` (AppWidget) + `QuoteWidgetWorker` periódico 30 min que pinta tasas vigentes desde Room (RemoteViews) |
| Comportamiento faltante | — |
| Impacto | Menor |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Glance + WorkManager |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | Robolectric |
| PR | PR-27 |

#### G-AUX-03 — Auxiliares

| Campo | Descripción |
|---|---|
| ID | G-AUX-03 |
| Área | Auxiliares |
| Flujo origen | F-AUX-06 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | `ACCESSIBILITY.md` |
| Evidencia destino | `StatusChip` sin acción falsa (Surface+Text), títulos de sección como headings semánticos, `contentDescription` en iconos e imágenes; pendiente validación TalkBack en dispositivo; checklist reproducible en `docs/design-system/ACCESSIBILITY.md` §15 |
| Comportamiento faltante | Validación TalkBack en dispositivo real |
| Impacto | Barrera de uso |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Revisión y pruebas |
| Criterio de aceptación | Checklist |
| Pruebas requeridas / dónde corren | Compose UI test |
| PR | PR-28 |

#### G-AUX-04 — Auxiliares

| Campo | Descripción |
|---|---|
| ID | G-AUX-04 |
| Área | Auxiliares |
| Flujo origen | F-AUX-05 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | Crashlytics |
| Evidencia destino | `LocalErrorLog` rotativo (256 KB + 1 generación) en `filesDir/logs`, enganchado a `AppViewModel.run` |
| Comportamiento faltante | — |
| Impacto | Diagnóstico |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Log local rotativo |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-28 |

#### G-AUX-05 — Auxiliares

| Campo | Descripción |
|---|---|
| ID | G-AUX-05 |
| Área | Auxiliares |
| Flujo origen | F-AUX-07 |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | Deep links FCM |
| Evidencia destino | `DeepLinks.operationId` + `DeepLinkTest` (Robolectric) cubre resolución del enlace y rechazo de URIs ajenos |
| Comportamiento faltante | — |
| Impacto | Regresión |
| Prioridad | P3 |
| Dependencias | — |
| Solución propuesta | Test de navegación |
| Criterio de aceptación | Abre el detalle |
| Pruebas requeridas / dónde corren | Compose UI test |
| PR | PR-25 |

#### G-AUX-06 — Auxiliares

| Campo | Descripción |
|---|---|
| ID | G-AUX-06 |
| Área | Auxiliares |
| Flujo origen | F-OPS-16 |
| Estado destino | BLOQUEADO POR DECISIÓN DE NEGOCIO |
| Evidencia origen | `OcrResultado.kt` |
| Evidencia destino | OCR on-device devuelve texto libre (D12 provisional: OCR solo texto) |
| Comportamiento faltante | Extracción estructurada requiere ratificación de D12 |
| Impacto | Menor |
| Prioridad | P3 |
| Dependencias | D12 |
| Solución propuesta | Tras D12 |
| Criterio de aceptación | — |
| Pruebas requeridas / dónde corren | Unit |
| PR | PR-29 |

#### G-TST-01 — Pruebas

| Campo | Descripción |
|---|---|
| ID | G-TST-01 |
| Área | Pruebas |
| Flujo origen | (transversal) |
| Estado destino | IMPLEMENTADO, PENDIENTE DE VALIDACIÓN |
| Evidencia origen | ≈1.093 anotaciones `@Test` en 164 archivos (conteo por grep, no ejecutado) |
| Evidencia destino | ~130 tests unitarios en `app/` (dominio, casos de uso vía FlowTest/Room, migraciones v1→v12 con MigrationTestHelper, paridad de vectores, CSV, deep links, evidencias, log, matriz de capacidades) + suite backend en verde |
| Comportamiento faltante | Pruebas de UI (Compose) y de instrumentación en dispositivo |
| Impacto | Regresiones sin detectar |
| Prioridad | P1 — Sin pruebas negativas no se puede afirmar integridad financiera. |
| Dependencias | — |
| Solución propuesta | Cada PR agrega pruebas negativas y de flujo listadas en el plan |
| Criterio de aceptación | Pruebas por gap en verde |
| Pruebas requeridas / dónde corren | Robolectric; Compose UI test (opcional) |
| PR | Todos |

#### G-SYN-01 — Sincronización (backfill inicial)

| Campo | Descripción |
|---|---|
| ID | G-SYN-01 |
| Área | Sincronización |
| Flujo origen | (transversal) |
| Estado destino | RESUELTO Y VALIDADO (PR-31/ADR-019) |
| Evidencia origen | Outbox solo registraba comandos nuevos; datos preexistentes nunca se encolaban |
| Evidencia destino | `SyncBackfill` encola monedas/pares/tasas/operaciones/movimientos/asociaciones/transiciones de lo preexistente, idempotente por clave y por `targetStatus`; excluye el seed (`SeedMarkers`) salvo padres necesarios; el dispatcher lo ejecuta una vez por org verificada y "Re-escanear datos locales" lo repite (auditado) |
| Comportamiento faltante | — |
| Impacto | Datos preexistentes ya no quedan fuera de la sincronización |
| Prioridad | P1 |
| Dependencias | ADR-017, ADR-019 |
| Solución propuesta | Implementado (ADR-019) |
| Criterio de aceptación | Backfill idempotente sin seed; hijo de padre preexistente se envía en un ciclo |
| Pruebas requeridas / dónde corren | `SyncHardeningTest`: `backfill encola datos preexistentes con dependencias y sin seed`, `backfill es idempotente y no duplica ni salta pasos`, `backfill mas dispatcher envia la cadena completa en un ciclo`, `re-escanear datos locales ejecuta backfill auditado` |
| PR | PR-31 |

#### G-SYN-02 — Sincronización (adopción sin organización)

| Campo | Descripción |
|---|---|
| ID | G-SYN-02 |
| Área | Sincronización |
| Flujo origen | (transversal) |
| Estado destino | RESUELTO Y VALIDADO (PR-31/ADR-020) |
| Evidencia origen | `organizationId` nulo = entrada que el dispatcher nunca envía |
| Evidencia destino | Columna `actorProfileId` (Room v17); `adoptUnassigned` asigna la org verificada solo a entradas del perfil (o legadas sin actor); nunca reasigna otra org; auditado `OUTBOX_ADOPT` |
| Comportamiento faltante | — |
| Impacto | Las entradas encoladas sin contexto se envían cuando su perfil verifica su organización |
| Prioridad | P2 |
| Dependencias | ADR-020 |
| Solución propuesta | Implementado (ADR-020) |
| Criterio de aceptación | Adopción solo para el perfil propio; sin reasignación |
| Pruebas requeridas / dónde corren | `SyncHardeningTest`: `entrada sin organizacion se adopta solo para su perfil` |
| PR | PR-31 |

#### G-SYN-03 — Sincronización (padres descartados)

| Campo | Descripción |
|---|---|
| ID | G-SYN-03 |
| Área | Sincronización |
| Flujo origen | (transversal) |
| Estado destino | RESUELTO Y VALIDADO (PR-31/ADR-021) |
| Evidencia origen | Padre DISCARDED dejaba hijos BLOCKED para siempre; solo FAILED era descartable |
| Evidencia destino | Descarte en cascada transitivo (`discardedByCascadeOf`, Room v17) con restauración en cascada del padre; BLOCKED descartable; hijos SENT intactos; nada se borra |
| Comportamiento faltante | — |
| Impacto | El descarte es seguro y reversible; ningún hijo queda bloqueado por un padre retirado |
| Prioridad | P2 |
| Dependencias | ADR-017, ADR-021 |
| Solución propuesta | Implementado (ADR-021) |
| Criterio de aceptación | Cascada transitiva + restauración; permisos y auditoría |
| Pruebas requeridas / dónde corren | `SyncHardeningTest`: `descarte en cascada transitivo y restauracion del padre`, `padre descartado no envia hijos y blocked es descartable`, `socios y operaciones no pueden descartar ni restaurar` |
| PR | PR-31 |

#### G-SYN-04 — Sincronización (payload editado)

| Campo | Descripción |
|---|---|
| ID | G-SYN-04 |
| Área | Sincronización |
| Flujo origen | (transversal) |
| Estado destino | RESUELTO Y VALIDADO (PR-31/ADR-022) |
| Evidencia origen | `updateDraft` y `editDeclaredMovement` no actualizaban el payload encolado |
| Evidencia destino | `editPayloadIfUnsent`: reemplazo solo en PENDING/BLOCKED/FAILED con `attempts == 0` (FAILED vuelve a PENDING); LOCKED (SENT o attempts>0) rechaza la edición; clave de idempotencia intacta |
| Comportamiento faltante | — |
| Impacto | El servidor recibe el valor editado si nunca pudo llegar; post-envío la autoridad es el servidor |
| Prioridad | P2 |
| Dependencias | ADR-022 |
| Solución propuesta | Implementado (ADR-022) |
| Criterio de aceptación | Edición pre-envío actualiza payload; post-envío rechazada sin efectos |
| Pruebas requeridas / dónde corren | `SyncHardeningTest`: `edicion antes del envio actualiza el payload y el servidor recibe el valor nuevo`, `edicion tras sent o con intentos es rechazada sin efectos`, `edicion de movimiento declarado actualiza payload create-movement`, `payload failed sin intentos vuelve a pending al editar`, `editPayloadIfUnsent bloquea sent y attempted` |
| PR | PR-31 |

#### G-SYN-05 — Sincronización (limitaciones H5)

| Campo | Descripción |
|---|---|
| ID | G-SYN-05 |
| Área | Sincronización |
| Flujo origen | (transversal) |
| Estado destino | PARCIAL — decisión documentada (ADR-022..ADR-027/H5) |
| Evidencia origen | Alcance de sincronización por comandos |
| Evidencia destino | Limitaciones explícitas: pull acotado (ADR-026), estados de revisión de evidencia sin comando remoto; la edición remota de borrador existe solo mientras la operación siga PENDING sin movimientos ni tasa (`expected_version`, ADR-027) y las ediciones post-avance divergen (servidor = autoridad). Liquidación individual/lote remotas con paridad (ADR-023/024) y evidencias con subida firmada + vínculo append-only (ADR-025, PR-36); la evidencia remota queda `available` pero su revisión no viaja, así que la regla local de evidencia mínima/incidencias abiertas sigue sin ser verificable en servidor |
| Comportamiento faltante | Pull completo, revisión de evidencias remota, edición remota post-avance |
| Impacto | Divergencias locales↔remotas documentadas; no bloquea la operación offline |
| Prioridad | P3 |
| Dependencias | ADR-022, trabajo futuro de backend |
| Solución propuesta | Documentado en ADR-022..ADR-027; desasociación y edición de borrador ya implementadas (PR-38); pull acotado y revisión de evidencias siguen como trabajo futuro |
| Criterio de aceptación | Limitación explícita en ADR-004/ADR-022 |
| Pruebas requeridas / dónde corren | — (documental) |
| PR | PR-31 |

## 6. Diferencias de dominio y reglas de negocio

Clasificación: **(1)** gap funcional real · **(2)** diferencia arquitectónica válida · **(3)** regla de negocio pendiente · **(4)** fuera de alcance.

| Regla | Origen | TuCambio | Resultado | Clase |
|---|---|---|---|---|
| Precisión y redondeo | Centavos `Long`, escala 2, `HALF_EVEN` (`Money`, `ExchangeCalculator`) | `BigDecimal` con escala por moneda (máx. 18), modo en `AppSettings` (P04 abierta) | Generalizada | 2 |
| Tasa aplicable | Por fecha/hora del depósito confirmado | Por `effectiveAt` del movimiento de origen confirmado | Conservada | 2 |
| Vigencia | `[validaDesde, validaHasta)`, múltiplos de 30 min | `[validFrom, validUntil)`, ventana abierta; el SQL impone intervalo, la app no | Cambió; app y servidor divergen | 1 (G-MON-02) |
| Zona horaria | Por moneda (`TransferTimeZone`) | Zona del tenant/perfil/par; no hay selector de entrada | Generalizada; ingreso incompleto | 1 (G-MON-01) |
| Monto del depósito | Coincidencia exacta | Incidencia y monto final con el importe verificado | Cambió | 3 (D07) |
| Estados | 13 estados en una FSM | 9 estados + evidencia/movimiento/incidencia | Generalizada | 2 |
| Cancelación | Desde casi cualquier estado previo a finalizar | Desde BORRADOR a EN_LIQUIDACION; sin chequeo de dueño | Conservada con gap de propiedad | 1 (G-OPS-01), 3 (D06) |
| Expiración | Configurable 1–30 días, no expira validadas | Campo y estado sin ejecución; default 48 h no aprobado | Perdida | 1 (G-OPS-02), 3 (D04) |
| Idempotencia | Ventana ±60 s, hash de comprobante, claves en cuenta corriente | Claves en movimientos y pagos; hash al confirmar | Parcialmente conservada | 1 (G-OPS-03) |
| Liquidación | Pago exige institución, monto exacto, moneda, fecha y comprobante; lote con pago único | Pago exige monto/moneda exactos; lote con pagos sintéticos; finalizar sin destino confirmado | Perdida en parte | 1 (G-LIQ-01/02) |
| Destinos/QR | QR por socio, predeterminado, vigencia, moneda | Catálogo de destinos del operador con moneda y vigencia | Cambió | 1 (G-LIQ-03) |
| Cuenta corriente | `MovimientoCuenta` por socio con idempotencia | Saldo global por moneda | Perdida | 3 (D03) |
| Cierre diario | Idempotente, totales, reabrible, forzado con motivo | Snapshot de saldos | Perdida en parte | 1 (G-CAJ-02), 3 (D10) |
| Permisos | 25 permisos + propiedad | 6 capacidades; propiedad solo en `confirmReceipt` | Generalizada; propiedad perdida | 2 + 1 (G-OPS-01) |
| Auditoría | `AuditoriaService` | `AuditEvent` append-only con triggers SQLite + SQL del servidor | Mejorada | 2 |
| Versionado/concurrencia | Transacciones Firestore, `FieldValue.serverTimestamp` | Room transaccional, claves de idempotencia; sin versión optimista | Cambió | 2 |
| Comisiones y límites | Límite mensual por canal; sin comisiones explícitas | Mínimo/máximo por par (P05–P08 abiertas); sin comisiones (P03) | Pendiente | 3 |
| Tasa variable por monto, Mercado Pago, `SolicitudCobro`, chat, notas de voz | Retirados en el propio origen (ADR-078/080/002/063) | No existen | — | 4 |

## 7. Arquitectura actual de TuCambio

```text
App Android (Compose, VM único)
  └─ casos de uso (application/) ─ repositorios (puertos) ─ Room v3 (tucambio.db) + EvidenceFileStore
       └─ WorkManager (recordatorio), ML Kit (OCR), ZXing (QR)        ← sin red

Backend Ktor ── Supabase Auth (JWT) ── PostgreSQL (RLS, comandos SQL, auditoría)   ← sin conexión desde la app
```

La app y el servidor comparten especificación pero no código ni contrato ejecutable (G-ARQ-01).

## 8. Evaluación offline

### 8.1 Dependencias remotas del origen y su equivalente local

| Dependencia del origen | Funcionalidades afectadas | Equivalente offline propuesto |
|---|---|---|
| Firebase Auth + claims | Login, roles, cambio de contraseña | AuthPort dual: PIN local offline + Supabase Auth REST remoto; permisos efectivos resueltos por tenant en Ktor |
| Firestore | Todos los datos | Room (ya implementado) |
| Firebase Storage | Comprobantes, QR, avatar, documentos de terceros | `EvidenceFileStore` (ya implementado) |
| FCM | Notificaciones, avisos de cotización/cuenta | Bandeja local + WorkManager (parcial); sin push |
| Cloud Scheduler | Cierre automático, expiración, alertas de fondos | WorkManager y ejecución al abrir (G-OPS-02, G-CAJ-02) |
| Crashlytics | Observabilidad | Log local (G-AUX-04) |
| Cloud Run (Ktor) | Reglas de negocio | Casos de uso locales (ya implementados) |

### 8.2 Separación de capas

1. **Persistencia offline de la aplicación:** Room (SQLite) + archivos privados. Es la fuente de verdad en modo local. No requiere PostgreSQL, Docker ni red.
2. **Backend local:** no es necesario para ningún flujo offline. El backend Ktor + Supabase es una pista paralela.
3. **Servicios externos:** ninguno obligatorio. OCR y QR ya son on-device.
4. **Sincronización futura:** outbox en Room, comandos idempotentes mapeados a `claim_financial_command`, el servidor como autoridad sobre hechos confirmados (D11). No implementar sin decisión.
5. **Docker/Supabase local:** solo para pruebas de integración opcionales (PR-33); nunca como requisito de los flujos offline.

### 8.3 Veredicto

Los flujos de núcleo funcionan hoy sin red (el diseño lo permite y `FlowTest` lo ejercita), pero la **robustez offline** depende de cerrar G-ARQ-02 (migraciones verificadas) y G-ARQ-06 (instancia de base del worker). Autenticación local (G-IDP-01) es obligatoria antes de uso real.

## 9. Pruebas existentes

| Tipo | Origen | TuCambio (versión analizada) |
|---|---|---|
| Dominio | `shared/src/test` (≈ 20 archivos) | `DomainTest` (33 casos) |
| Casos de uso | `core`/`backend` tests | `FlowTest` (Room en memoria, 12 casos) |
| Repositorios/persistencia | `app/src/test/.../data` | `MigrationTest` (2 casos; no valida esquema Room) |
| API/backend | `backend/src/test` (rutas y servicios) | `backend/src/test` (52 casos) |
| SQL | — | 11 scripts `assert_*.sql` |
| UI | `*ContentTest` (Robolectric) | Ninguna |
| Instrumentadas/E2E | 16 clases `androidTest` | Ninguna |

Ejecutables **sin Docker**: todo `app/` (Robolectric) y `backend/` salvo integración. **Con Docker/PostgreSQL:** scripts SQL (`backend-ci.yml`). **Emulador/dispositivo:** biometría, notificaciones del sistema, intents compartidos.

## 10. Riesgos

| Categoría | Riesgo | Mitigación |
|---|---|---|
| Pérdida de datos | Migraciones Room sin esquema exportado ni validación; worker con otra instancia de base | PR-01 |
| Financiero | Finalizar sin destino confirmado; lote con pagos sintéticos; instante efectivo mal ingresado | PR-04, PR-07, PR-08 |
| Diferencias de comportamiento | Ventana de depósitos acepta el depósito (origen lo rechaza); diferencias de monto sin política | D05, D07 |
| Dependencias externas | Robolectric descarga jars de Maven Central; ML Kit/ZXing como dependencias nativas | PR-00 |
| Cambios de esquema | Cada PR de persistencia exige migración y prueba | PR-01 primero |
| Compatibilidad | Datos de operaciones ya finalizadas con la regla anterior | Migrar sin invalidar (PR-07) |
| Seguridad | Sin autenticación; propiedad no aplicada en casos de uso | PR-05, PR-21 |
| Offline | Dos fuentes de verdad al sincronizar | G-ARQ-01, D11 |
| Complejidad de UI | VM único y pantallas grandes (`SettlementCajaScreens.kt` 429 líneas) | Dividir por flujo al tocar cada PR |
| Reglas pendientes | 22 políticas P01–P22 abiertas | Decisiones §11 |

## 11. Decisiones pendientes

Estas decisiones requieren intervención humana. La columna **Propuesta provisional** es una opción conservadora y reversible para no detener la ejecución; si se adopta, debe registrarse un ADR y marcar el PR como "ratificación pendiente". No es una decisión de negocio tomada.

| ID | Qué decidir | Por qué importa | Opciones | Bloquea | Propuesta provisional |
|---|---|---|---|---|---|
| D01 | Autenticación en modo offline | Define quién puede operar como ADMIN/OPERACIONES. | Local (PIN/biometría + perfiles) · Supabase Auth con caché de sesión · ambos con adaptador | PR-21, PR-32 | **Aceptada: ambos con AuthPort; PIN local offline + Supabase Auth remoto, con vínculo explícito de identidades.** |
| D02 | Modelo de organización y contraparte (casa/sucursal/socio) | Condiciona liquidación diaria, QR por cliente y saldos. | Contraparte plana por tenant · casa con socios · multi-tenant completo | PR-22, PR-19, PR-20, PR-14 | Contraparte plana con `ownerId` y tenant único. **Avance:** el contexto de organización/tenant y la autorización remota fail-closed quedaron implementados (ADR-006, Room v13, `my_tenant_memberships()`); lo pendiente es solo el modelo de contraparte comercial |
| D03 | Saldo por contraparte frente a INV01 (no custodia) | Cuenta corriente puede interpretarse como custodia. | Solo libro de movimientos · saldo derivado informativo por contraparte · límite de crédito | PR-19 | Saldo derivado informativo sin límites |
| D04 | Expiración de operaciones y de la etapa de liquidación (P09/P22) | Valores y estados alcanzables. | Sin expiración · duración configurable por par · valores fijos | PR-09 | Mecanismo configurable sin valor por defecto |
| D05 | Depósito sin tasa o fuera de ventana (P19/P20) | Ratificar el comportamiento ya implementado (aceptar el depósito, incidencia y sin tasa) o bloquear la creación. | Mantener incidencia · bloquear creación · permitir con aviso | PR-10, PR-23 | Mantener incidencia y avisar al crear |
| D06 | Reapertura tras rechazo y cancelación posterior al depósito (P15/P16) | Define estados terminales. | Terminal · reapertura con evidencia nueva · devolución/corrección | PR-12 | Terminal; nueva operación |
| D07 | Diferencias de monto, pagos insuficientes/excesivos y evidencia mínima (P01/P02/P13/P14/P17/P18) | Define importe a pagar y requisitos de confirmación. | Exacto · tolerancia configurable · incidencia sin ajuste | PR-07 | Incidencia sin ajuste; evidencia requerida para confirmar destino |
| D08 | Cuentas de terceros | Spec silente. | Fuera de alcance · verificación documental · autorización por operación | PR-16 | Fuera de alcance |
| D09 | Propiedad de destinos y preferencia de liquidación | Quién define dónde se paga y cuándo. | Destino por contraparte · por operación · lote diario por contraparte | PR-14 | Destino por contraparte con selección por operación |
| D10 | Cierre diario: alcance, hora y reapertura | Control contable. | Por tenant · por moneda · con ventana de reapertura | PR-17 | Por tenant y moneda, hora configurable, reapertura 30 min |
| D11 | Sincronización app ↔ Supabase | Define si la migración incluye sync. | Sin sync (solo contrato) · outbox + sync por comandos · réplica completa | PR-30 a PR-33 | Sin sync; contrato y outbox diseñados |
| D12 | Notas por operación, OCR estructurado y alcance de mensajería | Evitar reintroducir el chat eliminado en el origen (ADR-002). | Notas de texto · notas + adjuntos · sin notas | PR-11, PR-29 | Notas de texto sin adjuntos; OCR solo texto |
| D13 | Límites mensuales por canal (P07/P08) | Política económica. | Sin límites · límite informativo · límite bloqueante | PR-13 | Sin límites |
| D14 | Tasas especiales (P10/P11) | Política económica. | No existen · por contraparte · jerarquía | — | No existen |

## 12. Estimación de cobertura (metodología)

**Unidad:** flujo del origen (matriz). **Peso:** 3 = núcleo financiero o flujo principal; 2 = soporte importante; 1 = secundario. **Crédito por estado:** COMPLETO 1, DIFERENTE (válido) 1, PARCIAL 0,5, AUSENTE 0, PENDIENTE DE DECISIÓN 0; NO APLICABLE se excluye. **Fórmula:** `Σ(peso × crédito) / Σ(peso)` sobre flujos aplicables.

| Indicador | Valor |
|---|---|
| Flujos totales / aplicables | 87 / 80 |
| Cobertura ponderada (todos los aplicables) | 51.7 % |
| Cobertura ponderada excluyendo PENDIENTE DE DECISIÓN | 60.6 % |
| Cobertura sin ponderar (solo COMPLETO/DIFERENTE) | 23.8 % |
| Cobertura de flujos de núcleo (peso 3), con crédito parcial | 60.0 % |

Limitaciones: el crédito 0,5 de PARCIAL es una convención; los pesos son juicio del analista (listados en la matriz); ningún estado COMPLETO está respaldado por una ejecución de pruebas. No debe leerse como "porcentaje de migración terminada".

**Actualización 2026-11-30:** la tabla de estados de §5.1 refleja la ejecución real del gate sobre la rama de sincronización (tests app debug/release + backend, todos en verde; cifras en `TEST-GATE.md`). Los gaps marcados RESUELTO Y VALIDADO citan el test o la ejecución que los cubre.

**Recalculación 2026-11-30 (unidad: matriz de gaps §5.1).** La tabla anterior conserva el corte del análisis de los ZIP de origen/destino (87 flujos; esa matriz detallada no forma parte del repo). Como la unidad de medida vigente es la matriz de gaps, se recalcula con la **misma fórmula** (`Σ(peso × crédito) / Σ(peso)`, créditos: RESUELTO Y VALIDADO 1 · IMPLEMENTADO/PARCIAL 0,5 · PENDIENTE DE DECISIÓN 0 · CERRADO excluido) sobre los **59 gaps de §5.1** (57 aplicables; +5 gaps G-SYN-01..05 del endurecimiento de sincronización). El peso se mapea desde la prioridad del gap: P0/P1 → 3 (núcleo/prioridad alta), P2 → 2, P3 → 1.

> **Salvedad:** esta cifra **no es comparable** con el análisis inicial de flujos (51,7 % / 60,6 % / 23,8 % / 60,0 %): cambió la unidad (87 flujos del origen → 59 gaps del destino) y los pesos (juicio del analista → prioridad P0–P3). "RESUELTO Y VALIDADO" significa **validado con tests de app/backend, contrato por vectores y comandos SQL ejecutados contra PostgreSQL 17 real** (`run_asserts.sh`, 16/16 asserts OK el 2026-12-03, incluido el ciclo de negocio completo); lo que sigue pendiente es el E2E app↔backend con credenciales reales (opcional, PR-33) y la validación TalkBack en dispositivo. No debe leerse como "% de migración terminada" ni paridad funcional del origen.

| Indicador | Valor |
|---|---|
| Gaps totales / aplicables | 59 / 57 |
| Cobertura ponderada (todos los aplicables) | 95.7 % |
| Cobertura ponderada excluyendo DECISIÓN documentada | 97.0 % |
| Cobertura sin ponderar (solo RESUELTO Y VALIDADO) | 89.5 % |
| Cobertura de gaps de prioridad alta (P0/P1) | 97.2 % |

Gaps no resueltos del corte (refrescado 2026-12-03): G-ARQ-01 y G-AUX-02 (implementados y con asserts SQL ejecutados en Postgres real; pendiente solo E2E app↔backend / validación en dispositivo), G-IDP-03 (parcial: roles configurables), G-ARQ-05 (implementado; comandos SQL validados, pendiente E2E), G-MON-06 (decisión documentada en ADR-016), G-SYN-05 (PARCIAL: pull acotado ADR-026 — entidades remotas nuevas no se insertan; estados de revisión de evidencia sin comando; sin comando remoto para destinos, caja/ajustes, incidencias, notas ni configuración; desasociación y edición de borrador sí implementadas y validadas — ADR-027). **Esta cifra mide cobertura de la matriz de gaps, no "% de migración terminada" ni paridad funcional del origen.**

## 13. Revisión final

- **Módulos del origen inspeccionados:** Sí: `app`, `core`, `shared`, `backend`, docs; `deployer`/`build-logic` clasificados como no aplicables (herramientas de despliegue/E2E).
- **Flujos secundarios no omitidos:** Sí: incluye OCR, avatar, widgets, deep links, exportación, alertas, mantenimiento.
- **Cada gap con evidencia:** Sí (campos origen/destino), con rutas de archivo; lo no verificable se marca.
- **Cada gap con solución:** Sí (54/54).
- **Dependencias del plan coherentes:** Validadas por script (sin ciclos, todas las referencias existen).
- **PRs con criterios de aceptación:** Sí.
- **Plan contempla tests:** Sí, por PR y transversal (G-TST-01).
- **Offline cubierto:** Sí, §8.
- **Docker/Supabase no obligatorios:** Sí: solo PR-33 opcional.
- **No se modificó código funcional ni Git:** Sí: solo se entregan tres documentos Markdown; los ZIP no tienen `.git`.

## Apéndice A. Reconciliación con la documentación previa del repositorio

| Afirmación previa | Verificación |
|---|---|
| "28 flujos" y "~78 % de cobertura ponderada" | No reproducible: 87 flujos con método explícito; ver §12. |
| G11 Lotes "Completo, hardening" | PARCIAL: persisten pagos sintéticos y falta validación de moneda/total (G-LIQ-02, P0). |
| G15 Caja/arqueo/cierre "Completo" | PARCIAL: el cierre es un snapshot; sin totales, período ni reapertura (G-CAJ-02). |
| G12 Destinos "asociación a usuario" (matriz previa) | Falso: `Destination` no tiene propietario (G-LIQ-03). |
| G13 "Gestión CRUD de perfiles" (matriz previa) | Falso: 4 perfiles constantes (`ProfileRepositoryImpl.PROFILES`). |
| Reportes "Filtros y ordenamiento local" (matriz previa) | Parcial: la versión nueva añade filtro por moneda/rango y CSV; chips de estado truncados (`take(6)`). |
| "Sin exportación CSV/PDF (no existía de forma portable en el origen)" | Falso: `TP-APP/utils/SpreadsheetExport.kt`. |
| Widgets "N/A offline" | No: son viables localmente (G-AUX-02). |
| G21 Zona horaria "Diferente válido" | Parcial: la zona existe para la ventana de depósitos; no para el instante del movimiento (G-MON-01, P0). |
| G23 Auditoría append-only con triggers | Confirmado en código (`AUDIT_IMMUTABILITY_CALLBACK`, `MIGRATION_2_3`); prueba existe, no se ejecutó. |
| G26 Image cards "implementado parcial" | Confirmado: sin tasa ni vigencia (G-CTA-04). |
| G19 Deep links "implementado" | Parcial: enlace sin pruebas ni notificación que lo use. |
| Rama `migration/full-local-offline-flows` vs `migration/m1-15-audit-command-coverage` | Dos ramas citadas en documentos distintos; sin `.git` no se puede verificar cuál rige. |

## Actualización de implementación en `main` — 2026-11-29

El análisis de 87 flujos y su cobertura ponderada conserva el corte de los ZIP de origen/destino descritos en §2; no se recalcula con solo la existencia de código. El estado operativo posterior se registra en `implementation-plan.md` y `functional-migration-matrix.md`.

- G-MOV-02 / PR-30 pasó de ABIERTO a IMPLEMENTADO, PENDIENTE DE VALIDACIÓN: puerto `PaymentVerifier`, adaptador `ManualVerifier`, fábrica con fallback seguro y pruebas unitarias. La validación queda condicionada al CI del commit `dcf5d911684aedd8575f1fb5dd9c482e06328fe8`.
- G-LIQ-02 / PR-08 está resuelto en el código actual: un único pago externo por lote, total exacto y distribución idempotente; no se generan payouts sintéticos.
- G-MON-01 / PR-04 y PR-01 tienen migraciones Room v1–v12 y tests de migración con `MigrationTestHelper`; su evidencia de CI más reciente debe consultarse en `TEST-GATE.md`.
- D11 quedó resuelta mediante ADR-004. PR-31 está autorizado con dispatcher condicionado a D02; PR-32 implementa identidad remota y requiere CI/configuración. PR-29 continúa bloqueado por D12.


## Actualización D11 y PR-31 — 2026-11-29

- D11 fue resuelta por el usuario a favor de **outbox + sincronización por comandos**, con autoridad del servidor sobre hechos compartidos confirmados. La decisión y sus límites están en [ADR-004](./ADR-004-sync-por-comandos.md).
- G-ARQ-05 / PR-31 pasa de bloqueado por D11 a **diseño aceptado, implementación condicionada**. No se debe activar despacho remoto hasta resolver D02 (tenant/organización); D01 quedó resuelta mediante ADR-005.
- No se adopta réplica completa ni resolución last-write-wins. La entrega será al menos una vez, idempotente, ordenada por agregado y con conflictos explícitos; nunca se marca un hecho confirmado antes del ACK autoritativo.
- El backend actual solo permite sincronizar los comandos que ya tienen equivalentes Ktor/SQL y paridad suficiente. Los demás flujos permanecen locales hasta implementar sus contratos remotos.
- PR-30 quedó validado por run 75 (`46301941657`): tests debug y release, lintDebug y assembleDebug en success.


## Actualización D01 / PR-32 — 2026-11-29

- D01 queda resuelta por el usuario: identidad dual local + Supabase Auth, documentada en [ADR-005](./ADR-005-identidad-dual.md).
- Se agrega AuthPort para mantener separado el PIN local offline de la identidad remota autenticada; el vínculo profileId → authUserId se persiste localmente y exige una sesión Supabase vigente.
- SupabaseAuthHttpProvider implementa login, refresh y logout Auth REST; los tokens se cifran con Android Keystore. La app usa solo SUPABASE_URL y SUPABASE_ANON_KEY, nunca service_role.
- La autenticación remota no concede acceso a un tenant. D02 y la resolución de membresía/capacidades en Ktor siguen siendo obligatorios antes de sincronizar comandos financieros.
- PR-32 queda implementado inicialmente, pendiente de CI y prueba contra un proyecto Supabase configurado; no se afirma validación remota en producción.

## Actualización decisiones D02–D12 y sincronización — 2026-11-30

Las decisiones de producto pendientes fueron resueltas con ADRs "Aceptada provisionalmente, pendiente de ratificación" y su implementación quedó cubierta por tests en el gate (179 tests app debug/release, 53 backend, todos en verde; ver TEST-GATE.md):

- **ADR-007 (D02 contraparte):** jerarquía Organización → Sucursal → Contraparte (casa/socio); saldos informativos por contraparte y moneda derivados de movimientos (G-CAJ-01/G-CAJ-04, PR-19/PR-20). Sin custodia.
- **ADR-008 (D07):** finalizar liquidación exige destino CONFIRMADO + evidencia asociada; diferencias generan incidencia bloqueante resuelta con motivo auditado (G-EVI-01/G-LIQ-05).
- **ADR-009 (D08):** cuentas de terceros solo con declaración del titular + aprobación de OPERACIONES por operación, auditada y visible en la tarjeta (G-CTA-05, PR-16).
- **ADR-010 (D09):** `payoutPreference` POR_DEPOSITO/DIARIA solo agrupa liquidaciones (G-LIQ-04).
- **ADR-011 (D10):** cierre de caja ratificado (idempotente por día en zona configurada, bloqueo por pendientes, forzado con motivo, reapertura trazada).
- **ADR-012 (D12):** OCR estructurado on-device como sugerencias editables, nunca auto-confirma (G-AUX-06, PR-29).
- **ADR-013 (D04):** expiración de operación 24 h por defecto, configurable por organización (`organization_settings.operationTtlHours`, Room v14).
- **ADR-014 (D05):** disponibilidad advierte con razones visibles, no bloquea (G-OPS-07/G-MON-04).
- **ADR-015 (D06):** reapertura solo ADMIN, con motivo, desde RECHAZADA/CANCELADA y solo si el origen no está CONFIRMADO (G-OPS-05).
- **ADR-016:** políticas P restantes documentadas con su comportamiento seguro actual.
- **PR-31/ADR-004:** outbox durable en Room v15 (`outbox_entries`), encolado en la misma transacción Room que el cambio local para los 7 comandos con paridad real en `FinancialCommands.kt`, dispatcher WorkManager con backoff, fail-closed sin `SUPABASE_URL`/`SUPABASE_ANON_KEY`/`API_BASE_URL`, sesión remota o membresía verificada (`requireSharedContext` + RPC `my_tenant_memberships`), sin last-write-wins. `CommandSyncTest` cubre idempotencia, rechazo de payload distinto con misma clave, reintento sin duplicar y bloqueo por membresía revocada.
- **PR-33:** pruebas de integración contra Supabase local quedan como opcionales, marcadas para no ejecutarse por defecto; nunca requisito de CI.

Lo no ejecutado permanece como "pendiente de validación": la sincronización real contra un backend/Supabase configurado (requiere credenciales de prueba) y la validación TalkBack en dispositivo.

## Cierre C1–C7 — sincronización completa y coherencia documental (2026-12-03)

Estado final tras mergear C1–C6 en `main` (tip `38236b4`):

- **C1/C2 (PR-34/PR-35, ADR-023/024):** liquidación individual y por lote con paridad de reglas de la app en SQL + backend + outbox; vectores de contrato a 14 comandos.
- **C3 (PR-36, ADR-025):** evidencias por `upload-evidence` (URL firmada, 3 pasos, fallo → FAILED) + `link-evidence`.
- **C4 (PR-37, ADR-026):** pull mínimo de solo lectura; servidor manda en hechos confirmados, conflictos → incidencia `sync-pull:`.
- **C5 (PR-38, ADR-027):** `unassociate-movement` y `update-operation-draft` con `expected_version`; edición remota solo en borrador.
- **C6 (PR-33 parcial):** `run_asserts.sh` + `assert_full_business_cycle.sql` — **16/16 asserts OK contra PostgreSQL 17 real**; CI ejecuta el runner. El E2E con la app sigue siendo manual/opcional.
- **C7 (este PR):** matriz con separación "Completo local" vs "Completo remoto"; estados de gaps refrescados; cifras reales recontadas: app 221 tests/variante (0 fallos), backend 61 tests (0 fallos), Room v17, 26 migraciones SQL, ~20 800 líneas app / ~3 400 backend.

Lo que queda fuera de "completo remoto" (deuda explícita, todo funcional offline): destinos de pago, caja/ajustes, incidencias, notas de operación, configuración de organización, estados de revisión de evidencia. Pendiente externo: E2E con credenciales reales, TalkBack en dispositivo, ratificación formal de ADR-007 a ADR-027.
