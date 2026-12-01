# ADR-035 — Políticas de paridad adoptadas de Tu-Pago-App

## Contexto

La especificación deja abiertas las políticas P01–P22
(`especificacion/17-politicas-pendientes/`). ADR-016 fijó un comportamiento
seguro provisional: igualdad estricta de importes con incidencia ante
diferencias, sin avanzar la operación de forma automática. El análisis de
Tu-Pago-App (rescate de funcionalidades) muestra resoluciones genéricas ya
validadas en producción para varios de estos casos silenciosos. La
especificación manda sobre las reglas de dominio; donde es silenciosa se
adopta la resolución genérica del sistema de origen y se documenta aquí.

## Decisión

Se cierran las siguientes políticas con las resoluciones indicadas:

- **P01/P02 — Diferencia por depósito inferior/superior.** El depósito
  confirmado debe coincidir **exactamente en monto y moneda** con lo
  solicitado (`OperationUseCases.onSourceMovementConfirmed`). Si difiere,
  se registra una incidencia `DIFERENCIA_MONTO_MENOR/MAYOR` y la operación
  permanece `PENDIENTE` sin aplicar tasa. La única vía de avance es
  `acceptAmountDifference` (capacidad `VERIFICAR`, motivo obligatorio):
  resuelve la incidencia y aplica la tasa al **monto verificado real**.
  Rechazar la operación sigue disponible por el flujo normal. La
  comparación usa igualdad monetaria por valor y moneda (`Money.equals`).
- **P19 — Depósito durante suspensión del canal.** Si el par está
  deshabilitado al confirmarse el movimiento origen, se registra
  incidencia `CANAL_NO_DISPONIBLE` y la operación no avanza hasta que el
  canal se reactive y se reintente la verificación del movimiento.
- **P20 — Depósito durante ausencia de tasa.** Sin tasa aplicable en el
  instante efectivo del movimiento se registra incidencia
  `SIN_TASA_APLICABLE` y la operación permanece `PENDIENTE`
  (INV12: nunca se inventa una tasa).
- **P21 — Huecos entre tasas.** Un instante efectivo que cae en un hueco
  entre dos tasas vigentes resuelve `rateAt == null` y sigue el mismo
  camino de P20: incidencia, no inventar interpolación ni tasa.

Las políticas restantes (P03–P18, P22 y las no listadas) conservan el
comportamiento provisional de ADR-016 hasta su propia decisión.

## Alternativas descartadas

- **Aplicar la tasa al monto verificado y avanzar con incidencia abierta**
  (comportamiento previo): permitía liquidar sobre un importe que el
  titular no reconoció; contradice la regla de origen "el depósito debe
  coincidir exactamente".
- **Ajuste automático del monto solicitado al verificado**: corregiría en
  silencio una diferencia que puede ser error operativo o intento de
  fraude; la especificación exige incidencias trazables.
- **Bloquear el movimiento en lugar de la operación**: el movimiento es
  un hecho externo verificado; lo que se suspende es la consecuencia
  comercial (aplicar tasa y avanzar).

## Consecuencias

- `OperationUseCases.acceptAmountDifference` es un nuevo comando de
  dominio con capacidad `VERIFICAR`, motivo obligatorio, auditoría
  (`INCIDENCE_RESOLVED` + `AMOUNT_DIFFERENCE_ACCEPTED`) y resolución de la
  incidencia asociada.
- La UI de incidencias puede invocar la aceptación; el rechazo usa el
  flujo `reject` existente.
- `especificacion/17-politicas-pendientes/` marca P01, P02, P19, P20 y
  P21 como resueltas por este ADR.
