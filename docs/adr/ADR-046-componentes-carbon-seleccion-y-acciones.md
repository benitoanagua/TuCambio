# ADR-046 — Componentes Carbon para selección y acciones primarias

## Contexto

La revisión de fidelidad Carbon detectó tres desviaciones: tiles de KPI
del Inicio con fondos saturados (amarillo/verde), selecciones exclusivas
cortas resueltas con chips o `RadioButton` de Material, y un
`TcFloatingActionButton` que no existe en Carbon.

## Decisión

1. **KPI tiles neutros**: `MetricTile` usa fondo `layer-01`
   (`SuperficieSecundaria`) con borde sutil y número en heading. Si hace
   falta señal de estado, una franja de soporte de 4 dp
   (`TcComponentTokens.MetricTile.AccentStrip`) en el borde izquierdo —
   nunca fondo saturado. `TcAccent` y `TcElevationColors` se eliminan del
   tema para impedir la regresión.
2. **`TcContentSwitcher`** (`ui/components/TcTiles.kt`): control
   segmentado Carbon para selecciones exclusivas cortas que alternan
   contexto (Compra/Venta en nueva operación, Ingreso/Egreso y rol
   Origen/Destino en movimientos). Opción activa: borde inferior 2 dp
   `interactive` + texto `text-primary`.
3. **`TcSelectableTile`**: tile seleccionable de una fila completa con
   estado seleccionado Carbon (borde 2 dp `interactive` + checkmark en
   `on-color`). Sustituye al `RadioButton` en par de monedas, monedas de
   movimiento, destino de pago y contraparte. Los `RadioButton`/`Switch`
   de M3 que quedan en formularios administrativos de listas largas se
   conservan: son equivalentes visuales de Carbon (radio circular) y no
   filtran aspecto Material visible.
4. **Sin FAB**: Carbon no define floating action button. "Nueva
   operación" y "Registrar movimiento" pasan a `TcPrimaryButton` con
   icono en el slot `actions` del `TcPageHeader` de cada lista.
   `TcFloatingActionButton` se elimina.

## Alternativas descartadas

- **Tile con `Tag` semántico en vez de franja**: la franja de 4 dp es el
  patrón Carbon de "support color strip" en tiles y no añade ruido
  tipográfico; el Tag queda para estados categóricos del propio dato.
- **Mantener chips con estilo Carbon**: los chipsfiltran acciones
  auxiliares/filtros, no selecciones que cambian el modelo del formulario;
  el Content Switcher y el selectable tile expresan la exclusividad.
- **Botón en barra inferior de la pantalla**: el encabezado ya es el
  lugar Carbon de acciones primarias de página (header con actions).

## Consecuencias

- Fondos saturados imposibles por construcción: `TcAccent` ya no existe
  y `CarbonRulesTest` prohibe fondos fuera de los roles `layer-*`/`field`.
- Los E2E que hacían tap en chips de tipo/dirección ahora encuentran el
  Content Switcher (mismo texto, rol `Tab`); las aserciones por texto se
  conservan.
