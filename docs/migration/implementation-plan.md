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

## Fases y entregables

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

## Estado de integración (2026-11-28)\n\nLos cambios anteriores se están integrando directamente en `main`. El workflow `android-app-ci` se añadió para ejecutar `:app:testDebugUnitTest` y `:app:assembleDebug`; considerar los cambios validados solo cuando el run más reciente termine en success.\n\n## Orden recomendado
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
| PR-07 — Liquidación individual | Implementado, pendiente de validación | Exige destino CONFIRMADO con importe/moneda coherentes, captura `destinationConfirmedAt/Amount` (migración 6→7). Evidencia mínima pendiente de D07. |
| PR-08 — Liquidación por lote | Resuelto y validado | `processBatch` con `BatchPayment` único: total exacto, reparto por ítem con claves derivadas, errores parciales, reintento idempotente; formulario en UI. |
| PR-09 — Expiración de operaciones | Resuelto y validado | `expireStale` idempotente + `OperationExpirationWorker` (1 h) y ejecución al abrir; `operationExpirationHours` nullable sin valor por defecto (migración 5→6, pendiente D04). |
| PR-10 — Disponibilidad por dimensiones | Implementado, pendiente de validación | `AvailabilityEvaluator` por dimensión con razones visibles en creación; no bloquea (D05/P19/P20 pendientes). |
| PR-11 — Notas y ordenante | Implementado, pendiente de validación | `OperationNote` append-only con triggers SQLite, solicitud de información con turno, notas de sistema; `Movement.counterpartyName` (migración 7→8). |
| PR-12 — Edición de borrador y reapertura | Implementado, pendiente de validación | `updateDraft` solo en BORRADOR con `expected_version` y auditoría (G-OPS-04). Reapertura (G-OPS-05) bloqueada por D06. |
| PR-13 — Canales comerciales | Implementado, pendiente de validación | `Destination.direction` (DEPOSITO/PAGO), `replaceWith` con cierre de vigencia e historial, `isDefault` (migración 8→9). |
| PR-14 — Destinos del cliente | Implementado, pendiente de validación | `Destination.ownerId`/`isDefault`, gestión propia del SOCIO (`MyDestinationsScreen`), `confirmPayoutDestination` con auditoría; preferencia depósito/diaria pendiente de D09. |
| PR-15 — Tarjeta compartible | Implementado, pendiente de validación | La card incluye vigencia del canal y tasa vigente. |
| PR-16 — Cuentas de terceros | Bloqueado por decisión de negocio | D08 pendiente (fuera de alcance / verificación documental / autorización por operación). |
| PR-17 — Cierre de caja | Implementado, pendiente de validación | `closeCaja` idempotente por día UTC, `totalsSnapshot`/`periodStart` por moneda desde el último cierre vigente, bloqueo por pendientes con `forceReason`, reapertura trazada (`reopenCaja`, migración 9→10, D10 ratificación pendiente). UI con diálogo de cierre forzado y reapertura. |
| PR-18 — Reversión y auditoría uniforme | Implementado, pendiente de validación | `reverseAdjustment` crea contra-ajuste AJUSTE enlazado e idempotente; auditoría+notificación uniforme en incidencias de sistema (COMPROBANTE_DUPLICADO, DIFERENCIA_MONTO_*, SIN_TASA_APLICABLE, FUERA_VENTANA_DEPOSITO); consulta de movimientos sin operación (`observeUnassociatedMovements`) visible en Caja. |
| PR-19 — Saldos por contraparte | Bloqueado por decisión de negocio | D02/D03 pendientes (modelo de organización y custodia). |
| PR-20 — Conciliación por contraparte | Bloqueado por decisión de negocio | G-CAJ-04 depende de D02; G-MOV-01 quedó resuelto en PR-18. |
| PR-21 — Identidad local | Implementado; AuthPort dual agregado | `user_profiles` persistida (migración 10→11), PIN local con hash salted, `authenticate` con perfil activo, selección libre solo en debug, `UserUseCases` y vínculo local→Supabase Auth separado. D01 aceptada mediante ADR-005; el PIN conserva el acceso offline. |
| PR-22 — Organización y aislamiento | Implementado (contexto tenant), pendiente de validación; contraparte pendiente de D02 | Contexto de organización D02 implementado (ver ADR-006): identidad remota vinculada al perfil vía AuthPort/`ProfileRepository`, caché de tenants/membresías (Room v13), selección validada fail-closed y `requireSharedContext` con verificador remoto deny-all; RLS servidor ya existente + `my_tenant_memberships()`. El modelo de contraparte (casa/sucursal/socio) para PR-19/PR-20 sigue siendo decisión de negocio. |
| PR-23 — Tasas, ventanas y permisos | Implementado, pendiente de validación | Ventanas de tasa semiabiertas `[from, until)` con solape prohibido y huecos válidos (paridad SQL servidor), `validUntil` opcional, tasa vigente aplicada a operaciones inmutable; hora de cierre de caja configurable (migración 11→12) y habilitación de par condicionada a canal de depósito compatible; test exhaustivo de la matriz de capacidades. G-OPS-07 sigue DECISIÓN (D05) y roles configurables persisten como pendiente en G-IDP-03. |
| PR-24 — Informes | Implementado, pendiente de validación | `ReportExport.kt` con CSV por entidad (operaciones, movimientos, pagos, incidencias, cierres, arqueo) con filas de totales derivadas del dominio; `ReportsScreen` con búsqueda, filtros y 6 pestañas; panel por rol en `HomeScreen`; `ReportExportTest` cubre totales, escape y cobertura. |
| PR-25 — Notificaciones y enlace | Implementado, pendiente de validación | Canal del sistema + permiso `POST_NOTIFICATIONS`, `SystemNotifier` con `PendingIntent` al deep link `tucambio://operation/{id}`, worker de recordatorios vía repositorio; `DeepLinks` + `DeepLinkTest` (G-AUX-01/05). |
| PR-26 — Evidencias | Implementado, pendiente de validación | `SEND image/*` → `EvidencesScreen` (registrar, recorte 1:1, captura con cámara, selector); retención: `orphanedFiles` + `cleanupOrphanedFiles` + `EvidenceCleanupWorker` diario (G-EVI-02/03). |
| PR-27 — Widget | Implementado, pendiente de validación | `QuoteWidgetProvider` + `QuoteWidgetWorker` periódico 30 min con tasas vigentes desde Room (G-AUX-02). |
| PR-28 — Accesibilidad y log | Implementado, pendiente de validación | `StatusChip` sin acción falsa, headings semánticos, `LocalErrorLog` rotativo enganchado a errores de UI (G-AUX-03/04). |
| PR-29 — OCR estructurado | Bloqueado por decisión de negocio | G-AUX-06: D12 provisional fija "OCR solo texto"; extracción estructurada pendiente de ratificación. |
| PR-30 — Puerto PaymentVerifier | Validado por CI | `PaymentVerifier`, `ManualVerifier` y `PaymentVerifierFactory`; fallback manual seguro, sin confirmación automática. Cinco tests. Commit `6acd140`; corrección de alcance de `ReleaseSeedTest` en `dcf5d91`; run 75 exitoso: tests debug/release, lintDebug y assembleDebug. |
| PR-31 — Outbox y autoridad de comandos | ADR-004 aceptado; implementación condicionada por D02 | D11 opción B adoptada: outbox durable y sync por comandos; servidor autoritativo sobre hechos compartidos confirmados. D01 resuelta mediante AuthPort; no activar despacho hasta definir tenant/organización (D02). |
| PR-32 — Adaptador Supabase Auth | Implementado inicialmente; pendiente de CI/configuración | `AuthPort`, proveedor Supabase Auth REST (password/refresh/logout), sesión cifrada con Android Keystore y vínculo explícito a perfil local. Requiere `SUPABASE_URL` y `SUPABASE_ANON_KEY`; D02 sigue bloqueando comandos financieros remotos. |
| PR-33 — Integración Supabase local | Opcional | Pruebas de integración opcionales para comandos; requieren fixtures de identidad/tenant (D01/D02). Nunca requisito de los flujos offline. |

### Siguiente secuencia

1. Confirmar el resultado del run 75 para `dcf5d911684aedd8575f1fb5dd9c482e06328fe8`; si falla, corregir la causa sin relajar pruebas.
2. Con CI verde, marcar PR-30 validado y actualizar su evidencia en esta tabla y en `gap-analysis.md`.
3. PR-31 puede avanzar con el contrato y el outbox; el dispatcher financiero permanece fail-closed hasta que `RemoteMembershipVerifier` tenga adaptador real y se sincronice la caché de membresías (D02/ADR-006). PR-32 ya tiene el adaptador Auth implementado y queda pendiente de CI/configuración; PR-29 sigue bloqueado por D12.
4. D02 (contexto de organización) quedó implementado de forma fail-closed (ADR-006): identidad remota vía AuthPort, caché Room v13 y `requireSharedContext` deny-all. Para habilitar el dispatcher falta el verificador remoto real, la sincronización de membresías y la decisión residual de contraparte para PR-19/PR-20.
5. No hay otro entregable de código F8 independiente de esas decisiones en el alcance actual. Mantener la app offline-first y no crear una sincronización implícita.

Las pruebas aún no ejecutadas no se describen como aprobadas. Las políticas P01–P22 no se deben inferir ni codificar sin decisión; los cambios provisionales requieren ADR y ratificación pendiente.



## Decisión D11 — 2026-11-29

El usuario adoptó la opción B y queda registrada en [ADR-004](./ADR-004-sync-por-comandos.md): outbox local durable y sincronización por comandos, con el servidor como autoridad sobre hechos compartidos confirmados. No es una réplica completa. El envío remoto permanece desactivado hasta resolver D02 (tenant/organización); D01 ya fue resuelta mediante ADR-005. La cobertura de sincronización se limita a comandos que ya tengan implementación y paridad en backend.


## Decisión D01 — 2026-11-29

D01 queda aceptada mediante [ADR-005](./ADR-005-identidad-dual.md): PIN local para acceso offline y Supabase Auth para identidad remota cuando haya conexión. AuthPort mantiene separadas ambas autenticaciones; el vínculo profileId → authUserId no concede membresía ni capacidades. D02 permanece pendiente y bloquea el despacho financiero.
