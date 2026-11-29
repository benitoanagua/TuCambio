# Matriz de migración funcional — Tu-Pago-App → TuCambio

Estado tras la ejecución del plan de migración en `main` (PR-00 a PR-29; F8 pendiente de D11).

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
| 1 | Autenticación Firebase | Selector de perfil local (ADMIN/OPERACIONES/TASAS/SOCIO) | Diferencia | Modo local de pruebas, no autenticación de producción. Permisos por rol implementados en casos de uso. |
| 2 | Catálogo de monedas | `Currency`, `CurrencyPair`, catálogo en Room | Completo | Multi-moneda, genérico (sin ARS/BOB hardcodeados). |
| 3 | Tasas compra/venta | `ExchangeRate`, vigencia `[válidaDesde, válidaHasta)`, histórico | Completo | Resolución por instante efectivo del movimiento origen (regla M13 adaptada). INV12: no se inventan tasas. |
| 4 | Cotización previa | Cálculo en `ExchangeCalculator` + pantalla de operación | Completo | BigDecimal, escala por moneda, RoundingMode explícito (HALF_EVEN). |
| 5 | Operaciones compra/venta | `Operation` con FSM §29–32 del spec | Diferencia | El spec TuCambio §40 retira la FSM de 14 estados del origen. Transiciones explícitas en `OperationStatus.allowedTransitions()`. |
| 6 | Depósitos y comprobantes | `Movement` (INGRESO/EGRESO) + `Evidence` + `EvidenceFileStore` local | Completo | Archivos locales con vista previa; OCR on-device produce texto editable como sugerencia. Adjuntar por selector, cámara (`TakePicture`+FileProvider) o imagen compartida (`ACTION_SEND image/*`) con recorte 1:1; retención: limpieza diaria de huérfanos >24 h. Monto/fecha corregibles en DECLARADO; al verificar inmutable. |
| 7 | Movimientos y conciliación | Registro, asociación/desasociación con operación, verificación | Completo | Un movimiento no puede asociarse a dos operaciones (restricción + validación). |
| 8 | Revisión/aprobación | `setVerification`, `approveForLiquidation`, rechazo con motivo, incidencias | Completo | Roles verificados en casos de uso; historial en `AuditEvent`. |
| 9 | Liquidación individual | `Settlement` (solicitud → pago → comprobante → confirmación recepción) | Completo | Destino de pago validado; pago usa moneda de recepción de la operación. |
| 10 | Liquidación por lote | `SettlementBatch` con procesamiento por operación | Completo | Error parcial no pierde operaciones; reintento idempotente. |
| 11 | Cuentas / destinos de pago / QR | `Destination` por canal comercial (dirección INGRESO/EGRESO) | Parcial | CRUD, predeterminado por usuario, snapshot en operación y tarjeta compartible con tasa vigente (PR-13/14/15). Cuentas de terceros pendientes de D08. |
| 12 | Administración de usuarios/perfiles | `user_profiles` persistida + PIN local (`PinHash`) | Parcial | CRUD, activar/desactivar, cambio de PIN, borrado bloqueado con historial (PR-21); PIN exigido en release. Identidad real/Supabase Auth pendiente (D01/D11). |
| 13 | Caja, cuentas corrientes y ajustes | `CajaUseCases` (apertura/cierre, ajustes con movimiento de contrapartida, arqueo) | Completo | Todo ajuste registra su movimiento; saldos no se modifican sin traza. |
| 14 | Reportes e historial | `ReportExport` CSV con totales + `ReportsScreen` | Completo | 6 pestañas (operaciones, movimientos, pagos, incidencias, cierres, arqueo), búsqueda, filtros moneda/rango, totales por entidad, panel por rol en Home (PR-24). PDF no incluido. |
| 15 | Notificaciones | Bandeja Room + notificaciones del sistema | Completo | Canal `tucambio-operaciones`, permiso runtime, `PendingIntent` al deep link de la operación; recordatorio WorkManager ≥24 h (PR-25). Push/FCM fuera del alcance offline. |
| 16 | Widgets | `QuoteWidgetProvider` + `QuoteWidgetWorker` | Completo | Widget de cotización (RemoteViews) actualizado cada 30 min y al instalarse, leyendo tasas vigentes desde Room (PR-27). |
| 17 | Sincronización Firebase/Supabase | — | N/A | El modo local no sincroniza; arquitectura de repositorios permite añadir sincronización futura sin tocar dominio. |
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
- **Room (PR-01):** esquemas v1–v12 versionados; `RoomSchemaMigrationTest` valida la cadena de migraciones hasta v12 con `MigrationTestHelper`; el worker reutiliza la instancia de base del contenedor.
- **Seed release (PR-02):** `AppContainer.seed()` solo carga datos demo cuando `BuildConfig.DEBUG` es true. `ReleaseSeedTest` debe ejecutarse únicamente en la variante release; el run 74 reveló que el test también se ejecutaba en debug. Se añadió una assumption para limitar esa comprobación a release.
- **PaymentVerifier (PR-30):** implementados el puerto, `ManualVerifier` y `PaymentVerifierFactory`. Los métodos sin adaptador específico vuelven a revisión manual; ningún verificador local confirma pagos. Cinco tests añadidos. Pendiente de CI.
- **CI:** el workflow ejecuta tests debug/release, lintDebug y assembleDebug. El run 74 falló por el alcance incorrecto de `ReleaseSeedTest`; el run 75, sobre el commit `dcf5d911684aedd8575f1fb5dd9c482e06328fe8`, debe confirmar la corrección antes de declarar el gate verde.
- **Decisiones:** PR-29 permanece bloqueado por D12. PR-31 a PR-33 permanecen bloqueados por D11 (y PR-32 también por D01). No implementar sincronización, outbox ni autenticación remota sin decisión expresa.

Esta nota actualiza la fotografía de implementación; no modifica reglas de negocio ni convierte decisiones pendientes en decisiones adoptadas.


## Decisión D11 — sincronización por comandos (2026-11-29)

D11 deja de estar pendiente: se adopta la opción B mediante [ADR-004](./ADR-004-sync-por-comandos.md). La app conserva Room y su operación offline; la sincronización futura será por comandos idempotentes, con el servidor como autoridad sobre hechos compartidos confirmados. No se adopta réplica completa ni last-write-wins. El dispatcher no se activa hasta resolver D01 (identidad Supabase↔perfil local) y D02 (tenant/organización). Solo se sincronizarán comandos con paridad de backend; el resto seguirá local.
