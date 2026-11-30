# ADR-011 — Cierre de caja (D10)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

G-CAJ-02: el origen tenía cierre diario idempotente por día con comparación y
reapertura. El destino ya implementó (PR-17) cierre con snapshot de saldos,
totales del período, bloqueo por pendientes salvo motivo y reapertura trazada.
D10 pide ratificar ese comportamiento.

## Decisión (ratificación del comportamiento implementado)

1. **Idempotente por día** en la zona horaria configurada
   (`app_settings.cajaClosingTimeMinutes`): un cierre por día civil; el
   segundo cierre del mismo día requiere reapertura previa.
2. **Bloqueo por pendientes:** operaciones/movimientos sin resolver impiden
   el cierre salvo `forceReason` obligatorio, que queda registrado.
3. **Cierre forzado con motivo** permitido pero auditado y visible.
4. **Reapertura trazada:** `reopenCaja` exige motivo, marca
   `reopenedAt/By/Reason` y conserva el snapshot original (historial
   append-only, nunca se borra el cierre).
5. **Snapshot informativo:** el cierre guarda saldos por moneda y totales del
   período (INGRESO/EGRESO confirmados + pendientes); no mueve dinero ni
   altera movimientos.

## Alternativas descartadas

- Cierre automático por WorkManager sin actor: la reapertura y el forzado
  requieren trazabilidad humana; se mantiene manual.
- Permitir múltiples cierres por día: rompe la idempotencia y la comparación
  con el cierre anterior.

## Consecuencias

- Sin cambios de código: se ratifica lo implementado en PR-17
  (`CajaUseCases.closeCaja/reopenCaja`). Tests existentes lo cubren.
