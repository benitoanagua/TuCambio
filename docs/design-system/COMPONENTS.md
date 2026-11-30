# COMPONENTS.md

## Componentes — TuCambio Design System

> **Versión:** 1.0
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

- Los íconos usan **Material Icons Extended** (`Icons.Filled.*`), que ya es dependencia de TuCambio. El origen usaba Lucide; cambiarlo es una decisión de ADR-028, no un descuido.
- `MoneyDisplay` usa `TcColor.TextPrimary` por defecto. El origen usaba el verde `Success`, que confunde "monto" con "éxito". El color de un importe lo decide el contexto (p. ej. diferencia de caja), no el componente.

## 2. Componentes de dominio (por construir)

El origen tenía componentes acoplados a su modelo (`TransactionCard`, `ExchangeRateCard`, `ArqueoDifferenceIndicator`, `ComprobanteLightbox`). **No se copiaron**: dependen de modelos que TuCambio no tiene. Los equivalentes se construyen sobre los componentes Foundation y los modelos de `domain/model`:

| Componente objetivo | Responsabilidad | Modelo | Reemplaza |
|---|---|---|---|
| `TcEvidenceViewer` | Visualización de evidencia | `Evidence` | `EvidenceImages.kt` |
| `TcExchangeRateCard` | Tarjeta de tasa Compra/Venta con dirección, vigencia y estado | `ExchangeRate` + `CurrencyPair` | `ExchangeRateCard` (Tu-Pago-App) |
| `TcTransactionCard` | Tarjeta genérica monto + `TcStatusChip` + fila secundaria | — (presentacional) | `TransactionCard` (Tu-Pago-App) |
| `TcTopBar` | Top bar global: título de ruta, badge de rol, campana con contador | — (presentacional) | `RoleAwareTopBar`/`TpBrandTopBar` (Tu-Pago-App) |

`TcExchangeRateCard`, `TcTransactionCard` y `TcTopBar` se implementaron en la auditoría de paridad UI/UX (`docs/ui-ux-parity/`): reproducen los patrones visuales del origen sobre los tokens `Tc*`, sin acoplarse a los modelos de Tu-Pago-App.

Nota Fase 5: `TcCashDifferenceIndicator` **no aplica** — TuCambio no modela arqueo físico (esperado vs. contado); `CajaClosing` es un snapshot de saldos del sistema, no una conciliación de caja registradora. Si el producto introduce esa conciliación, el componente se crea entonces.

Regla: se crean cuando la fase correspondiente de `ADOPCION.md` los necesita, no antes.

## 3. Mapeo desde los componentes actuales (`ui/Components.kt`)

| Actual | Objetivo | Nota |
|---|---|---|
| `SectionCard` | `TcCard` + `TcSection` | wrapper deprecado |
| `MoneyText` | `MoneyDisplay` | wrapper deprecado; conserva `—` para importe nulo |
| `StatusChip` | `TcStatusChip` | wrapper deprecado con `color` semántico; G-AUX-03: chip **informativo**, sin acción anunciada a TalkBack |
| `KvRow` | `TcKvRow` | implementado en Fase 1 (`TcKvRow.kt`) |
| `ErrorText` | `TcTextField` (error) / `TcErrorState` | wrapper deprecado con `TcColor.Error` |
| `LoadingBox` | `TcLoading` | wrapper deprecado |

Los wrappers de `ui/Components.kt` están marcados `@Deprecated` y se eliminan cuando la última pantalla migre (fases 2–6 de `ADOPCION.md`).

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

Los componentes del sistema que aún no tienen consumidores de producto permanecen como **UIKit** y no se eliminan por falta de uso. Mientras las pantallas no estén migradas (ver `ADOPCION.md`), **todos** los componentes de este documento son UIKit-only. Cuando una auditoría encuentre un componente sin consumidor tras la migración, se marca aquí; no se introduce artificialmente en una pantalla.
