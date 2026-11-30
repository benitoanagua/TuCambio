# ADR-004 — Sincronización offline-first por comandos

- **Estado:** Aceptado
- **Decisión:** D11 — opción B: outbox local y sincronización por comandos
- **Fecha:** 2026-11-29
- **Gaps:** G-ARQ-01, G-ARQ-05
- **Alcance inicial:** PR-31
- **Dependencias no resueltas:** D02 (tenant/organización); D01 se resolvió mediante ADR-005

## Contexto

La aplicación Android opera offline con Room y contiene flujos financieros que no están implementados íntegramente en el backend. El backend Ktor/Supabase ya expone comandos financieros acotados con autorización tenant/capability, clave de idempotencia y hash del request. La sincronización no debe convertir la app en una réplica completa ni permitir que una escritura local se interprete como hecho externo confirmado.

La decisión provisional anterior de D11 ("sin sync; contrato y outbox diseñados") queda sustituida por esta decisión explícita del usuario.

## Decisión

1. **Modo offline preservado.** Room permite continuar las operaciones locales sin red. Ningún flujo offline depende de Ktor, Supabase, PostgreSQL, Realtime ni Docker.
2. **Sin réplica completa.** Se sincronizan comandos de negocio explícitos y sus resultados; no se replica indiscriminadamente cada tabla ni cada fila.
3. **Autoridad del servidor sobre hechos compartidos confirmados.** Cuando un comando requiere confirmación remota, el cliente no marca el hecho como confirmado hasta recibir una respuesta válida del backend. El servidor valida autorización, precondiciones, concurrencia e invariantes dentro de una transacción PostgreSQL.
4. **Outbox durable y entrega al menos una vez.** El cliente conserva el comando hasta recibir un resultado terminal. Reintentos reutilizan exactamente la misma clave de idempotencia y el mismo contenido. Una clave reutilizada con contenido distinto es conflicto, nunca un comando nuevo.
5. **Comandos inmutables.** Una vez encolado, el tipo, payload, identidad de correlación, hash y clave de idempotencia no se editan. Una corrección produce un comando nuevo, vinculado al anterior cuando corresponda.
6. **Concurrencia explícita.** Los comandos que modifican agregados llevan `expectedVersion` cuando el contrato del agregado lo soporte. Una versión obsoleta genera conflicto explícito; no se aplica last-write-wins.
7. **Orden por agregado.** No se despacha un comando posterior de un agregado mientras exista uno anterior sin resultado terminal. Agregados distintos pueden procesarse independientemente.
8. **Resultados canónicos.** Una respuesta aceptada incluye identificador remoto, resultado del comando y versión/estado autoritativo disponible. El cliente integra esos datos como confirmación del servidor, conservando el rastro local.
9. **Fallos y conflictos preservados.** Estados locales mínimos: PENDING, IN_FLIGHT, ACKNOWLEDGED, REJECTED y CONFLICT. Un error de red no es rechazo de negocio. Los comandos rechazados o en conflicto permanecen consultables y no se borran automáticamente.
10. **Canal de escritura único.** Los comandos financieros remotos pasan por Ktor y funciones SQL controladas. No se escriben tablas financieras directamente mediante PostgREST ni Realtime. Realtime puede invalidar/actualizar lecturas después del commit, pero no es fuente de verdad ni canal de comandos.

## Contrato de comando

El envelope lógico tendrá, como mínimo:

- `commandId`: UUID estable generado en el dispositivo.
- `commandType` y `schemaVersion`: tipo versionado del comando.
- `tenantId` y `actorId`: identidad remota autenticada y ámbito autorizados; no se derivan de valores enviados libremente por UI.
- `aggregateType`, `aggregateId` y `expectedVersion` cuando aplique.
- `idempotencyKey`: estable durante todos los reintentos.
- `payload`: datos mínimos necesarios para ejecutar el comando.
- `payloadSha256`: hash del contenido canónico para detectar reutilización inconsistente.
- `createdAt` y `correlationId`: trazabilidad, no autoridad temporal del dominio.

La serialización será canónica y versionada. Los importes se transportarán como strings decimales, nunca como floating point. Los instantes se transportarán como ISO-8601 con zona/offset explícito.

## Límites de la primera entrega

- PR-31 puede diseñar el envelope y la máquina de estados del outbox.
- No se despacha ningún comando hasta resolver D02: AuthPort ya vincula la identidad remota autenticada, pero la app todavía no tiene un `tenantId` operativo.
- Solo podrán sincronizarse tipos de comando con implementación equivalente y pruebas de paridad en backend. El backend actual cubre catálogo, pares, tasas, creación de operación, creación/asociación/transición de movimientos; otros flujos permanecen locales hasta tener comandos remotos equivalentes.
- No se sincronizan PIN, hashes de PIN, archivos privados, secretos, selección de perfil ni datos de UI.
- PR-32 incorpora el adaptador cliente conforme a ADR-005. PR-33 sigue siendo integración local opcional, nunca requisito de la app offline.

## Alternativas descartadas

- **Sin sincronización:** no satisface la necesidad de compartir hechos entre dispositivos/servidor que motiva D11.
- **Réplica completa:** multiplica conflictos, amplía superficie de seguridad y duplica estado sin contratos de dominio completos.
- **Last-write-wins:** puede sobrescribir movimientos, snapshots o transiciones financieras y queda prohibido.

## Consecuencias

- Room sigue siendo la base local disponible offline; el servidor es autoridad para el resultado de comandos remotos y hechos compartidos confirmados.
- La sincronización será incremental por comando y por cobertura de backend, no una promesa de paridad total inmediata.
- D02 es gate técnico obligatorio antes de activar el dispatcher.
- Toda nueva transición sincronizada requiere contrato, autorización, idempotencia, control de versión y pruebas cruzadas app/backend/SQL.

## Criterios de aceptación de PR-31

- Contrato documentado y versionado.
- Outbox persistente con estados terminales/no terminales, sin pérdida ante cierre/reinicio.
- Reintento de entrega conserva clave y hash.
- Pruebas de duplicado idempotente, clave con payload distinto, error de red, conflicto de versión, orden por agregado y no-confirmación antes del ACK.
- Prueba de round-trip contra backend para al menos un comando soportado, solo cuando exista actor y tenant de prueba válidos.
- Ninguna sincronización financiera activa en builds hasta resolver D02 y habilitar explícitamente el dispatcher.

## Actualización 2026-11-30 — implementación PR-31 (v2)

La implementación materializó esta decisión con dos precisiones registradas en ADRs propios:

- **ADR-017** concreta el mapeo de ids local→remoto (`remote_id_map`, Room v16) y el orden por dependencia (`dependsOnKeys`, estados BLOCKED/DISCARDED): los `resourceId` devueltos por `FinancialCommandResponse` se persisten en la misma transacción que marca SENT; las referencias del payload y del endpoint se resuelven a ids remotos en el momento del envío; un padre FAILED deja a sus hijos BLOCKED hasta su reintento.
- **ADR-018** añade la pantalla "Sincronización" (lectura ADMIN/OPERACIONES; reintento, reintento masivo, descarte con motivo y "Sincronizar ahora" solo ADMIN, todo auditado) y la persistencia del último `DispatchReport` en DataStore.
- El contrato de payloads quedó fijado por vectores compartidos (`docs/migration/vectors/sync-contract.json`) verificados en app (`SyncContractTest`) y backend (`SyncContractTest`): enums traducidos explícitamente (`ORIGIN`/`DESTINATION`, `IN_VERIFICATION`/`CONFIRMED`/`NOT_CONFIRMED`), nunca `enum.name`; `DECLARADO` no genera comando de transición.
- La máquina de estados real es PENDING/SENT/FAILED/BLOCKED/DISCARDED (más simple que la lista conceptual PENDING/IN_FLIGHT/ACKNOWLEDGED/REJECTED/CONFLICT: SENT equivale a ACKNOWLEDGED terminal para el comando, FAILED a REJECTED permanente y BLOCKED cubre la espera por dependencia; los conflictos de versión siguen siendo responsabilidad del backend, que responde 4xx → FAILED).
- Sigue pendiente la validación de extremo a extremo contra backend+Supabase reales (PR-33, opcional y manual): los tests usan sender/gateway simulados con contrato verificado por vectores.

## Actualización 2026-11-30 (bis) — endurecimiento del outbox (PR-31 v3)

La revisión de huecos H1–H5 materializó cuatro ADRs adicionales; H5 queda como limitación explícita:

- **ADR-019 (H1)**: backfill idempotente por organización verificada (`SyncBackfill`): encola lo preexistente (sin el seed), con transiciones encadenadas y sin saltar pasos; el dispatcher lo ejecuta una vez por org y la UI lo repite con "Re-escanear datos locales" (auditado). Si el servidor rechaza por duplicado, la entrada queda FAILED con `lastError` legible — resolverlo requiere un endpoint de lectura que no existe.
- **ADR-020 (H2)**: `actorProfileId` en `outbox_entries` (Room v17) y `adoptUnassigned`: las entradas sin organización se adoptan solo para su perfil (o legadas sin actor) en la org verificada; nunca se reasignan a otra org; auditado `OUTBOX_ADOPT`.
- **ADR-021 (H3)**: descarte en cascada transitivo con `discardedByCascadeOf` y restauración en cascada del padre; BLOCKED descartable; hijos SENT intactos; nada se borra.
- **ADR-022 (H4)**: `editPayloadIfUnsent` reemplaza el payload solo si la entrada nunca pudo llegar al servidor (PENDING/BLOCKED/FAILED con `attempts == 0`); SENT o `attempts > 0` bloquea la edición con mensaje claro ("ya sincronizado: el servidor es la autoridad").
- **Orden de despacho**: pases acotados (`MAX_DISPATCH_PASSES`) hasta que no haya progreso; una cadena completa se envía en un ciclo aunque `createdAt` esté invertido.
- **Limitaciones H5 (explícitas, acotadas)**: pull mínimo implementado (ADR-026: catálogo, tasas y estados confirmados de entidades mapeadas; las entidades remotas nuevas no se insertan por falta de campos locales obligatorios en los reads), sin sincronización de desasociación, estados de revisión de evidencia sin comando remoto, y el servidor no tiene comandos de edición — las ediciones post-envío divergen a favor del servidor. La **liquidación individual y por lote** ya tiene comandos remotos con paridad de reglas (`pay-settlement`/`finalize-settlement`/`pay-settlement-batch`, ADR-023/ADR-024); la exigencia local de evidencia mínima no es verificable en el servidor hasta la sincronización de evidencias.
