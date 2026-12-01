# ADR-015 — Reapertura de operación (D06)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

G-OPS-05: el origen permitía `RECHAZADO → COMPROBANTE_ENVIADO`
(`reenviar-comprobante`). El destino dejó `RECHAZADA` terminal. D06 decide
la política de reapertura.

## Decisión

1. **Solo ADMIN** (`Capability.ADMINISTRAR`) puede reabrir una operación en
   estado `RECHAZADA` o `CANCELADA` (las terminales "negativas"; `FINALIZADA`
   y `EXPIRADA` son irreversibles: la primera ya movió hechos confirmados,
   la segunda venció por política).
2. **Motivo obligatorio** y auditado (`OPERATION_REOPENED`, con motivo,
   actor y estado previo).
3. **Solo si el movimiento de origen no está CONFIRMADO:** si el origen ya
   está confirmado, la operación tiene tasa aplicada y Possibly efectos
   verificables; reabrirla rompería la trazabilidad. En ese caso se usa el
   flujo de incidencia/post-finalización.
4. La reapertura vuelve la operación a `PENDIENTE` con `expiresAt`
   recalculado según la política de expiración vigente (ADR-013), limpia el
   `rejectReason`/`cancelReason` operativo (se conserva en auditoría) y
   añade nota de sistema.
5. `expectedVersion` obligatorio para detectar contexto obsoleto.

## Alternativas descartadas

- Reabrir `FINALIZADA`: violaría la inmutabilidad de hechos confirmados.
- Reapertura por el mismo rol que rechazó (VERIFICAR): D06 exige ADMIN.
- Reabrir sin chequeo de origen: permitiría re-procesar un hecho ya
  verificado.

## Consecuencias

- `OperationStatus.allowedTransitions` no cambia (la reapertura es un caso
  de uso administrativo explícito, no una transición de estado libre).
- `OperationUseCases.reopen` + tests: ADMIN-only, motivo requerido, origen
  confirmado bloquea, auditoría y nota.
