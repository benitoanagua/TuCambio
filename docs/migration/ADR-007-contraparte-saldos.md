# ADR-007 — Contraparte: jerarquía y saldos informativos (D02 residual)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

La decisión D02 cubrió la organización/tenant (ADR-006) pero dejó abierta la
"contraparte" comercial: el sistema de origen modela casa → sucursal → socio
(`Socio.limiteCredito`, `CuentaCorrienteService`, `MovimientoCuenta`). Los gaps
G-CAJ-01 (saldo por contraparte), G-CAJ-04 (entradas/salidas/pendiente por
contraparte) y G-MON-06 dependen de esta definición, al igual que PR-19/PR-20.

## Decisión

1. **Jerarquía:** Organización → Sucursal → Contraparte. La organización ya
   existe (ADR-006). `Counterparty` modela sucursales, casas y socios con
   `parentId` (sucursal bajo la organización; casa/socio bajo una sucursal o
   directamente bajo la organización). `kind ∈ {SUCURSAL, CASA, SOCIO}`.
2. **Saldos derivados, nunca editables.** El saldo por contraparte y moneda se
   calcula siempre desde los movimientos CONFIRMADOS (INGRESO − EGRESO) y los
   ajustes contables asociados; no existe entidad de saldo editable. Se
   presenta como "a favor / en contra", informativo.
3. **Sin custodia.** TuCambio no custodia fondos ni lleva cuenta corriente
   exigible: los saldos son una vista contable para conciliación y límites
   informativos futuros. No se implementan límites de crédito en esta iteración
   (G-MON-06 queda diferido: las tasas especiales por socio/casa requieren
   P10/P11).
4. **Vínculo con movimientos.** `Movement.counterpartyId` (opcional) enlaza el
   hecho con la contraparte; `counterpartyName` (texto libre, G-MOV-03)
   se conserva para casos sin catálogo.

## Alternativas descartadas

- Saldo editable por contraparte: viola la trazabilidad append-only (INV05).
- Cuenta corriente con límites de crédito: es custodia implícita y política
  P07/P08 sin ratificar; se difiere.
- Reutilizar `UserProfile` como socio: el perfil es identidad de dispositivo,
  no contraparte comercial.

## Consecuencias

- Nueva tabla `counterparties` + columna `movements.counterparty_id` (Room v14).
- `CajaUseCases.counterpartySummary()` expone entradas/salidas/pendiente y
  saldo informativo por contraparte y moneda (PR-19/PR-20).
- UI mínima: gestión de contrapartes en administración y sección en Caja.
