# COMPONENTS.md

## Componentes — TuCambio Design System

> **Versión:** 1.1 (ADR-034)
> **Estado:** Canónico
> **Fuente:** `app/app/src/main/kotlin/com/tucambio/app/ui/components/`

Los nombres y APIs son propios de TuCambio. La referencia externa orienta comportamiento y estructura, pero no aparece en nombres públicos de componentes.

## 1. Foundation (portados en ADR-028)

| Componente | Archivo | Responsabilidad |
|---|---|---|
| `TcPrimaryButton` | `TcButtons.kt` | Acción principal |
| `TcSecondaryButton` | `TcButtons.kt` | Acción secundaria |
| `TcTextButton` | `TcButtons.kt` | Acción de baja prominencia |
| `TcDangerButton` | `TcButtons.kt` | Acción destructiva/irreversible |
| `TcCard` | `TcCard.kt` | Superficie y agrupación |
| `TcTextField` | `TcTextField.kt` | Entrada de datos con estado de validación |
| `TcStatusChip` | `TcChips.kt` | Estado compacto |
| `TcFilterChip` | `TcChips.kt` | Filtro/acción auxiliar; **no** para selección exclusiva (ADR-046) |
| `TcContentSwitcher` | `TcTiles.kt` | Selección exclusiva corta que alterna contexto (p. ej. Compra/Venta) |
| `TcSelectableTile` | `TcTiles.kt` | Opción exclusiva de una fila (par de monedas, destino, contraparte) |
| `TcBottomNav` | `TcBottomNav.kt` | Navegación inferior, máximo 5 destinos (ADR-045) |
| `TcLoading`, `TcErrorState`, `TcConfirmationDialog` | `TcFeedback.kt` | Carga, error recuperable, confirmación crítica |
| `TcStatePanel` | `TcStatePanel.kt` | Estado vacío / informativo |
| `TcTileGrid` | `TcTileGrid.kt` | Dashboard |
| `TcOfflineBanner` | `TcOfflineBanner.kt` | Estado de conectividad |
| `TcKvRow` | `TcKvRow.kt` | Fila clave–valor (etiqueta secundaria + valor con peso medio) |
| `MoneyDisplay` | `MoneyDisplay.kt` | Montos con jerarquía tipográfica (Mono tabular) |
| `TcOperationCard` | `TcOperationCard.kt` | Tarjeta de `Operation` con `MoneyDisplay`, par y `TcStatusChip` |
| `TcMovementCard` | `TcMovementCard.kt` | Tarjeta de `Movement` con `MoneyDisplay`, tipo/rol y `TcStatusChip` |
| `tcStatusTone` | `TcStatusTone.kt` | Mapea nombre de estado de dominio a tono semántico (`TcStatusTone`) para `TcStatusChip` |
| `TcRateCard` | `TcRateCard.kt` | Tasa histórica de un par: compra/venta (Mono tabular), vigencia y chip "Vigente" |
| `TcSyncChip` | `TcSyncChip.kt` | Estado de `OutboxStatus` con `label` de dominio y tono semántico |
| `TcPage`, `TcPageHeader`, `TcSection`, `TcStack`, `TcInline` | `layout/TcLayouts.kt` | Geometría de pantalla |
| `TcComponentTokens` | `theme/TcComponentTokens.kt` | Anatomía geométrica derivada de foundation tokens |

Diferencias deliberadas respecto al origen:

- Los íconos son **`@carbon/icons` vendorizados** como `ImageVector` en `TcIcons`/`TcIconVectors` (Apache-2.0, `NOTICE-carbon-icons.txt`), regenerados por la tarea Gradle `syncCarbonIcons`. Material Icons Extended ya no es dependencia (ADR-034).
- `MoneyDisplay` usa `TcColor.TextPrimary` por defecto. El origen usaba el verde `Success`, que confunde "monto" con "éxito". El color de un importe lo decide el contexto (p. ej. diferencia de caja), no el componente.

## 1bis. Mapeo Carbon → `Tc*` (ADR-034)

| Carbon | `Tc*` |
|---|---|
| Button (primary/secondary/tertiary/danger, sm–xl) | `TcPrimaryButton`, `TcSecondaryButton`, `TcTextButton`, `TcDangerButton` |
| Icon button | `IconButton`/`Box.clickable` con `TcIcons` (48 dp) |
| Text input / password / textarea | `TcTextField` (fondo `Field`, borde inferior, foco 2 px) |
| Dropdown / select | `TcTextField` + opciones `TcFilterChip`/diálogo |
| Checkbox | `TcCheckbox` (caja cuadrada) |
| Radio / toggle | `RadioButton` / `Switch` M3 (equivalentes visuales Carbon) |
| Tabs | `TcFilterChip` / navegación por estado |
| Content switcher | `TcContentSwitcher` (selección exclusiva corta) |
| Selectable tile / radio tile | `TcSelectableTile` (borde 2 dp `interactive` + check) |
| Tile | `TcCard` (clickable) / `TcSelectableTile` (selección) |
| Tag | `TcStatusChip` (píldora) |
| Inline notification | `TcOfflineBanner`, `TcStatePanel` |
| Toast notification | `SnackbarHost` con tokens Carbon |
| Modal | `TcAlertDialog`, `TcConfirmationDialog` |
| Data table | `TcDataTable` (densa, ordenable, selección, estado vacío) |
| Progress / steps | `CircularProgressIndicator` en `TcLoading` |
| Loading / skeleton | `TcLoading` |
| Header / side nav | `TcTopBar`, `TcBottomNav` |
| Floating action button | **No existe en Carbon** — `TcPrimaryButton` con icono en el `actions` del `TcPageHeader` (ADR-046) |
| Structured list | `LazyColumn` + `Tc*Card` |
| Breadcrumb | `TcTopBar` (título de ruta) |
| Date/time picker | `TcTextField` con formato validado |

## 2. Componentes de dominio (por construir)

El origen tenía componentes acoplados a su modelo (`TransactionCard`, `ExchangeRateCard`, `ArqueoDifferenceIndicator`, `ComprobanteLightbox`). **No se copiaron**: dependen de modelos que TuCambio no tiene. Los equivalentes se construyen sobre los componentes Foundation y los modelos de `domain/model`:

| Componente objetivo | Responsabilidad | Modelo | Reemplaza |
|---|---|---|---|
| `TcEvidenceViewer` | Visualización de evidencia | `Evidence` | `EvidenceImages.kt` |
| `TcExchangeRateCard` | Tarjeta de tasa Compra/Venta con dirección, vigencia y estado | `ExchangeRate` + `CurrencyPair` | — |
| `TcTransactionCard` | Tarjeta genérica monto + `TcStatusChip` + fila secundaria | — (presentacional) | — |
| `TcTopBar` | Top bar global: título de ruta, badge de rol, campana con contador | — (presentacional) | — |

`TcExchangeRateCard`, `TcTransactionCard` y `TcTopBar` implementan los patrones visuales canónicos del dominio sobre los tokens `Tc*`.

Nota: `TcCashDifferenceIndicator` **no aplica** — TuCambio no modela arqueo físico (esperado vs. contado); `CajaClosing` es un snapshot de saldos del sistema, no una conciliación de caja registradora. Si el producto introduce esa conciliación, el componente se crea entonces.

Regla: se crean cuando una pantalla los necesita, no antes.

## 3. Mapeo desde los componentes actuales (`ui/Components.kt`)

| Actual | Objetivo | Nota |
|---|---|---|
| `SectionCard` | `TcCard` + `TcSection` | wrapper deprecado |
| `MoneyText` | `MoneyDisplay` | wrapper deprecado; conserva `—` para importe nulo |
| `StatusChip` | `TcStatusChip` | wrapper deprecado con `color` semántico; G-AUX-03: chip **informativo**, sin acción anunciada a TalkBack |
| `KvRow` | `TcKvRow` | implementado (`TcKvRow.kt`) |
| `ErrorText` | `TcTextField` (error) / `TcErrorState` | wrapper deprecado con `TcColor.Error` |
| `LoadingBox` | `TcLoading` | wrapper deprecado |

No existen wrappers heredados: toda la UI usa la API `Tc*`.

## 4. Variantes de tasa y operación

Compra y Venta son **terminología de usuario sobre una operación genérica** `monedaOrigen → monedaDestino` (especificación §4). No existe un par de monedas fijo: el par proviene de `CurrencyPair` (`ARS/BOB`, `USD/BOB`, …) y de los pares habilitados.

Los acentos `Compra*` y `Venta*` son categóricos y no equivalen a `Success`/`Error`. No se usan colores literales de banderas.

## 5. Anatomía

Un componente reutilizable define, según corresponda: contenedor, contenido principal, metadata, ícono o elemento líder, acción final, estados y variante de tamaño.

## 6. Estados

Los componentes interactivos contemplan `Default`, `Hover`, `Focus`, `Pressed`, `Selected`, `Disabled`, `Loading`, `Error`. En Android, `Hover` solo aplica con puntero. `Focus` debe ser visible para teclado, switch access y navegación asistida.

## 7. Tamaños

Los controles usan `ControlSmall` (32dp), `ControlMedium` (40dp) o `ControlLarge` (48dp). El área táctil alcanza 48dp cuando la acción es táctil.

## 8. API

Preferir parámetros semánticos (`variant`, `size`, `enabled`, `loading`) antes que booleanos de estilo (`isGreen`, `isBig`). Los colores se reciben solo como excepción; el valor por defecto viene de `TcColor`. La geometría de anatomía viene de `TcComponentTokens`.

## 9. Accesibilidad

- texto y estados legibles
- foco visible
- `contentDescription` para íconos accionables (verificado por `InteractiveIconAccessibilityTest`)
- no depender solo de color
- orden lógico de foco
- touch targets

## 10. Gobernanza

Antes de crear un componente nuevo: buscar en este inventario, revisar si una composición resuelve el caso, preferir una variante reusable y documentar el componente si lo usará más de una feature. No crear componentes con nombre de proveedor, color, versión o pantalla (`GreenButton`, `CarbonButton`, `Card2`, `ButtonNew`).

## 11. UIKit-only / reservados

Los componentes del sistema que aún no tienen consumidores de producto permanecen como **UIKit** y no se eliminan por falta de uso. No se introducen artificialmente en una pantalla sin necesidad real.
