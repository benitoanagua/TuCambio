# ADR-038 — Cuenta corriente por contraparte y límite de crédito

## Contexto

Tu-Pago-App tenía `Socio.limiteCredito`, un servicio de cuenta corriente
y una alerta `limiteCreditoExcedido`. TuCambio ya deriva la cuenta
corriente informativa (`CounterpartySummary`: entradas/salidas/pending por
contraparte y moneda, spec G-CAJ-04/ADR-007) pero no tenía tope de
crédito ni alerta. La especificación es silenciosa sobre límites de
crédito (P07/P08 cubren límites por operación/canal, no por contraparte).

## Decisión

1. **Cuenta corriente**: se mantiene el modelo existente — saldos
   derivados solo de movimientos, nunca editables. No se añade una cuenta
   corriente "real" porque TuCambio no custodia fondos.
2. **Límite de crédito**: nueva tabla `counterparty_credit_limits`
   (contraparte × moneda → monto, `updatedBy/At`), configurable solo por
   `ADMINISTRAR` vía `CounterpartyUseCases.setCreditLimit`; `null` elimina
   el límite. Migración Room 18→19.
3. **Exposición**: saldo "en contra" = `confirmedOut − confirmedIn` por
   contraparte y moneda (positivo = la contraparte nos debe). La alerta
   aplica a cualquier contraparte con límite configurado (el admin decide
   para quién; típicamente SOCIO).
4. **Alerta**: `CreditLimitGuard.checkAfterConfirm` corre tras cada
   movimiento CONFIRMADO con `counterpartyId`. Si la exposición supera el
   límite crea UNA incidencia abierta `LIMITE_CREDITO_EXCEDIDO`
   (entityType `Counterparty`) + notificación. Es informativa: nunca
   bloquea ni revierte el hecho externo.
5. La UI admin muestra límites por moneda y permite editarlos; el resumen
   de cuenta corriente ya existente muestra el saldo.

## Alternativas descartadas

- **Bloquear el movimiento al exceder el límite**: el movimiento es un
  hecho externo verificado; la política del origen era alertar, no
  impedir (la casa decide caso a caso vía incidencia).
- **Límite único por contraparte** (sin moneda): TuCambio es
  multimoneda; mezclar monedas en un solo tope sería incorrecto.
- **Sincronizar límites al backend**: las contrapartes son clasificación
  local (ADR-007); la alerta es operativa local. Si se requiere límite
  compartido entre dispositivos, se abre ADR nuevo.

## Consecuencias

- Nueva incidencia `LIMITE_CREDITO_EXCEDIDO` y eventos de auditoría
  `CREDIT_LIMIT_SET/REMOVED`.
- La exposición solo considera movimientos CONFIRMADO; DECLARADO/
  EN_VERIFICACION no cuentan (consistente con el resto del modelo).
- Spec 10-incidencias documenta el nuevo tipo.
