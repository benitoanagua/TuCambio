# ADR-017 — Mapeo de ids local→remoto y orden por dependencia del outbox

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

PR-31 dejó un outbox durable con dispatcher fail-closed, pero contra el
backend real había tres huecos:

1. **Enums**: los payloads enviaban `enum.name` local (`ORIGEN`,
   `EN_VERIFICACION`); el servidor solo acepta `movement_role ∈
   {ORIGIN, DESTINATION}` y `target_status ∈ {IN_VERIFICATION, CONFIRMED,
   NOT_CONFIRMED}` (supabase/migrations/20261109000800 y 20261109000900).
   `DECLARADO` no tiene transición remota: es el estado inicial que crea
   `create-movement`.
2. **Ids**: la app usa ids locales con prefijo (`pair-*`, `op-*`,
   `mov-*`); el servidor exige UUID y genera los suyos, devolviendo
   `FinancialCommandResponse(resourceId, replayed, code, status)`. Ese
   `resourceId` no se persistía y las referencias (`pairId`,
   `operationId`, `movementId`) viajaban con ids locales.
3. **Orden**: el outbox despachaba por `createdAt` sin dependencias; un
   hijo se intentaba aunque el padre aún no existiera en el servidor.

## Decisión

1. **Contrato explícito** (`SyncCommands.kt`): los enums se traducen con
   funciones explícitas (`remoteMovementRole`, `remoteTargetStatus`),
   nunca `enum.name`. El contrato queda fijado por vectores compartidos
   en `docs/migration/vectors/sync-contract.json`, verificados por
   `SyncContractTest` en app (payloads generados == vectores) y en
   backend (deserialización en los Request DTO + enums permitidos leídos
   del SQL por regex; casos inválidos rechazados).
2. **`remote_id_map`** (Room v16): `(entityType, localId,
   organizationId, remoteId, createdAt)`, PK compuesta por los tres
   primeros. El `resourceId` de la respuesta se persiste en
   `remote_id_map` en la misma transacción Room que marca la entrada
   SENT (`OutboxRepository.markSent(id, remoteMapping)`), también cuando
   `replayed=true`. El mapeo sobrevive reinicios y no se mezcla entre
   organizaciones.
3. **Resolución de referencias en el dispatcher** (no al encolar: los
   ids remotos no existen offline): antes de enviar, los campos que
   referencian recursos (`pairId`, `operationId`, `movementId` y el
   segmento `movements/{id}` del endpoint de transiciones) se reescriben
   con el id remoto del `remote_id_map`. Si falta el mapeo del padre, la
   entrada queda `BLOCKED` con `lastError = "dependencia pendiente:
   <clave>"` — no FAILED, porque no es un fallo.
4. **Dependencias explícitas**: cada `SyncCommand` declara
   `dependsOnKeys` (lista de `idempotencyKey` de padres): par→monedas,
   tasa→par, operación→par, associate→operación+movimiento,
   transition→movimiento. El dispatcher evalúa en orden de dependencias
   aunque `createdAt` difiera, y nunca envía un hijo cuyo padre no está
   SENT (ni existe en el outbox ni está BLOCKED/PENDING/FAILED).
5. **Padre FAILED ⇒ hijos BLOCKED**: al fallar permanentemente un
   comando, sus dependientes quedan BLOCKED (no FAILED). El reintento
   manual (`SyncUseCases.retryEntry`/`retryAllFailed`, ADR-018) devuelve
   el padre a PENDING con `attempts=0` y desbloquea a los hijos; el
   siguiente despacho reevalúa todo. Un padre reintentado con éxito
   desbloquea a sus hijos sin intervención extra.
6. **`SendOutcome.Accepted`** lleva `resourceId` opcional; el gateway lo
   extrae de `FinancialCommandResponse` y el dispatcher lo convierte en
   `RemoteIdMapping` usando `resourceEntityType`/`resourceLocalId` del
   comando (solo comandos `create-*`).

## Alternativas descartadas

- Resolver ids remotos al encolar: imposible offline (el servidor aún no
  generó los UUID).
- Columna `dependsOnKey` única: associate tiene dos padres; una lista
  JSON (`dependsOnKeys`) es la forma más simple que funciona.
- Reescribir el payload al materializar el padre: más frágil que
  resolver en el momento del envío; el payload almacenado conserva el
  id local como trazabilidad.
- Derivar dependencias por convención de claves: frágil ante claves
  compuestas (`sync-assoc-mov-1-op-1-ORIGIN`); la declaración explícita
  es auditable.

## Consecuencias

- Room v16 (`remote_id_map`, columnas `dependsOnKeys`,
  `resourceEntityType`, `resourceLocalId`, estado `BLOCKED`);
  `MIGRATION_15_16` + caso `RoomSchemaMigrationTest` v15→v16.
- `CommandSyncDependencyTest` cubre: mapeo tras éxito y replayed,
  referencias remotas en rate/operation/associate/transition, hijo
  BLOCKED, padre FAILED→hijos BLOCKED, reintento que desbloquea, orden
  por dependencia, aislamiento por organización, sin red no cambia nada.
- El estado `DISCARDED` (ADR-018) convive: un padre descartado deja a
  sus hijos BLOCKED indefinidamente hasta que un humano resuelva la
  causa (el bloqueo es visible en la pantalla de sincronización).
- La idempotencia por clave y el rechazo de payload distinto con la
  misma clave se mantienen (`OutboxRepository.enqueue`).

## Pendiente

- Validación de extremo a extremo contra backend+Supabase reales
  (PR-33, opcional y manual). Los tests usan sender/gateway simulados
  con el contrato verificado por vectores.
