# ADR-024 — Liquidación por lote remota: un pago, muchos ítems

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

La app procesa lotes con `SettlementUseCases.processBatch`: un único
`BatchPayment` externo cuyo importe es exactamente la suma de los
montos finales pendientes, con reparto por operación usando claves de
idempotencia derivadas (`{paymentKey}:{opId}`) y errores parciales por
ítem. El servidor (tras ADR-023) solo tenía `pay-settlement` individual;
sin comando de lote, un lote local nunca llegaría al backend (o llegaría
como pagos individuales que el servidor rechazaría por duplicar el
hecho externo).

## Decisión

- **`pay-settlement-batch`** → `POST /api/v1/tenants/{tenantId}/settlement-batch-payments`
  → `command_pay_settlement_batch` + tablas `settlement_batches` y
  `settlement_payments.batch_id`:
  - El pago externo único se valida con las mismas reglas que el
    individual (importe > 0, `paid_at` no futuro, institución y
    referencia obligatorias, moneda 3–12).
  - `operationIds` no vacío ni duplicado. El servidor **deriva** el
    importe de cada ítem del movimiento de destino declarado (nunca del
    cliente) y exige `amount == Σ` de los pendientes.
  - Fase 1 clasifica ítems en orden determinista de ids: no encontrada,
    cerrada, sin tasa aplicada o sin movimiento de destino → `ERROR`
    (fuera de la suma); ya pagada → `OMITIDA` (equivalente al ítem
    LIQUIDADA del lote local, excluido del reintento).
  - Fase 2 inserta una fila `settlement_payments` por pendiente con
    `batch_id`, en subbloque propio (savepoint implícito de
    `EXCEPTION`): un fallo de ítem no aborta a los demás ni pierde
    operaciones. La operación pasa a `IN_SETTLEMENT`.
  - Resultado jsonb con `paid`/`errors`/`skipped`/`items`; el lote queda
    `COMPLETED` o `COMPLETED_WITH_ERRORS` (espejo de
    `SettlementBatchStatus`).
  - Idempotencia: misma clave+hash = replay del resultado; clave nueva
    sobre operaciones ya pagadas → `OMITIDA` y, si no queda ningún
    pendiente, rechazo `23514`.
- **App**: `SyncPayloads.paySettlementBatch` genera UN comando
  `sync-bpay-{batchId}` con `operationIds`, `amount = Σ payouts`,
  `currencyCode`, `paidAt`, `reference`, `institution` y dependencias a
  `sync-op-*`/`sync-mov-*`/`sync-assoc-*-DESTINATION` de cada ítem. En
  `processBatch`, `registerPayout` encola solo create+associate del
  movimiento (sin `pay-settlement` por ítem) y el comando de lote se
  encola una vez con los ítems liquidados; los ítems con error local no
  viajan (divergencia visible, nunca pago sintético). El backfill
  encola `pay-settlement-batch` por lote (no `pay-settlement` por payout
  con `batchId`) y `finalize-settlement` depende de `sync-bpay-*`.
- **Dispatcher**: `pay-settlement-batch` reescribe cada elemento de
  `operationIds` local→remoto vía `remote_id_map`; cualquier id sin
  mapeo deja la entrada BLOCKED.

## Alternativas descartadas

- **Reusar `pay-settlement` por ítem**: duplicaría el hecho externo —
  el servidor no sabría que es un solo pago y el importe por ítem no
  cuadraría con la realidad bancaria.
- **Pagos sintéticos por ítem en el servidor**: prohibido por el
  mandato (C2); el reparto es derivado, no inventado.
- **Lote todo-o-nada**: la app define errores parciales por ítem como
  comportamiento seguro; el servidor lo refleja con subbloques y
  `COMPLETED_WITH_ERRORS`.
- **Client sends per-item amounts**: el servidor es autoridad sobre los
  hechos compartidos; los importes se derivan del movimiento de destino.

## Consecuencias y limitaciones

- El total del lote remoto solo cubre los ítems enviados; si un ítem
  falló en local nunca viaja — la operación queda `EN_LIQUIDACION` en
  ambos lados hasta corregirse (visible, no silencioso).
- `finalize-settlement` de un ítem de lote depende de `sync-bpay-*`;
  funciona igual que el individual una vez SENT el lote.
- La evidencia mínima del pago de lote sigue siendo regla local hasta
  C3 (sincronización de evidencias).
- Sin pull: `COMPLETED_WITH_ERRORS` remoto no baja a la app (C4).

## Pruebas

- `supabase/tests/assert_settlement_batch.sql`: privilegios, total
  incorrecto, reparto con `batch_id`, replay, conflicto de clave,
  error parcial (`COMPLETED_WITH_ERRORS`), reintento sin pendientes,
  cross-tenant y DML directo denegado. **Escrito, pendiente de
  ejecución contra Supabase local.**
- Backend: `PaySettlementBatchRequest` en `SyncContractTest` y
  `FinancialCommandServiceTest`; ruta
  `/settlement-batch-payments`.
- App: `SyncContractTest` (vector `pay-settlement-batch`),
  `SyncHardeningTest.processBatch encola un solo pay-settlement-batch…`.
