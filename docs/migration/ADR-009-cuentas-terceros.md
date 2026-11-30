# ADR-009 — Cuentas de terceros con autorización por operación (D08)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

G-CTA-05: el origen permitía registrar cuentas de terceros (p. ej. pagar a una
cuenta bancaria de un familiar del socio). D08 decide: permitidas solo con
autorización explícita **por operación** — declaración del titular + aprobación
de OPERACIONES — auditada y visible en la tarjeta de la operación.

## Decisión

1. `Destination.thirdParty = true` marca un canal cuya cuenta pertenece a un
   tercero (no al titular de la operación ni a la casa). La casa sigue pudiendo
   usarlo como destino de pago institucional.
2. Una operación solo puede liquidar a un destino `thirdParty` si registra una
   `ThirdPartyAuthorization` propia:
   - **Declaración:** el titular (`ownerId`) declara que la cuenta es de un
     tercero (`declareThirdPartyDestination`), con `declaredBy/At` y motivo.
   - **Aprobación:** un actor con `VERIFICAR` (OPERACIONES/ADMIN) aprueba o
     rechaza (`approveThirdPartyDestination`), con `approvedBy/At` o
     `rejectedReason`.
3. La autorización es **por operación y por destino**: cambiar de destino
   tercero invalida la autorización previa y exige nueva declaración+aprobación.
4. Todo queda auditado (`THIRD_PARTY_DECLARED`, `THIRD_PARTY_APPROVED`,
   `THIRD_PARTY_REJECTED`, `THIRD_PARTY_AUTH_INVALIDATED`) y anotado en el
   hilo de notas de la operación; la tarjeta muestra el estado de la
   autorización.
5. `usablePayoutDestination` rechaza destinos `thirdParty` sin autorización
   vigente — fail-closed.

## Alternativas descartadas

- Verificación documental previa del tercero (KYC): fuera de alcance offline;
  la declaración+aprobación humana es el control mínimo ratificado.
- Autorización por cuenta reutilizable entre operaciones: D08 exige "por
  operación"; reutilizar debilitaría el control.
- Permitirlo sin aprobación: contradice D08.

## Consecuencias

- Columnas `operations.third_party_*` y `destinations.third_party` (Room v14).
- Casos de uso en `OperationUseCases`; UI: flag en alta de destino, acciones
  en la tarjeta de operación y estado visible.
- Tests: negativo (liquidar a tercero sin autorización), declaración→aprobación
  →liquidación OK, cambio de destino invalida, no-titular no puede declarar.
