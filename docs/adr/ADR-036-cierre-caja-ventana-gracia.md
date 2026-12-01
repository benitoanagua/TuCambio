# ADR-036 — Cierre de caja preliminar con ventana de gracia reabrible

## Contexto

ADR-011 ratificó el cierre de caja con reapertura trazada que exigía
motivo y no tenía límite temporal. El rescate de Tu-Pago-App aporta un
modelo validado: cierre **preliminar** reabrible dentro de una ventana
corta configurable (defecto 30 minutos), reapertura sin motivo
obligatorio, y siguiente cierre que recalcula y sustituye al anterior.
La especificación (sección 39 de configuración y 36 de auditoría) es
silenciosa sobre la ventana; se adopta la resolución genérica del origen.

## Decisión

1. `AppSettings.cajaReopenWindowMinutes` (defecto 30, editable solo por
   ADMIN vía `updateSettings`; 0 deshabilita la reapertura; null en filas
   antiguas se resuelve a 30).
2. `CajaClosing.reopenWindowEndsAt` se congela al cerrar
   (`closedAt + ventana`); la configuración posterior no altera cierres
   emitidos.
3. `reopenCaja` exige `ADMINISTRAR`, permite motivo opcional
   (`reopenReason` nullable) y solo procede mientras
   `canReopenAt(now)` sea cierto; el registro reabierto queda como
   historial append-only.
4. El siguiente `closeCaja` del mismo día ya no está bloqueado por el
   cierre reabierto: recalcula saldos/totales y crea el cierre vigente
   nuevo (el reabierto permanece consultable).
5. Migración Room 17→18 añade ambas columnas; los cierres anteriores a la
   migración quedan con `reopenWindowEndsAt = null` → ventana expirada
   (comportamiento seguro: no se reabren cierres históricos).

## Alternativas descartadas

- **Reapertura ilimitada en el tiempo** (ADR-011): deja la "foto" del día
  modificable indefinidamente; la ventana acota el riesgo operativo.
- **Motivo obligatorio**: el origen demostró que frena correcciones
  triviales sin aportar control real (la auditoría ya registra actor y
  timestamp).
- **Sobrescritura física del cierre**: viola la inmutabilidad del
  historial (spec 35/36); se prefiere cierre nuevo + registro reabierto.

## Consecuencias

- `reopenCaja(actor, closingId, reason: String?)` cambia de firma; la UI
  deja de exigir motivo.
- `RoomSchemaMigrationTest` migra ahora hasta v18.
- ADR-011 queda enmendado por este ADR en los puntos 4 (motivo) y la
  ausencia de ventana; el resto de su decisión sigue vigente.
