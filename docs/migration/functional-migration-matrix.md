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

La matriz anterior conserva la evidencia funcional del análisis de origen. Para evitar confundir esa fotografía con el estado del código actual, aplicar estas precisiones al leer sus estados:

- **Liquidación por lote (flujo 10):** no está completa en `main`. La creación del lote valida que no haya operaciones duplicadas, que todas estén en `EN_LIQUIDACION`, que compartan moneda y destino, y que tengan importe final compatible. El procesamiento está deshabilitado deliberadamente hasta implementar un único pago externo real para el lote. No se generan payouts sintéticos.
- **Liquidación individual (flujo 9):** la confirmación exige movimiento de destino confirmado y asociado a la operación, con importe y moneda coincidentes; el pago exige institución y referencia. El snapshot de destino y la política de evidencia configurable todavía están pendientes.
- **Paridad de cálculo:** se añadieron 31 vectores JSON compartidos entre app y backend; todavía no se consideran validados hasta ejecutar ambas suites.
- **Esquema Room:** exportación y ubicación KSP configuradas, y el worker reutiliza la base del contenedor. Aún faltan snapshots versionados y validación con `MigrationTestHelper` desde v1 hasta v3.
- **Seed release:** se añadió una prueba específica, pendiente de ejecución.
- **CI:** el workflow incluye lint, tests y ensamblado; los runs consultados no expusieron jobs/logs verificables. No declarar CI verde sin un run completo en success.

Los demás gaps permanecen abiertos según `gap-analysis.md` y el plan F0–F8. Esta nota no modifica reglas de negocio ni convierte trabajo pendiente en una diferencia aceptada.

