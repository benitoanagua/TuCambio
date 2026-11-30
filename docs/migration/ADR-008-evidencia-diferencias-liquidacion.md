# ADR-008 — Evidencia mínima y política de diferencias (D07)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

G-EVI-01 pedía una política de evidencia mínima (P17/P18) y G-LIQ-05 la
política de diferencias en liquidación. El origen exigía comprobante para
operar; el destino permitía finalizar sin respaldo documental.

## Decisión

1. **Evidencia obligatoria para finalizar.** `confirmReceipt` (finalización de
   operación) exige que el movimiento de destino CONFIRMADO tenga al menos una
   evidencia asociada (`Evidence.movementId = destinationMovementId`), sin
   importar su estado de revisión. La evidencia puede estar PRESENTADA: la
   revisión es un proceso independiente; lo que se exige es el respaldo
   documental registrado.
2. **Diferencias → incidencia y bloqueo.** Cualquier diferencia de importe en
   el pago de destino genera incidencia (`PAGO_INSUFICIENTE` /
   `PAGO_EXCESIVO` / `DIFERENCIA_MONTO_*`) y **bloquea la finalización** hasta
   que un actor con `VERIFICAR` (OPERACIONES/ADMIN) la resuelva con motivo
   auditado. Nunca se ajusta el monto para "cuadrar".
3. **Resolución auditada.** Resolver una incidencia de diferencia requiere
   `resolution` no vacía; `IncidenceUseCases.transition` ya la persiste con
   `resolvedBy/resolvedAt` y el evento queda en auditoría.
4. **Comportamiento seguro elegido donde la spec era ambigua:** la comprobación
   de bloqueo se aplica a incidencias ABIERTA/EN_REVISION del tipo pago/
   diferencia ligadas a la operación. Otras incidencias (p. ej. ventana de
   depósito) no bloquean la recepción porque no afectan al importe pagado.

## Alternativas descartadas

- Bandera configurable `requireEvidenceToConfirm` en false por defecto:
  D07 exige evidencia; una bandera que la desactive contradice la decisión.
- Tolerancia de importe (p. ej. ±1%): no definida por la spec; se opta por
  igualdad estricta ya implementada en `registerPayout`/`confirmReceipt`.
- Ajuste automático del monto final: prohibido (nunca ajustar montos).

## Consecuencias

- `confirmReceipt` falla sin evidencia en el movimiento de destino y con
  incidencias de pago/diferencia abiertas; tests cubren ambos casos.
- G-EVI-01 y G-LIQ-05 quedan implementados (estado: pendiente de validación
  hasta ejecutar el gate).
