# ADR-023 — Liquidación remota: pago de destino y finalización

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

La app tenía liquidación individual completa (`SettlementUseCases`)
pero el servidor no tenía ningún comando de liquidación: un pago
registrado localmente nunca llegaba al backend y la operación quedaba
divergente. Además, los estados `PENDING_SETTLEMENT`/`IN_SETTLEMENT`/
`FINALIZED` de `financial_operations` existían sin uso.

## Decisión

Dos comandos nuevos con paridad de reglas con la app:

- **`pay-settlement`** → `POST /api/v1/tenants/{tenantId}/settlement-payments`
  → `command_pay_settlement`:
  - La operación debe tener tasa aplicada (equivalente remoto del estado
    local EN_LIQUIDACION: origen confirmado + tasa resuelta).
  - Exactamente **un** pago por operación (`unique(tenant_id, operation_id)`;
    la app impone la misma regla).
  - Importe > 0, `paid_at` no futuro (margen de reloj), institución y
    referencia obligatorias.
  - Debe existir un movimiento de destino **asociado** a la operación con
    el **mismo importe y moneda** (estado DECLARED basta para registrar el
    pago; la confirmación se exige al finalizar — igual que la app, donde
    `registerPayout` crea el movimiento y `confirmReceipt` exige CONFIRMADO).
  - La operación pasa a `IN_SETTLEMENT`.
- **`finalize-settlement`** → `POST .../settlement-finalizations` →
  `command_finalize_settlement`:
  - Exige pago registrado y movimiento de destino asociado en estado
    `CONFIRMED` con importe/moneda coincidentes con el pago.
  - La operación pasa a `FINALIZED`. Segunda finalización con otra clave
    → conflicto `23505` (idempotencia por clave: misma clave+payload =
    replay; clave distinta sobre op ya FINALIZED = conflicto).

Ambos comandos son `security definer`, capability `operations.settle`,
tenant/actor scoped y auditados en la misma transacción. La tabla
`settlement_payments` no admite DML directo (RLS sin políticas, grants
revocados a `anon`/`authenticated`/`tucambio_backend`).

**App**: `SyncPayloads.paySettlement`/`finalizeSettlement` +
`settlement-payments`/`settlement-finalizations` en el outbox. Al
`registerPayout` se encolan `create-movement` (pago), `associate-movement`
(DESTINO) y `pay-settlement` con dependencias; `confirmReceipt` encola
`finalize-settlement` dependiente del pago. El backfill (ADR-019) encola
los pagos de payouts no-seed y las finalizaciones de ops FINALIZADA.
`CommandDispatcher` resuelve `operationId` local→remoto para ambos
comandos.

## Alternativas descartadas

- **Un solo comando "settle"**: la app separa registro de pago y
  confirmación de recepción (dos momentos con evidencia entre medias);
  fusionarlos perdería paridad.
- **Pago sintético del lote en el servidor**: prohibido por el mandato;
  el lote llega como `pay-settlement-batch` en C2 (PR siguiente), nunca
  como pagos inventados por ítem.
- **Exigir evidencia remota en finalize**: la sincronización de
  evidencias aún no existe (C3); exigirla ahora haría imposible
  finalizar remotamente. Limitación explícita abajo.

## Consecuencias y limitaciones

- El servidor ya no acepta una operación "liquidada" sin pago real ni
  finalización sin destino CONFIRMED: la divergencia G-ARQ-01 queda
  cerrada para el flujo individual.
- **Limitación**: la regla local de `confirmReceipt` también exige ≥1
  evidencia y ausencia de incidencias de pago/diferencia abiertas; el
  servidor no puede verificarlo hasta C3 (evidencias) — documentado,
  no simulado.
- **Limitación**: la liquidación por lote (C2) aún no tiene comando
  remoto; los payouts con `batchId` solo sincronizan su pago individual
  cuando existan (el pago de lote como hecho único llega en C2).
- Sin pull: el estado `IN_SETTLEMENT`/`FINALIZED` remoto no baja a la
  app (C4).

## Pruebas

- `supabase/tests/assert_settlement_commands.sql`: RLS, cross-tenant,
  idempotencia (replay y conflicto), importe/moneda, pago duplicado,
  destino no confirmado, capability.
- `backend`: `FinancialCommandServiceTest` + vectores
  `sync-contract.json` (`pay-settlement`, `finalize-settlement`) en
  `SyncContractTest` de app y backend.
- `app`: `SyncHardeningTest` — encolado de los tres comandos con
  dependencias y resolución de `operationId` remoto.
