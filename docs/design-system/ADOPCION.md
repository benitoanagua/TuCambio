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
| Pantallas usando componentes `Tc*` | **Ninguna todavía**; usan Material3 + `ui/Components.kt` |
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
| **1** | Sustituir `ui/Components.kt` por `Tc*` (mapeo en `COMPONENTS.md` §3); definir la fila clave–valor; **preferencia de tema** (claro/oscuro/sistema, persistida en DataStore) y tema de ventana oscuro en `themes.xml` para evitar destello blanco al arrancar | Componentes compartidos migrados |
| **2** | `BasicScreens` (selector de perfil/PIN, Home, Más): `AlertDialog` → `TcConfirmationDialog`, `OutlinedTextField` → `TcTextField`, botones → `Tc*Button` | Entrada de la app consistente |
| **3** | **Navegación por capacidad**: filtrar la barra inferior y *Más* con `profile.can(...)`, guard de rutas protegidas (incl. deep link), centralizar labels | Cierra la brecha de `UX.md` §4 |
| **4** | `OperationScreens` y `MovementScreens`: `TcOperationCard`, `TcMovementCard`, transiciones solo si son válidas según `OperationStatus` | Núcleo operativo |
| **5** | `RateAdminScreens`, `SettlementCajaScreens`: `TcRateCard`, indicador de diferencia de caja, flujo de liquidación y lote, cierre forzado con motivo | Tasas, liquidación y caja |
| **6** | `SyncScreens` (`TcSyncChip`, acciones solo Administrador), evidencias, widget y exportación de reportes | Offline y salidas |
| **7** | Validación TalkBack en dispositivo (pendiente en `gap-analysis.md`), guard de tokens (sin `Color(0x…)` ni `dp` literales fuera de `theme/`), mover cadenas a `strings.xml` | Cierre de la adopción |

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

- **Tema oscuro por defecto** (`ThemeController.current = DARK`): hasta la Fase 1 no hay interruptor para el usuario y el tema de ventana del manifiesto sigue siendo claro (`Theme.Material.Light.NoActionBar`), por lo que puede verse un destello claro al arrancar y los íconos de la barra de estado pueden no contrastar.
- **Contraste verificado solo por construcción**: las parejas texto/fondo se eligieron con la razón WCAG, pero los tests actuales comprueban valores, no contraste. Un test de contraste automático queda para la Fase 7.
- **Marca**: `TcBrandColor` contiene placeholders heredados (ver `TOKENS.md` §Marca).
