# TOKENS.md

## Design Tokens — TuCambio Design System

> **Versión:** 1.0  
> **Estado:** Canónico  
> **Fuente:** `app/app/src/main/kotlin/com/tucambio/app/ui/theme/`  
> **Referencia visual:** IBM Carbon Design System, adaptada a Jetpack Compose. La identidad de marca de TuCambio está **pendiente** (ver §Marca).

Este archivo es la fuente de verdad de los valores visuales. Las pantallas no deben inventar colores, tamaños, radios, espaciados, duraciones ni breakpoints.

## 1. Jerarquía

```text
paleta por tema
    ↓
foundation tokens
    ↓
semantic tokens (`TcColor`)
    ↓
component tokens (`TcComponentTokens`)
    ↓
componentes reutilizables
    ↓
pantallas y patrones de producto
```

Los nombres públicos son propios de TuCambio. No se crean componentes ni patrones con prefijos o nombres de proveedor.

## 2. Color

Light usa el tema White y Dark usa el tema G100 como referencia de roles de superficie, texto, borde e interacción.

La paleta de acción y soporte sigue los roles de Carbon. Las únicas excepciones deliberadas son `BrandGreen` y `BrandBlue`, reservadas para identidad de marca (**placeholders heredados**, ver §Marca).

### Roles principales

| Token | Light | Dark | Uso |
|---|---|---|---|
| `PrimaryAction` | Blue 60 `#0F62FE` | Blue 50 `#4589FF` | Acción principal, enlaces, foco relacionado |
| `FondoBase` | `#FFFFFF` | `#161616` | Canvas |
| `SuperficiePrimaria` | `#F4F4F4` | `#262626` | Layer 01 |
| `SuperficieSecundaria` | `#E0E0E0` | `#393939` | Layer 02 |
| `SuperficieElevada` | `#E0E0E0` | `#525252` | Contextos de máxima elevación |
| `TextPrimary` | `#161616` | `#F4F4F4` | Texto principal |
| `TextSecondary` | `#525252` | `#C6C6C6` | Texto secundario |
| `BorderSubtle` | `#E0E0E0` | `#393939` | Separación |
| `BorderMedium` | `#6F6F6F` | `#6F6F6F` | Borde funcional |
| `Error` | `#DA1E28` | `#FA4D56` | Error |
| `Success` | `#198038` | `#42BE65` | Éxito |
| `Warning` | `#F1C21B` | `#F1C21B` | Advertencia |
| `Info` | `#0043CE` | `#4589FF` | Información |
| `CompraContainer` | `#D0E2FF` | `#001D6C` | Superficie categórica Compra |
| `OnCompraContainer` | `#002D9C` | `#D0E2FF` | Texto/icono sobre Compra |
| `CompraAccent` | `#0F62FE` | `#4589FF` | Borde/acento Compra |
| `VentaContainer` | `#A7F0BA` | `#022D0D` | Superficie categórica Venta |
| `OnVentaContainer` | `#044317` | `#A7F0BA` | Texto/icono sobre Venta |
| `VentaAccent` | `#0E6027` | `#42BE65` | Borde/acento Venta |

### Identidad

`BrandGreen` y `BrandBlue` no se utilizan para estados semánticos. Se reservan para logo, identidad y superficies donde la marca sea explícitamente parte del contenido.

## 3. Spacing y grid

La unidad mínima es 2dp; el ritmo principal se construye sobre múltiplos de 2, 4 y 8.

| Token | dp |
|---|---:|
| `Space01` | 2 |
| `Space02` | 4 |
| `Space03` | 8 |
| `Space04` | 12 |
| `Space05` | 16 |
| `Space06` | 24 |
| `Space07` | 32 |
| `Space08` | 40 |
| `Space09` | 48 |
| `Space10` | 64 |
| `Space11` | 80 |
| `Space12` | 96 |
| `Space13` | 128 |

Alias históricos (`XXS`, `MD`, `Space7`, etc.) permanecen para compatibilidad; código nuevo debe preferir `SpaceNN`.

`TcGrid` concentra los breakpoints y reglas de layout:

| Breakpoint | Ancho | Columnas |
|---|---:|---:|
| Small | 320+ | 4 |
| Medium | 672+ | 8 |
| Large | 1056+ | 16 |
| XLarge | 1312+ | 16 |
| Max | 1584+ | 16 |

Padding estándar: 16dp. Gutter amplio: 32dp. Gutter estrecho: 16dp.

## 4. Controles y touch targets

| Token | dp |
|---|---:|
| `ControlSmall` | 32 |
| `ControlMedium` | 40 |
| `ControlLarge` | 48 |
| `TouchTarget` | 48 |

Un control puede ser visualmente pequeño, pero su área interactiva no debe ser inferior a 48×48dp cuando sea una acción táctil.

## 5. Radios

La geometría evita el exceso de redondeo:

| Token | dp |
|---|---:|
| `None` | 0 |
| `XS` | 2 |
| `SM` | 4 |
| `MD` | 8 |
| `TagPill` / `ButtonPill` | cápsula |

Los alias existentes (`Input`, `Button`, `Card`, etc.) se conservan para no romper la UI actual.

## 6. Bordes y elevación

Los componentes deben preferir capas y bordes antes que sombras decorativas. `TcElevation.Tonal0` es la elevación base.

- `BorderThin`: 1dp
- `BorderFocus`: 2dp
- `StrongWidth`: 2dp

La diferencia entre superficies se obtiene principalmente con `TcColor` y sus roles de layer.

## 7. Tipografía

La implementación utiliza **IBM Plex Sans / IBM Plex Mono** cargados desde recursos locales de Android. Los tamaños, pesos, alturas de línea y roles siguen la lógica Productive Typography de Carbon, adaptada a TuCambio.

`TcType` expone roles adicionales para uso explícito:

- `Body01`
- `BodyCompact01`
- `Body02`
- `Label01`
- `HelperText01`
- `HeadingCompact01`
- `HeadingCompact02`
- `Heading02`
- `Code01`

Los importes usan `TcTypography.Money*` con fuente monoespaciada y cifras tabulares.

## 8. Component tokens

`TcComponentTokens` deriva la geometría de componentes desde los foundation tokens. No introduce una segunda arquitectura ni nombres de proveedor.

- `Button`: altura mínima, padding horizontal e indicador de carga.
- `Card`: padding, borde y shape.
- `StatusChip`: altura mínima, padding e iconografía.
- `Field`: altura, padding y grosor de foco.
- `Divider`: grosor hairline.

Los componentes base deben consumir estos tokens cuando exista una regla específica de anatomía; las pantallas no deben definir estas dimensiones por cuenta propia.

`TcComponentTokens.Modal` define el ancho máximo de 640dp, margen horizontal y padding compartidos por los diálogos estándar (`TcConfirmationDialog`). `TcComponentTokens.TileGrid` define el gutter de sus filas.

## 9. Motion

`TcMotion` concentra curvas y duraciones. No se permiten easings con rebote u overshoot.

- `Standard`: cambios de estado y microinteracciones
- `Entrance`: entrada
- `Exit`: salida
- `Expressive`: momentos excepcionales
- `DURATION_MICRO`: feedback inmediato
- `DURATION_BASE`: cambio de estado
- `DURATION_LAYOUT`: transición estructural

## 10. Reglas

### MUST
- Consumir tokens `Tc*`.
- Mantener Light/Dark sin duplicar APIs.
- Usar `TcGrid` para responsive.
- Usar roles semánticos en lugar de colores literales.
- Usar `Compra*` / `Venta*` solo para categoría de operación, nunca como sustituto de estados.
- No usar colores de banderas nacionales literalmente para representar operaciones.
- Mantener estados `default`, `hover`, `focus`, `pressed`, `disabled`, `loading`, `error` donde correspondan.

### MUST NOT
- Hex/DP/MS literales en componentes o pantallas salvo fixtures/tests.
- Crear un token para un solo caso sin justificarlo.
- Usar `BrandGreen` como success.
- Usar `BrandBlue` como texto estructural.
- Crear nombres ligados a un proveedor de diseño.

## Productive foundation contract

The canonical runtime tokens are exposed by `TcSpacing`, `TcGrid`, `TcType`, `TcMotion`, `TcRadii`, `TcBorders` and `TcColor`. IBM Plex is loaded by `TcTheme` from local Android resources. New UI must not introduce raw colors, arbitrary typography sizes, one-off breakpoints or decorative elevation when a token exists.

## Marca (pendiente)

`BrandGreen` y `BrandBlue` (`TcBrandColor`) se copiaron del isotipo de Tu-Pago-App como **placeholders** para conservar la API. TuCambio aún no define su identidad visual, por lo que:

- no deben usarse en pantallas nuevas;
- no representan la marca de TuCambio;
- al definir la identidad se reemplazan sus valores (o se eliminan) en `TcColor.kt` y se actualiza esta sección mediante ADR.

Mientras tanto, la acción primaria sigue siendo el azul de Carbon (`TcColor.PrimaryAction`), no la marca.
