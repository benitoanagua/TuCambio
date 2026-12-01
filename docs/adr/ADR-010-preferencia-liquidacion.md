# ADR-010 — Preferencia de liquidación: por depósito (defecto) / diaria (D09)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

G-LIQ-04: el origen permitía al socio elegir entre liquidación por cada
depósito o una liquidación diaria agrupada. D09 fija: por defecto "por
depósito"; el socio puede elegir "diaria" en su perfil; afecta solo la
agrupación de liquidaciones, nunca los montos.

## Decisión

1. `UserProfile.payoutPreference ∈ {POR_DEPOSITO, DIARIA}`, defecto
   `POR_DEPOSITO`. Solo el propio perfil (o ADMIN) la modifica.
2. La preferencia **no cambia ningún monto ni estado**: cada operación sigue
   liquidándose por su `finalTargetAmount` exacto. Solo guía la sugerencia de
   agrupación al crear lotes.
3. Con `DIARIA`, la sugerencia de lote para un dueño incluye todas sus
   operaciones `EN_LIQUIDACION` del día civil local (zona del dispositivo)
   que compartan moneda y destino de pago; con `POR_DEPOSITO`, la sugerencia
   es solo la operación indicada. El operador siempre puede crear el lote
   manualmente — la preferencia es una conveniencia, no una restricción.

## Alternativas descartadas

- Liquidación automática diaria sin intervención: los pagos son hechos
  externos; nunca se confirman solos.
- Preferencia por organización: D09 la define por socio; el perfil local es
  la unidad de identidad de operación.

## Consecuencias

- Columna `user_profiles.payout_preference` (Room v14, default POR_DEPOSITO).
- `SettlementUseCases.suggestBatchFor(actor, operationId, now)` aplica la
  preferencia; UI de lotes la usa como punto de partida editable.
