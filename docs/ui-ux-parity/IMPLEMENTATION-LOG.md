# IMPLEMENTATION-LOG — Paridad UI/UX Tu-Pago-App → TuCambio

Registro de cambios realizados en la auditoría de paridad. Estados de gaps en `GAP-ANALYSIS.md`.

## Auditoría del design system (Fase 2)

- Comparación `Tc*` vs `Tp*` (prefijo renombrado): los componentes base son fieles; únicas diferencias deliberadas: íconos Lucide→Material (sin dependencia `composables-icons`) y strings vía `stringResource`.
- Sin correcciones necesarias en componentes centrales en esta iteración.

## Componentes nuevos

| Componente | Archivo | Origen Tu-Pago | Notas |
|---|---|---|---|
| `TcExchangeRateCard` + `TcRateDirection` | `ui/components/TcExchangeRateCard.kt` | `ExchangeRateCard` | Compra/Venta con contenedores de categoría (`CompraContainer`/`VentaContainer`), dirección del par, `MoneyDisplay`, subtítulo de vigencia, `trailing`/`publishedBy`/`statusText` opcionales |
| `TcTransactionCard` | `ui/components/TcTransactionCard.kt` | `TransactionCard` | Genérica: importe + moneda, `TcStatusChip`, metadata y fila secundaria con divisor. Las entidades de dominio siguen usando `TcOperationCard`/`TcMovementCard` |
| `TcTopBar` | `ui/components/TcTopBar.kt` | `RoleAwareTopBar`/`TpBrandTopBar` | Título por ruta, badge de rol, campana con `Badge` de no leídas |

## `AppViewModel`

- `currentRatesByPair()`: tasa vigente (`rateAt(pair, now)`) por par habilitado, para las tarjetas de Home.

## Pantallas

- **Home** (`ui/screens/HomeScreens.kt`, nuevo): reemplaza la Home genérica de `BasicScreens.kt` por homes por rol — `HomeSocio` (tasas vigentes Compra/Venta, accesos rápidos, operaciones recientes, CTA registrar, saldos), `HomeOperaciones` (pendientes de verificación, recientes, accesos), `HomeTasas` (tasas + gestión), `HomeAdmin` (métricas, pendientes, actividad, accesos de administración). Acciones filtradas por `profile.can(...)`. `TuCambioApp` actualiza la llamada; `BasicScreens.kt` ya no contiene Home.
- **Chrome** (`TuCambioApp.kt`): `Scaffold` con `topBar = TcTopBar(...)`; título resuelto desde `NavGraph.labels` (rutas `operation/*` → "Operaciones"); campana navega a `notifications`.

## Strings

- Nuevos recursos: `hola_nombre`, `sin_tasa_vigente`, `vigente_desde_hasta`, `vigencia_abierta`, `mis_operaciones_recientes`, `sin_operaciones_recientes`, `por_verificar`, `pendientes`, `pendientes_de_verificacion`, `sin_pendientes`, `ir_a_operaciones`, `gestionar_tasas`, `finalizadas`.

## Fixes de compilación durante la iteración

- `@param:StringRes` en `NavItem.label` (warning KT-73255).
- `Icons.Filled.TrendingUp` deprecado → `Icons.Filled.DateRange` en el CTA de tasas (`Icons.AutoMirrored.Filled.TrendingUp` no resuelve en la versión de icons del proyecto).
- `Locale("es")` deprecado → `Locale.forLanguageTag("es")`.

## Pendiente en esta iteración

- `AdvancedOptionsSheet` (menú perfil/ajustes desde top bar) — G-P0-01 sigue IN_PROGRESS.
- Integrar `TcExchangeRateCard` en `RatesScreen` (G-P1-01), pull-to-refresh (G-P1-05), empty states con icono (G-P1-06).
- Validación visual en dispositivo/emulador: pendiente (ver `VISUAL-VALIDATION.md`).
