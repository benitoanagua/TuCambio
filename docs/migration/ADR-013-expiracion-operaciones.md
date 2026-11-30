# ADR-013 — Expiración de operaciones: 24 h por defecto, configurable (D04)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

`AppSettings.operationExpirationHours` era `null` = sin expiración, con la
política pendiente (D04/P09). D04 fija: valor por defecto 24 h **por
organización**, configurable.

## Decisión

1. **Defecto global 24 h:** `AppSettings.operationExpirationHours` pasa de
   `null` a `24`. Las operaciones nuevas reciben `expiresAt =
   createdAt + ttl` salvo que se indique otro valor.
2. **Configuración por organización:** nueva tabla local
   `organization_settings(organization_id PK, operation_ttl_hours NULL)` —
   configuración del dispositivo por organización, no caché remota (no la
   sobrescribe la sincronización de membresías). `null` = hereda el defecto
   global de 24 h.
3. `0` o valor explícito en `organization_settings` desactiva o ajusta la
   expiración para esa organización. La resolución es:
   `orgOverride ?: appSettings.operationExpirationHours` (defecto 24).
4. `expireStale` ya implementa la expiración idempotente (G-OPS-02) y excluye
   operaciones con origen CONFIRMADO; no cambia.

## Alternativas descartadas

- Expiración solo global: D04 pide granularidad por organización.
- Guardar el TTL en la caché `organizations`: esa tabla refleja el servidor;
   mezclar configuración local rompería la sincronización.
- `null` = sin expiración como defecto: D04 fija 24 h.

## Consecuencias

- Migración Room v14: columna nueva en `app_settings` no hace falta (el
  default vive en el modelo); nueva tabla `organization_settings`.
- `createOperation` resuelve el TTL vía `OrganizationUseCases`/settings.
- Tests: defecto 24 h, override por organización, override desactivado.
