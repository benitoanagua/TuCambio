# Foundations

La implementación separa **foundation tokens → semantic tokens → component tokens → componentes/patrones**. `TcComponentTokens` deriva la anatomía de los componentes sin crear un namespace paralelo.

TuCambio uses the `Tc*` design-system API and implements IBM Carbon natively in Compose without exposing vendor names in product APIs (ADR-034).

## Typography

- IBM Plex Sans is the productive interface family.
- IBM Plex Mono is reserved for amounts, rates, IDs and machine-readable values.
- Productive roles live in `TcType`: labels, helper text, body, compact body and heading levels.
- Screen code should consume roles instead of arbitrary `sp` values.

## Grid

- 8dp mini-unit.
- Compact: 4 columns.
- Medium: 8 columns.
- Expanded: 16 columns.
- Structural spacing derives from `TcSpacing`.
- Screen margins derive from `TcScreenMargin()`.

## Layers

Surfaces are layers, not shadows. Cards and sections use background/layer tokens first. Elevation is reserved for overlays where it communicates stacking.

## Interaction

- Interactive controls target at least 48dp touch area.
- Focus is a visible state.
- Color is never the sole state indicator.
- Disabled, loading, error and recoverable states are explicit.

## Motion

Productive motion is short and purposeful. Reduced motion disables animation-dependent communication.
