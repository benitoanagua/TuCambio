# ADR-018 — Pantalla de estado de sincronización y acciones manuales

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

Con el outbox durable (PR-31) y las dependencias/mapeo de ids
(ADR-017) no había forma visible de saber qué comandos están
pendientes, fallidos o bloqueados, ni de recuperarse de un fallo sin
borrar datos. El `DispatchReport` del dispatcher se perdía al terminar
el worker.

## Decisión

1. **Pantalla "Sincronización"** accesible desde Más para perfiles con
   `Capability.VER_SINCRONIZACION` (nuevo; ADMIN por matriz completa,
   OPERACIONES explícitamente; SOCIO y TASAS no la ven).
2. **Resumen**: conteos por estado (PENDING, SENT, FAILED, BLOCKED,
   DISCARDED), fecha y contadores del último `DispatchReport`
   persistido en DataStore (`SyncStatusStore`, sobrevive reinicios) y
   el `skippedReason` cuando la sincronización está inactiva. Además se
   muestra el motivo estático de configuración (`syncUnavailableReason`:
   sin SUPABASE_URL/SUPABASE_ANON_KEY/API_BASE_URL o sin Supabase Auth).
3. **Lista de comandos**: tipo, recurso legible (`resourceLocalId` o
   `idempotencyKey`), estado con chip, intentos, `lastError` y fecha.
4. **Acciones solo ADMIN** (`Capability.ADMINISTRAR`), cada una con
   `AuditEvent`:
   - **Reintentar** (FAILED o BLOCKED): `retry` → PENDING con
     `attempts=0` y `unblockDependents` devuelve a PENDING los hijos
     BLOCKED que dependen de su clave. Auditoría `SYNC_RETRY`.
   - **Reintentar todos los fallidos**: mismo ciclo para todas las
     FAILED. Auditoría `SYNC_RETRY` por entrada.
   - **Descartar** (solo FAILED, motivo obligatorio no vacío): estado
     `DISCARDED`, conserva la entrada y el cambio local, guarda el
     motivo en `lastError`. Auditoría `SYNC_DISCARD`.
   - **Sincronizar ahora**: encola un `OneTimeWorkRequest` del
     `CommandSyncWorker` (`CommandSyncScheduler.runNow`) con la misma
     constraint de red; si la sincronización no está configurada
     devuelve y muestra el motivo, sin encolar nada. Auditoría
     `SYNC_NOW`.
5. **Fail-closed intacto**: la pantalla solo lee Room/DataStore; ninguna
   acción requiere red. Sin configuración muestra el motivo y la app
   sigue operando offline igual.

## Alternativas descartadas

- Permitir descartar BLOCKED: un bloqueo no es un fallo — la causa
  (padre fallido/pendiente) sigue viva; solo FAILED es terminal para el
  comando. El motivo de descarte queda en la entrada (trazable) y en
  auditoría.
- Borrar entradas descartadas: viola la trazabilidad del outbox; el
  estado DISCARDED las saca del despacho sin perder el historial.
- WorkManager periódico más corto en lugar de OneTimeWork: el periódico
  de 15 min ya existe; "sincronizar ahora" es una petición puntual con
  constraint de red, no cambia la política de fondo.

## Consecuencias

- `SyncUseCases` (permisos + auditoría), `SyncStatusStore` (DataStore),
  `SyncStatusScreen` + ruta `sync` + entrada en MoreScreen, flujos en
  `AppViewModel`, `Capability.VER_SINCRONIZACION`.
- `SyncUseCaseTest`: permisos negativos (SOCIO, OPERACIONES), motivo
  obligatorio de descarte, auditoría registrada, reintento que resetea
  intentos y desbloquea hijos, "sincronizar ahora" con/sin
  configuración.
- Un padre DISCARDED deja a sus hijos BLOCKED de forma permanente y
  visible: es la señal para que un humano descarte también los hijos o
  corrija la causa.
