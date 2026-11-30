# ADR-022 — Edición de payloads del outbox antes/después del envío

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

El payload de un comando queda congelado al encolar. Pero la app permite
editar hechos declarados antes de su verificación/confirmación:
`OperationUseCases.updateDraft` (monto en BORRADOR) y
`MovementUseCases.editDeclaredMovement` (monto/fecha en DECLARADO). Si la
entrada create-* ya estaba encolada, el servidor recibiría el valor viejo
— y el servidor **no tiene comandos de edición**.

## Decisión

1. **`OutboxRepository.editPayloadIfUnsent`**: reemplaza el payload solo
   si la entrada está en PENDING, BLOCKED o FAILED **con `attempts == 0`**
   (un intento previo, aunque fallara de forma transitoria, pudo ser
   procesado por el servidor; cambiar el payload con la misma clave de
   idempotencia causaría conflicto). FAILED con `attempts == 0` vuelve a
   PENDING. La `idempotencyKey` nunca cambia.
   - `REPLACED` → la edición local procede.
   - `NOT_FOUND` (sin entrada o DISCARDED, que nunca se enviará) → la
     edición local procede igual que antes (offline-first intacto).
   - `LOCKED` (SENT o `attempts > 0`) → la edición se **rechaza** con
     "ya sincronizado: el servidor es la autoridad sobre este hecho" y no
     cambia nada (la transacción Room revierte también el cambio local).
2. **Puntos cubiertos**: `updateDraft` (monto de operación) y
   `editDeclaredMovement` (monto/fecha efectiva de movimiento). El resto
   de campos editables no forman parte de los payloads (la asociación es
   un comando propio; evidencias, liquidaciones y contrapartes no tienen
   comando remoto).
3. **Backfill coherente**: si nunca se encoló, la edición funciona como
   hoy y el backfill (ADR-019) tomará el valor actual al encolar.

## Alternativas descartadas

- **Comandos de edición remotos**: el backend no los tiene; inventarlos
  viola el alcance (solo los 7 comandos con paridad real).
- **Permitir siempre el reemplazo**: rompería la idempotencia del
  servidor si el comando ya pudo llegar.
- **Último valor gana en el servidor**: no existe tal semántica; el
  servidor es la autoridad sobre hechos compartidos.

## Consecuencias y limitaciones (H5)

- Un payload nunca se reemplaza si pudo haber llegado al servidor.
- **H5 (solo documentado, no implementado)**: no hay pull, ni
  sincronización de desasociación, ni evidencias/liquidaciones remotas, ni
  comandos de edición en el servidor. Los hechos editados tras el envío
  divergen: el servidor conserva su versión y la app lo refleja en la UI
  de sincronización.
