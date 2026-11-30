# ADR-026 — Pull mínimo de solo lectura

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

C4 exige descarga del servidor de monedas, pares, tasas y estado de
operaciones/movimientos confirmados. El backend ya exponía lecturas
paginadas (`operations`, `movements`, `currency-rates`, `events`) con
capability `financial.read`; faltaba el catálogo (monedas/pares) y toda
la mitad app. Regla dura: el servidor manda en hechos confirmados, los
conflictos se muestran como incidencia, nunca se sobrescribe.

## Decisión

- **Nuevo endpoint de lectura** `GET /api/v1/tenants/{t}/catalog` →
  `query_tenant_catalog` (migración `20261201000100_tenant_catalog_read.sql`,
  `security definer`, capability `financial.read`, sin DML de cliente).
  Devuelve `{currencies, pairs}` del tenant.
- **`SyncPull`** corre tras cada `commandSync()` (best-effort, nunca
  rompe el ciclo): catálogo → tasas → movimientos CONFIRMED →
  operaciones FINALIZED. Sin contexto verificado o sin red, no hace nada.
- **Catálogo insert-only**: monedas ausentes se crean; pares ausentes se
  crean con el uuid remoto como id local + `PairConfiguration`; pares
  existentes por (base,quote) solo registran el mapeo remoto en
  `remote_id_map` (nunca se duplican ni se renombran).
- **Tasas insert-only**: dedupe por (par local, validFrom, buy, sell);
  `closeOpenWindows=false` para no tocar ventanas locales; id local =
  uuid remoto + mapeo identidad.
- **Reconciliación solo de mapeados**: operaciones/movimientos remotos
  sin contraparte local **no se insertan** (`remoteOnly` en el informe):
  los reads no exponen `direction` del movimiento ni `type` de la
  operación y fabricarlos violaría "no inventar". Cuando exista un read
  completo se revisará.
- **Sentido único de aplicación**: un movimiento local
  DECLARADO/EN_VERIFICACION con CONFIRMED remoto pasa a CONFIRMADO
  (hecho confirmado nuevo, nunca downgrade); NO_CONFIRMADO local vs
  CONFIRMED remoto → incidencia `VERIFICACION` ABIERTA con marcador
  `sync-pull:` (deduplicada por entidad) y **sin overwrite**. Operación
  remota FINALIZED con local no FINALIZADA → incidencia (la app no
  fabrica hechos de liquidación); FINALIZADA local + FINALIZED remoto
  → sincronizada.
- **`remote_id_map` bidireccional**: nuevas consultas DAO/repo
  `localIdForRemote` y `recordRemoteMapping` (sin cambio de esquema).
- Auditoría `SYNC_PULL` por organización con el desglose del informe.

## Consecuencias

- El pull es de solo lectura local→servidor: jamás encola comandos ni
  modifica el outbox.
- Entidades creadas en otro dispositivo no aparecen localmente hasta
  que exista un read completo (limitación documentada, no simulada).
- Conflictos quedan visibles como incidencias abiertas, coherente con
  el flujo de incidencias existente.
- `PullReport` se devuelve al caller (`commandSync`); la persistencia
  del último informe en UI queda como mejora opcional.
