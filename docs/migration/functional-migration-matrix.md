# Matriz de migración funcional — Tu-Pago-App → TuCambio

Estado tras la ejecución del plan de migración en la rama `feat/sync-contract-ids` (PR-00 a PR-33; flujo 1 corregido: PIN local + AuthPort dual; D11 resuelta por ADR-004; decisiones D02–D12 resueltas por ADR-006 a ADR-016 y sincronización afinada por ADR-017/ADR-018, todas pendientes solo de ratificación formal).

La app Android nueva vive en `app/` (proyecto Gradle independiente,
paquete `com.tucambio.app`, offline-first con Room). El backend Ktor
existente en `backend/` no fue modificado.

## Leyenda

- **Completo**: flujo migrado, persistido en Room y cubierto por tests.
- **Parcial**: implementado con degradación documentada.
- **N/A**: no aplica al modo local/offline (dependía de servicio remoto).
- **Diferencia**: divergencia deliberada respecto al origen, justificada
  por la especificación TuCambio (`especificacion/`).

## Inventario y estado

| # | Flujo origen (Tu-Pago-App) | Destino TuCambio | Estado | Notas |
|---|---------------------------|------------------|--------|-------|
| 1 | Autenticación Firebase | PIN local por perfil (AuthPort dual: PIN offline + Supabase Auth remoto con vínculo explícito) | Diferencia | PIN local para operar offline (ADR-005); la sesión Supabase remota es opcional, cifrada con Keystore y nunca concede membresía por sí sola. Permisos por rol en casos de uso. |
| 2 | Catálogo de monedas | `Currency`, `CurrencyPair`, catálogo en Room | Completo | Multi-moneda, genérico (sin ARS/BOB hardcodeados). |
| 3 | Tasas compra/venta | `ExchangeRate`, vigencia `[válidaDesde, válidaHasta)`, histórico | Completo | Resolución por instante efectivo del movimiento origen (regla M13 adaptada). INV12: no se inventan tasas. |
| 4 | Cotización previa | Cálculo en `ExchangeCalculator` + pantalla de operación | Completo | BigDecimal, escala por moneda, RoundingMode explícito (HALF_EVEN). |
| 5 | Operaciones compra/venta | `Operation` con FSM §29–32 del spec | Diferencia | El spec TuCambio §40 retira la FSM de 14 estados del origen. Transiciones explícitas en `OperationStatus.allowedTransitions()`. |
| 6 | Depósitos y comprobantes | `Movement` (INGRESO/EGRESO) + `Evidence` + `EvidenceFileStore` local | Completo | Archivos locales con vista previa; OCR on-device produce texto editable como sugerencia. Adjuntar por selector, cámara (`TakePicture`+FileProvider) o imagen compartida (`ACTION_SEND image/*`) con recorte 1:1; retención: limpieza diaria de huérfanos >24 h. Monto/fecha corregibles en DECLARADO; al verificar inmutable. |
| 7 | Movimientos y conciliación | Registro, asociación/desasociación con operación, verificación | Completo | Un movimiento no puede asociarse a dos operaciones (restricción + validación). |
| 8 | Revisión/aprobación | `setVerification`, `approveForLiquidation`, rechazo con motivo, incidencias | Completo | Roles verificados en casos de uso; historial en `AuditEvent`. |
| 9 | Liquidación individual | `Settlement` (solicitud → pago → comprobante → confirmación recepción) | Completo | Destino de pago validado; pago usa moneda de recepción de la operación. |
| 10 | Liquidación por lote | `SettlementBatch` con procesamiento por operación | Completo | Error parcial no pierde operaciones; reintento idempotente. |
| 11 | Cuentas / destinos de pago / QR | `Destination` por canal comercial (dirección INGRESO/EGRESO) + `thirdParty` | Completo | CRUD, predeterminado por usuario, snapshot en operación, tarjeta compartible con tasa vigente y cuentas de terceros con autorización por operación (PR-13/14/15/16, ADR-009). |
| 12 | Administración de usuarios/perfiles | `user_profiles` persistida + PIN local + vínculo remoto | Completo | CRUD, activar/desactivar, cambio de PIN, borrado bloqueado con historial (PR-21); PIN offline + Supabase Auth remoto mediante AuthPort (PR-32, ADR-005). |
| 13 | Caja, cuentas corrientes y ajustes | `CajaUseCases` + saldos por contraparte | Completo | Cierre idempotente por día en zona configurada, ajustes con contrapartida, reversión idempotente y saldos informativos por contraparte/moneda derivados de movimientos (PR-17/18/19/20, ADR-007/011). |
| 14 | Reportes e historial | `ReportExport` CSV con totales + `ReportsScreen` | Completo | 6 pestañas (operaciones, movimientos, pagos, incidencias, cierres, arqueo), búsqueda, filtros moneda/rango, totales por entidad, panel por rol en Home (PR-24). PDF no incluido. |
| 15 | Notificaciones | Bandeja Room + notificaciones del sistema | Completo | Canal `tucambio-operaciones`, permiso runtime, `PendingIntent` al deep link de la operación; recordatorio WorkManager ≥24 h (PR-25). Push/FCM fuera del alcance offline. |
| 16 | Widgets | `QuoteWidgetProvider` + `QuoteWidgetWorker` | Completo | Widget de cotización (RemoteViews) actualizado cada 30 min y al instalarse, leyendo tasas vigentes desde Room (PR-27). |
| 17 | Sincronización Firebase/Supabase | Outbox de comandos + dispatcher fail-closed + pantalla de estado | Parcial | Outbox durable Room v17 con los 14 comandos de paridad backend, contrato fijado por vectores (`sync-contract.json`, enums explícitos), `remote_id_map` local→remoto, dependencias padre→hijo con estados BLOCKED/DISCARDED y despacho multi-pase (ADR-017); backfill idempotente de datos preexistentes sin seed (ADR-019); adopción de entradas sin organización por perfil (ADR-020); descarte en cascada con restauración (ADR-021); payload congelado tras el primer envío (ADR-022); `CommandSyncWorker` envía solo con configuración, sesión remota y membresía verificada (`requireSharedContext` + RPC `my_tenant_memberships`); pantalla "Sincronización" con reintento/descarte/restaurar/re-escanear auditado y "Sincronizar ahora" (ADR-018); servidor autoritativo, sin last-write-wins (PR-31, ADR-004). Liquidación individual y por lote remotas con paridad de reglas de la app: `pay-settlement`/`finalize-settlement` y `pay-settlement-batch` (un pago externo = Σ ítems, destino CONFIRMED exigido al finalizar, sin pagos sintéticos, errores parciales por ítem — ADR-023/ADR-024, PR-34/PR-35). Sincronización de evidencias: `upload-evidence` (flujo de 3 pasos con URL firmada, fallo → FAILED nunca SENT) y `link-evidence` append-only evidencia→operación/movimiento con dependencias y `remote_id_map` (ADR-025). Pull mínimo de solo lectura tras cada `commandSync` (ADR-026): `GET /catalog` (`query_tenant_catalog`, migración `20261201000100`), tasas e historial, movimientos CONFIRMED y operaciones FINALIZED; catálogo/tasas insert-only con dedupe, pares existentes mapeados en `remote_id_map`, reconciliación solo de entidades mapeadas (hecho confirmado nuevo se aplica, contradicción → incidencia `sync-pull:` sin overwrite), entidades remotas sin contraparte local contadas como `remoteOnly`. Desasociación remota y edición de borrador con `expected_version` (`unassociate-movement`/`update-operation-draft`, `financial_operations.version`, ADR-027): la edición remota solo aplica mientras la operación siga PENDING sin movimientos ni tasa; si el servidor ya la hizo avanzar el comando es rechazado y queda FAILED visible. Limitaciones H5 explícitas: pull acotado (sin reads de operaciones no finalizadas ni inserción de entidades remotas nuevas), estados de revisión de evidencia sin comando remoto. Validación contra backend/Supabase reales pendiente de credenciales de prueba. |
| 18 | Deep link a operación | `tucambio://operation/{id}` | Completo | Ruta Navigation Compose, `singleTask`/`onNewIntent`, `DeepLinks.operationId` cubierto por `DeepLinkTest` (PR-25). |

## Reglas de negocio preservadas

- Montos con `BigDecimal`, escala y redondeo explícitos (`Money`, `ExchangeCalculator`).
- Tasas nunca inventadas: sin tasa aplicable → `IncidenceType.SIN_TASA_APLICABLE` y la operación no avanza.
- Diferencias de monto → `IncidenceType.DIFERENCIA_MONTO_MENOR/MAYOR`, sin ajuste silencioso (§23); se preservan monto solicitado y movimiento declarado.
- Ventana horaria opcional por par/zona IANA: depósito fuera de ventana crea incidencia y no aplica tasa.
- Tasa aplicada resuelta por el instante efectivo del movimiento origen.
- Idempotencia de movimientos y payouts: reintentos con payload idéntico retornan el registro; clave reutilizada con payload distinto se rechaza.
- Auditoría de eventos (`AuditEvent`) en transiciones relevantes.

## Pendientes / decisiones de negocio

- Autenticación real y sincronización remota: fuera del alcance offline-first;
  los perfiles locales son herramienta de desarrollo/pruebas.
- WhatsApp se invoca por Android Sharesheet; no hay integración API dedicada.
- Políticas P01–P22 del spec que seguían pendientes en TuCambio no fueron
  inventadas; los flujos que dependían de ellas usan el comportamiento seguro
  documentado en `especificacion/`.

---

## Addendum de estado de implementación — 2026-11-29

La tabla de inventario anterior conserva la clasificación funcional del análisis de origen. Para el estado actual del código en `main`, aplicar estas precisiones:

- **Liquidación por lote (flujo 10 / PR-08):** el lote registra un único `BatchPayment` externo, exige total igual a la suma de ítems y distribuye el pago por operación con claves idempotentes derivadas. Los reintentos son idempotentes y se manejan errores parciales. No se crean pagos sintéticos.
- **Liquidación individual (flujo 9 / PR-07):** la confirmación exige movimiento de destino confirmado y asociado a la operación, con importe y moneda coincidentes; el registro del pago exige institución y referencia. La política de evidencia mínima y diferencias permanece pendiente de D07.
- **Paridad de cálculo (PR-03):** existen 31 vectores JSON compartidos entre app y backend. No confundir existencia de vectores con validación del último commit.
- **Room (PR-01):** esquemas v1–v16 versionados; `RoomSchemaMigrationTest` valida la cadena de migraciones hasta v16 con `MigrationTestHelper`; el worker reutiliza la instancia de base del contenedor.
- **Seed release (PR-02):** `AppContainer.seed()` solo carga datos demo cuando `BuildConfig.DEBUG` es true. `ReleaseSeedTest` debe ejecutarse únicamente en la variante release; el run 74 reveló que el test también se ejecutaba en debug. Se añadió una assumption para limitar esa comprobación a release.
- **PaymentVerifier (PR-30):** puerto, `ManualVerifier` y `PaymentVerifierFactory` con fallback manual seguro; validado por CI (run 75) y `PaymentVerifierTest`.
- **CI:** el workflow `android-app-ci` ejecuta tests debug/release, lintDebug y assembleDebug; el run 75 sobre `dcf5d911684aedd8575f1fb5dd9c482e06328fe8` terminó en success. La ejecución local más reciente del gate completo (2026-11-30): 179 tests en `testDebugUnitTest` y `testReleaseUnitTest`, `lintDebug` y `assembleDebug` en verde; 53 tests backend en verde.
- **Decisiones:** D11 resuelta por ADR-004 (outbox + comandos). D02–D12 resueltas provisionalmente por ADR-006 a ADR-016 con implementación y tests; PR-16 (terceros), PR-19/20 (saldos y conciliación por contraparte), PR-29 (OCR estructurado) y PR-31 (outbox + dispatcher fail-closed) implementados. PR-32 (Auth) implementado; PR-33 queda como verificación opcional no automática. ADR-017 (mapeo de ids y dependencias del outbox) y ADR-018 (pantalla de sincronización) registran la implementación de PR-31 v2.

Esta nota actualiza la fotografía de implementación; no modifica reglas de negocio ni convierte decisiones pendientes en decisiones adoptadas.


## Decisión D11 — sincronización por comandos (2026-11-29)

D11 deja de estar pendiente: se adopta la opción B mediante [ADR-004](./ADR-004-sync-por-comandos.md). La app conserva Room y su operación offline; la sincronización futura será por comandos idempotentes, con el servidor como autoridad sobre hechos compartidos confirmados. No se adopta réplica completa ni last-write-wins. El dispatcher no se activa hasta resolver D01 (identidad Supabase↔perfil local) y D02 (tenant/organización). Solo se sincronizarán comandos con paridad de backend; el resto seguirá local.

## Actualización 2026-11-30 — decisiones D02–D12 y sincronización

- Room v16 añade `counterparties`, `organization_settings`, `outbox_entries` (con `dependsOnKeys`, `resourceEntityType`/`resourceLocalId`) y `remote_id_map` (migraciones 13→14, 14→15 y 15→16); Room v17 añade `outbox_entries.actorProfileId` y `discardedByCascadeOf` (migración 16→17). Todas registradas y cubiertas por `RoomSchemaMigrationTest` (cadena completa v1→v17 y caso puntual v15→v16/v16→v17).
- PR-16: cuentas de terceros con autorización por operación (ADR-009). PR-19/20: catálogo de contrapartes y saldos informativos derivados (ADR-007). PR-29: OCR estructurado como sugerencias editables (ADR-012). PR-31: outbox + dispatcher fail-closed (ADR-004) con contrato de payloads verificado por vectores compartidos `docs/migration/vectors/sync-contract.json` en app (`SyncContractTest`) y backend (`SyncContractTest`), mapeo local→remoto y dependencias (ADR-017), pantalla "Sincronización" con acciones auditadas (ADR-018), backfill de datos preexistentes (ADR-019), adopción de entradas sin organización (ADR-020), descarte en cascada con restauración (ADR-021) y congelado de payload tras el envío (ADR-022).
- Los estados "Completo" se refieren a la existencia y cobertura de tests del flujo en el gate local; la sincronización remota real sigue pendiente de validación con credenciales de prueba (PR-31/PR-33).
