# ADR-019 — Sincronización inicial: backfill idempotente de datos preexistentes

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

El outbox (PR-31, ADR-004/017) solo registra comandos en el momento del
cambio local. Los datos creados **antes** de activar la sincronización
(catálogo, operaciones, movimientos ya existentes) nunca se encolaban, y
un hijo cuyo padre nunca fue encolado quedaba BLOCKED para siempre
("dependencia pendiente" / "referencia sin id remoto"). Además, los datos
demo del seed (solo builds debug) no deben subirse al servidor.

## Decisión

1. **`SyncBackfill`** (`application/SyncBackfill.kt`): con la
   organización verificada (el dispatcher lo invoca tras
   `requireSharedContext`, o la acción ADMIN "Re-escanear datos locales"),
   encola lo que falte: monedas, pares, tasas, operaciones, movimientos,
   asociaciones movimiento↔operación y las transiciones de movimiento
   necesarias para alcanzar su estado actual
   (DECLARADO→EN_VERIFICACION→CONFIRMADO/NO_CONFIRMADO).
2. **Idempotencia por `idempotencyKey`**: si la clave ya existe en el
   outbox (cualquier estado, incluido DISCARDED) no se vuelve a encolar.
   Para transiciones se comparan los `targetStatus` ya presentes por
   movimiento: nunca se duplican ni se saltan pasos, y cada paso nuevo
   encadena `dependsOnKeys` al anterior.
3. **Exclusión del seed** (`SeedMarkers` en `SeedData.kt`): los registros
   demo (ids `op-seed-*`/`mov-seed-*`, pares `pair-usd-bob`/`pair-eur-usd`/
   `pair-ars-bob`/`pair-usd-jpy`, monedas USD/EUR/BOB/ARS/JPY, tasas
   `publishedBy="seed"`) no se suben. Excepción: un padre demo **sí** se
   encola cuando un registro real depende de él (p.ej. una operación real
   sobre un par del seed), porque sin él el hijo quedaría BLOCKED.
4. **Sin comandos inventados**: las operaciones se crean siempre en su
   estado inicial remoto; la progresión la dan los movimientos. No hay
   comandos de transición de operación.
5. **Ejecución única por organización**: el dispatcher ejecuta el backfill
   una sola vez por org verificada, marcado en `SyncStatusStore`
   (`backfill_done_<orgId>`). "Re-escanear datos locales" (ADMIN,
   auditado `SYNC_RESCAN`) lo repite a demanda; es idempotente.
6. **Fail-closed**: sin configuración, sesión o membresía verificada no
   se encola ni se envía nada.

## Alternativas descartadas

- **Encolar al leer** (lazy): dispersa la lógica y hace impredecible el
  orden; el backfill explícito es auditable y testeable.
- **Subir también el seed**: contaminaría el tenant real con datos demo.
- **Dedupe solo por clave sin analizar transiciones**: duplicaría pasos
  intermedios o los saltaría, produciendo rechazos 4xx del servidor.

## Consecuencias

- Los datos preexistentes sincronizan sin intervención; un hijo de un
  padre preexistente deja de quedar BLOCKED tras backfill+despacho.
- Si el servidor ya tiene la moneda/par (creada por otro dispositivo),
  `create-currency`/`create-currency-pair` pueden responder error: la
  entrada queda FAILED con `lastError` legible. Resolverlo requiere un
  endpoint de lectura que hoy no existe (no se inventa); queda como
  limitación conocida hasta que el backend exponga consulta.
- "Validado" aquí significa con sender/gateway simulados; la ejecución
  real contra Supabase sigue pendiente (PR-33, manual).
