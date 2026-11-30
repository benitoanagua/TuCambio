# ADOPCION.md

## Plan de adopción del Design System — TuCambio

> **Versión:** 1.0
> **Estado:** Vigente — decisión registrada en `docs/migration/ADR-028-design-system-tc.md`
> **Alcance:** migrar las pantallas existentes de `ui/screens/` a la API `Tc*` sin cambiar reglas funcionales.

## 1. Punto de partida

| Qué | Estado |
|---|---|
| Tokens, tema, fuentes, layout y componentes base `Tc*` | **Incorporados** (Fase 0) |
| `TcTheme` envolviendo la app (`TuCambioApp`) | **Conectado**: toda la app ya hereda paleta, tipografía y formas vía `MaterialTheme` |
| Pantallas usando componentes `Tc*` | **Ninguna todavía**; usan Material3 + wrappers deprecados de `ui/Components.kt` |
| Preferencia de tema | **Implementada** (Fase 1): `ThemePreferenceStore` (DataStore), opción en *Más* para todos los perfiles, `TcTheme(themeMode)` |
| Tema de ventana | **Implementado** (Fase 1): `Theme.TuCambio` con `windowBackground` claro/oscuro (`values-night`), sin destello blanco en arranque oscuro |
| Guardrails | `DesignSystemTokensTest`, `CarbonFoundationContractTest`, `InteractiveIconAccessibilityTest` |

### Evidencia del gate (Fase 0, 2026-11-30)

Ejecutado sobre `feat/design-system-tc` tras `git apply` del patch:

- `./gradlew :app:assembleDebug` — **BUILD SUCCESSFUL**
- `./gradlew :app:lintDebug` — **BUILD SUCCESSFUL** (sin errores)
- `./gradlew :app:testDebugUnitTest` — **232 tests, 0 fallos**
- `./gradlew :app:testReleaseUnitTest` — **232 tests, 0 fallos**

No se requirieron correcciones: recursos `R.font.*`, imports de íconos, APIs de Compose/BOM 2024.12.01 y los tests guardrail compilaron y pasaron sin cambios. La línea base previa al patch no se midió porque el árbol ya contenía la Fase 0 en el commit `9f356fb`.

Tamaño de lo que falta migrar (líneas de `ui/screens/`): `RateAdminScreens` 1145 · `SettlementCajaScreens` 986 · `OperationScreens` 609 · `MovementScreens` 498 · `BasicScreens` 275 · `SyncScreens` 272 · `ui/Components.kt` 97.

## 2. Reglas de la migración

1. **Una pantalla por PR**, sin mezclar cambios funcionales. El comportamiento (casos de uso, permisos, estados) no cambia.
2. Los tests existentes (`FlowTest`, etc.) deben seguir en verde sin debilitar assertions.
3. Cada PR cumple el checklist de `UI_UX_STANDARDIZATION.md` §14.
4. Se crea un componente de dominio solo cuando la fase lo necesita (`COMPONENTS.md` §2).
5. Cada fase cierra con `:app:lintDebug`, `:app:assembleDebug` y `:app:testDebugUnitTest` (gate de `docs/migration/TEST-GATE.md`).

## 3. Fases

| Fase | Contenido | Entregable |
|---|---|---|
| **0** (hecha) | Tokens, tema, fuentes, layout, componentes base, tests y `TcTheme` conectado | ADR-028 |
| **1** (hecha) | Sustituir `ui/Components.kt` por `Tc*` (mapeo en `COMPONENTS.md` §3); definir la fila clave–valor; **preferencia de tema** (claro/oscuro/sistema, persistida en DataStore) y tema de ventana oscuro en `themes.xml` para evitar destello blanco al arrancar | Componentes compartidos migrados |
| **2** (hecha) | `BasicScreens` (selector de perfil/PIN, Home, Más): `AlertDialog` → `TcConfirmationDialog`, `OutlinedTextField` → `TcTextField`, botones → `Tc*Button` | Entrada de la app consistente |
| **3** (hecha) | **Navegación por capacidad**: filtrar la barra inferior y *Más* con `profile.can(...)`, guard de rutas protegidas (incl. deep link), centralizar labels | Cierra la brecha de `UX.md` §4 |
| **4** (hecha) | `OperationScreens` y `MovementScreens`: `TcOperationCard`, `TcMovementCard`, transiciones solo si son válidas según `OperationStatus` | Núcleo operativo |
| **5** (hecha) | `RateAdminScreens`, `SettlementCajaScreens`: `TcRateCard`, flujo de liquidación y lote, cierre forzado con motivo como acción destructiva (`TcDangerButton`, ADR-011). El indicador de diferencia de caja no aplica: no hay arqueo físico en el dominio (ver `COMPONENTS.md` §2) | Tasas, liquidación y caja |
| **6** (hecha) | `SyncScreens` (`TcSyncChip`, acciones solo Administrador, descarte con `TcDangerButton` + motivo obligatorio auditado, ADR-018), evidencias y reportes (ya migrados en Fase 5), widget con colores `Dark*` como excepción documentada | Offline y salidas |
| **7** (hecha) | Guard de tokens (`DesignTokenGuardTest`), contraste WCAG automático (`TcColorContrastTest`), cadenas fijas a `strings.xml` (~320 recursos; las composiciones interpoladas con datos quedan como literales documentados), checklist TalkBack en `ACCESSIBILITY.md` §15 — **validación en dispositivo sigue pendiente** (`gap-analysis.md` G-AUX-03) | Cierre de la adopción |

## 4. Criterio de "pantalla migrada"

- [ ] Compone `TcPage → TcPageHeader → TcSection`.
- [ ] Sin `Color(0x…)`, `dp`/`sp` ni `ms` literales (salvo tests).
- [ ] Una acción primaria por contexto; destructivas con `TcDangerButton`.
- [ ] Importes con `MoneyDisplay` y código de moneda.
- [ ] Estados vacío / carga / error con `TcStatePanel` / `TcLoading` / `TcErrorState`.
- [ ] Acciones filtradas por capacidad, ocultas (no deshabilitadas).
- [ ] `contentDescription` en íconos accionables.
- [ ] Funciona sin conexión y comunica la sincronización (`UX.md` §11).
- [ ] Light y Dark revisados.

## 5. Riesgos conocidos

- **Tema de ventana según el sistema, no según la preferencia de la app**: `windowBackground` se resuelve por `values-night` (configuración del dispositivo). Si el usuario fuerza LIGHT en un sistema oscuro (o viceversa), puede verse un destello del color del sistema durante el primer frame; Compose corrige al instante. Límite aceptado de Android sin splash screen custom.
- **Contraste verificado por test**: `TcColorContrastTest` calcula la razón WCAG de las parejas texto/fondo en Light y Dark (≥ 4.5:1 texto, ≥ 3:1 bordes/controles). La validación TalkBack en dispositivo sigue pendiente (checklist en `ACCESSIBILITY.md` §15).
- **Marca**: `TcBrandColor` contiene placeholders heredados (ver `TOKENS.md` §Marca).
