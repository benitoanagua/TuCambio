# ADR-027 — Comandos faltantes: desasociación y edición de borrador

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

C5 exige cerrar los dos huecos del ciclo sync que quedaban: la app
desasociaba movimientos y editaba borradores solo en local, sin comando
remoto. La edición remota toca una zona delicada: ADR-022 congeló el
payload tras el primer envío ("el servidor es la autoridad"). La
decisión provisional es una **excepción acotada**, no una revisión de
ADR-022: la edición remota solo existe mientras la operación remota
siga siendo borrador equivalente (PENDING, sin movimientos asociados,
sin tasa aplicada); cualquier otro estado es conflicto, nunca
last-write-wins.

## Decisión

- **`command_unassociate_external_movement`** (migración
  `20261202000100_missing_sync_commands.sql`): borra la fila de
  `operation_movements` del movimiento en el tenant. Rechaza
  `CONFIRMED` (espejo de `canBeModified` local) y rechaza si no hay
  asociación (error visible, no éxito silencioso). Idempotente por
  clave vía `claim_financial_command`/`finish_financial_command`;
  evento de dominio `MOVEMENT_UNASSOCIATED`.
- **`financial_operations.version`**: nuevo contador optimista del
  servidor (default 1), incrementado solo por
  `command_update_financial_operation_draft`.
- **`command_update_financial_operation_draft`**: edita
  `requested_amount` solo si `status = 'PENDING'`,
  `applied_rate_id IS NULL`, `source_effective_at IS NULL` y no hay
  `operation_movements`; exige `expected_version` igual a la versión
  actual (error `40001` → HTTP 409, no 5xx/reintento infinito). Evento
  `OPERATION_DRAFT_UPDATED` con la nueva versión.
- **App — desasociación**: `unassociate` encola `unassociate-movement`
  (endpoint `movement-unassociations`) solo si el movimiento tenía
  asociación local; depende de `sync-mov-*` y de la clave
  `sync-assoc-*` que la originó (el servidor es la autoridad si la
  asociación nunca llegó).
- **App — edición de borrador**: `updateDraft` mantiene ADR-022 salvo
  cuando `create-operation` está SENT y la entrada sigue bloqueada
  (LOCKED). Entonces encola `update-operation-draft` (endpoint
  `operation-draft-updates`) con:
  - `seq` = total de comandos de borrador jamás encolados + 1 → clave
    `sync-draft-{op}-{seq}` única aunque haya descartados;
  - `expectedVersion` = 1 + comandos de borrador vivos (no DISCARDED);
    si uno queda FAILED, los siguientes fallan por versión en el
    servidor de forma visible — se resuelve descartando y re-editando;
  - `dependsOnKeys` = `sync-op-{op}` + la clave del último comando de
    borrador vivo, para preservar el orden de aplicación remota.
- **Dispatcher**: `unassociate-movement` resuelve `movementId` y
  `update-operation-draft` resuelve `operationId` vía `remote_id_map`
  (sin mapeo → BLOCKED, nunca se envía un id local).
- **Backend**: DTOs `UnassociateMovementRequest` /
  `UpdateOperationDraftRequest`, repositorio, servicio y rutas
  `POST /movement-unassociations` y `POST /operation-draft-updates`.
  Se corrigió además un defecto latente en `PostgresFinancialCommandRepository`:
  `associateMovement` y `transitionMovement` no figuraban en la tabla
  `last` del helper `execute`, por lo que la clave de idempotencia se
  escribía en la posición del último parámetro de negocio (ahora
  explícitos: associate=6, transition=5).

## Consecuencias

- 14 comandos en el contrato (`sync-contract.json`), vectores y
  SyncContractTest de app y backend actualizados.
- La edición remota sigue siendo imposible tras cualquier avance del
  servidor (movimiento, tasa, liquidación): el comando es rechazado y
  queda FAILED visible; la app nunca reescribe el servidor en silencio.
- Un FAILED intermedio en la cadena de borradores bloquea las ediciones
  siguientes por `expected_version`: comportamiento fail-closed
  deliberado; la salida es descartar el FAILED (cascada ADR-021) y
  volver a editar.
- Sin pull de `version` remota: el `expected_version` se deriva del
  historial del outbox, no del servidor. Si un editor externo (futuro
  backend admin) tocara la operación, el primer comando de borrador
  fallaría por versión — visible, no destructivo.
