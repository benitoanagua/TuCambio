# Matriz de migración funcional — Tu-Pago-App → TuCambio

Estado al cierre de la rama `migration/full-local-offline-flows`.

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
| 6 | Depósitos y comprobantes | `Movement` (INGRESO/EGRESO) + `Evidence` + `EvidenceFileStore` local | Completo | Archivos locales con vista previa; OCR on-device produce texto editable como sugerencia. Monto/fecha del movimiento se pueden corregir mientras está DECLARADO; al verificar queda inmutable. |
| 7 | Movimientos y conciliación | Registro, asociación/desasociación con operación, verificación | Completo | Un movimiento no puede asociarse a dos operaciones (restricción + validación). |
| 8 | Revisión/aprobación | `setVerification`, `approveForLiquidation`, rechazo con motivo, incidencias | Completo | Roles verificados en casos de uso; historial en `AuditEvent`. |
| 9 | Liquidación individual | `Settlement` (solicitud → pago → comprobante → confirmación recepción) | Completo | Destino de pago validado; pago usa moneda de recepción de la operación. |
| 10 | Liquidación por lote | `SettlementBatch` con procesamiento por operación | Completo | Error parcial no pierde operaciones; reintento idempotente. |
| 11 | Cuentas / destinos de pago / QR | `Destination` (banco/billetera/datos libres) | Parcial | CRUD y moneda de liquidación validados; selector de destino; QR textual convertido a bitmap con ZXing. Image cards/compartir aún opcional. |
| 12 | Administración de usuarios/perfiles | Perfiles locales con matriz de permisos | Parcial | Cuatro roles offline (ADMIN/OPERACIONES/TASAS/SOCIO) y tests negativos; no hay CRUD de usuarios, invitaciones ni auth real. |
| 13 | Caja, cuentas corrientes y ajustes | `CajaUseCases` (apertura/cierre, ajustes con movimiento de contrapartida, arqueo) | Completo | Todo ajuste registra su movimiento; saldos no se modifican sin traza. |
| 14 | Reportes e historial | Listas filtradas de operaciones, movimientos, liquidaciones, incidencias, auditoría | Completo | Filtros locales por moneda/rango temporal y exportación CSV offline para operaciones, movimientos, pagos e incidencias. PDF no incluido. |
| 15 | Notificaciones | Registro local de notificaciones en Room | Parcial | Feed local y WorkManager periódico: crea un recordatorio único por operación que lleva ≥24 h en liquidación. Sin push/FCM ni notificación del sistema. |
| 16 | Widgets | — | N/A | Widgets de Android no migrados; la app funciona sin ellos. |
| 17 | Sincronización Firebase/Supabase | — | N/A | El modo local no sincroniza; arquitectura de repositorios permite añadir sincronización futura sin tocar dominio. |
| 18 | Deep link a operación | `tucambio://operation/{id}` | Completo | Ruta Navigation Compose y filtro de intent; se conserva el destino tras seleccionar perfil local. |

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

