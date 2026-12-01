# Hallazgos sobre Tu-Pago-App (solo lectura)

**Repo analizado:** `/home/mamaya/Code/Tu-Pago-App` — **no se modificó**
nada en él. Fecha del análisis: 2026-12-01.

> Transitorio (política ADR-032): retirar tras revisión.

## 1. Capacidades: ¿resuelto en TuCambio?

| Capacidad / gap de Tu-Pago-App | ¿TuCambio lo resuelve? | Evidencia |
|---|---|---|
| **Reversión de depósito en carril equivocado** | **No** | TuCambio no tiene reversión de depósitos: solo `reverseAdjustment` para movimientos `AJUSTE` (idempotente, auditado, con test). La cancelación de operación no revierte el movimiento de origen confirmado y `reopen` lo prohíbe (ADR-015). Requiere decisión de producto → `gaps-pendientes.md` G-01. |
| **Regla de signo única en saldos** | **Sí** | Los saldos por contraparte (Organización→Sucursal→CASA/SOCIO) usan un solo signo con etiqueta "a favor"/"en contra" e importe absoluto; el copy del saldo negativo fue revisado (A.11). `counterpartySummary` es la fuente única. |
| **Reportes de deuda por carril/casa** | **Parcial** | Hay deuda/pendiente y `LIMITE_CREDITO_EXCEDIDO` por contraparte, pero NO segmentada por canal de depósito ni cuenta de cobro. Decisión pendiente → G-02. |
| **Adjuntos en notas** | **No (por diseño)** | `OperationNote` es solo texto, append-only, decisión D12. Las evidencias sí se vinculan a operación/movimiento. → G-03. |
| **Confirmación proactiva de comprobante** | **Sí** | ADR-037 implementado: notificación local al registrar evidencia + traducción de `EVIDENCE_LINKED_TO_*` del pull en `SyncPull`. |
| **`CANAL_NO_DISPONIBLE`** | **Sí** | `IncidenceType.CANAL_NO_DISPONIBLE` existe (`Incidence.kt`), se emite en `OperationUseCases.kt:575` cuando el canal está suspendido y hay E2E dedicado (`EscenariosOperacionE2ETest` + flujo `canal-inhabilitado`). |
| **Nombre de remitente faltante** | **Sí** | `OcrSuggestions.senderName` extrae el nombre declarado del comprobante; si el OCR no lo detecta se muestra aviso condicional "el comprobante no declara remitente" y campo editable (`SettlementCajaScreens`). En Tu-Pago-App era un gap explícito (FEATURES.md fila 12). |

## 2. Hallazgos técnicos del repo (inventario, sin tocar)

| # | Hallazgo | Detalle | Recomendación |
|---|---|---|---|
| T-01 | **Archivos gigantes** | `backend/.../routes/SolicitudOperacionRoutes.kt` = **1477 líneas**; `core/.../SolicitudOperacionReducer.kt` = **1039 líneas** (con 927 de test). El reducer concentra toda la FSM de solicitudes. | Dividir rutas por recurso (pagos, liquidación, evidencias) y el reducer por submáquinas de estado, manteniendo los tests de contrato como red. |
| T-02 | **CI incompleta** | `cloudbuild.yaml` solo corre `:backend:test` y `:shared:test`. No hay gate de `:app:testDebugUnitTest`, lint, build de APK ni E2E instrumentado antes de desplegar backend+Firebase. | Añadir los tests JVM de `app`/`core` al gate y un job separado para instrumentados contra emulador. |
| T-03 | **`@Suppress("DEPRECATION")`** | Solo 2 ocurrencias: `core/.../usuarios/EditarUsuarioDialog.kt` y `app/.../utils/FileHelper.kt`. Acotado, no sistémico. | Revisar cada una al tocar esos archivos; no urgente. |
| T-04 | **Comandos destructivos en `deployer/`** | `ResetProduccionCommand.kt` borra TODOS los datos de Firestore/Auth/Storage de producción (`reset-produccion`). Mitigado con `--confirmar-produccion` + tipeo del project ID, pero sigue siendo un comando de un solo flag en el mismo CLI de release. `LimpiarEmuladorE2ECommand` y `SeedEmulatorCommand` también existen. | Considerar mover los comandos destructivos a un módulo/CLI separado o exigir doble confirmación + variable de entorno; documentar en runbook. |
| T-05 | **Docs que contradicen al código (dinero)** | `FEATURES.md`/docs describen conceptos de dinero en términos genéricos, pero el código usa **`Long`/`getLong`** para montos en DTOs (`Dtos.kt`: `montoEntrega: Long`, `monto: Long`) y `FirestoreMoneyConverter` con `BigDecimal`. Hay `Double` solo en `confidenceScore` (OCR). La doc habla de `Double` vs `Money`/`BigDecimal` de forma ambigua. | Unificar la terminología documental: montos = enteros (`Long`, unidad menor) en Firestore; `BigDecimal` solo en conversión de moneda. Corregir FEATURES.md donde diga otra cosa. |
| T-06 | **Datos de clientes citados en `FEATURES.md`** | La fila 12 cita conversaciones reales de WhatsApp con fechas y frases de operadores ("Esta se nos fue el nombre…"). | Sustituir citas por descripción anonimizada del patrón de uso; los datos de negocio ya están en el patrón, no hace falta el transcript. |
| T-07 | **Notas sin adjuntos (ya cubierto en TuCambio)** | `Nota.kt` confirma "Sin campo de imagen ni adjunto". | Coherente con D12 de TuCambio; solo registrar como decisión ya tomada. |

## 3. Resumen

- **Cubiertos por TuCambio:** 4 de 7 capacidades (signo único,
  confirmación proactiva, CANAL_NO_DISPONIBLE, nombre de remitente).
- **Parcial:** deuda por carril (existe por contraparte, no por canal).
- **No cubiertos, requieren decisión de producto:** reversión de
  depósito, adjuntos en notas → `gaps-pendientes.md` G-01/G-03.
- **Deuda técnica de Tu-Pago-App relevante para una futura migración:**
  T-01 (monolitos) y T-02 (CI) son los de mayor impacto; T-04 es un riesgo
  operativo si se usa el deployer contra producción.
