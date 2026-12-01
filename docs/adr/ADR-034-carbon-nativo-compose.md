# ADR-034 — Implementación nativa de IBM Carbon en Compose

**Estado:** Aceptada.
**Parcialmente reemplaza:** ADR-028 (iconografía y estilo; el resto de
ADR-028 — adopción incremental del sistema `Tc*`, documentación en
`docs/design-system/`, prefijo `Tc*` — sigue vigente).
**Enmendado por:** ADR-045 (barra inferior ≤5 destinos),
ADR-046 (`TcFloatingActionButton` eliminado — Carbon no define FAB;
selección exclusiva con `TcContentSwitcher`/`TcSelectableTile`).

## Contexto

ADR-028 adoptó un design system propio `Tc*` "inspirado" en Carbon pero
construido sobre Material 3 y Material Icons Extended. La misión de
producto exige ahora una UI **fiel** a IBM Carbon Design System: iconos
Carbon, esquinas rectas, componentes y estados Carbon, sin ripple, sin
elevación tonal. No existe librería oficial de Carbon para Compose, así
que la especificación debe implementarse de forma nativa.

## Decisión

1. **Carbon se implementa nativamente en Compose.** TuCambio mantiene el
   prefijo `Tc*` y no expone nombres de proveedor en sus APIs
   (`TcIcons.Add`, no `CarbonIcons.Add`; `TcShapes`, no `CarbonShapes`).
   La dependencia `material-icons-extended` se eliminó por completo.

2. **Iconos: `@carbon/icons` vendorizado como fuente Kotlin curada.**
   La tarea Gradle `syncCarbonIcons` (build-logic, Kotlin) descarga el
   tarball de `@carbon/icons@11.91.0` desde registry.npmjs.org, verifica
   el checksum sha512 fijado en la tarea, extrae los SVG del subconjunto
   curado (46 iconos: todos los que la app usa más los que piden los
   componentes) y regenera
   `app/src/main/kotlin/com/tucambio/app/ui/theme/TcIconVectors.kt` como
   `ImageVector` de Compose. El archivo generado es fuente versionada
   (reproducible: regenerar produce el mismo archivo); la licencia
   Apache-2.0 queda en `app/NOTICE-carbon-icons.txt`.

3. **Geometría recta.** `TcRadii` queda en 0 dp en todo el sistema —
   botones, inputs, tiles, modales, dropdowns, cards y navegación. La
   única excepción es la píldora de los tags (`TcShapes.Tag`,
   `TagPill`, `ButtonPill`).

4. **Sin ripple ni elevación tonal.** `TcTheme` provee un
   `IndicationNodeFactory` vacío como `LocalIndication` (Carbon usa
   capas de estado, no ondas). Botones y cards van con elevación 0; los
   overlays son el único mecanismo de separación (scrim en modales).

5. **Componentes `Tc*` con anatomía Carbon.** Catálogo implementado o
   ajustado: `TcTopBar` (header de 48 dp con borde inferior),
   `TcBottomNav` (side-nav equivalente móvil: items icono+etiqueta,
   indicador de 3 dp), `TcAlertDialog` (modal layer-01, esquinas
   rectas, footer de acciones), `TcCheckbox` (caja cuadrada 16/24 dp),
   `TcFloatingActionButton` *(retirado en ADR-046: Carbon no define
   FAB; las acciones primarias de lista viven en el encabezado)*,
   chips/tag píldora, botón primario/secundario/
   terciario/peligro. Radio y Switch se conservan de M3 por ser
   circular/píldora, visualmente equivalentes a los controles Carbon.

6. **Material 3 solo como infraestructura invisible.** `Scaffold`,
   `Text`, `Icon`, `SnackbarHost`, `TextField` interno de `TcTextField`,
   `Button`/`OutlinedButton`/`TextButton` internos de `TcButtons` y
   `Card` interno de `TcCard` se mantienen porque ningún aspecto visible
   de Material 3 se filtra: colores, formas, elevación y ripple están
   anulados o redefinidos por tokens `Tc*`/`LocalIndication`.

7. **Regresión en JVM.** `CarbonRulesTest` falla si: hay imports de
   `androidx.compose.material.icons`; hay `RoundedCornerShape`,
   `CircleShape`, `ElevatedCard` o elevación de card fuera de
   `ui/theme`; hay literales `Color(0x…)`, `N.dp` o `N.sp` fuera de
   `ui/theme`; o un `Icon` no declara `contentDescription`. Los tokens
   garantizan targets táctiles ≥ 48 dp y el contraste WCAG se sigue
   verificando en `TcColorContrastTest`.

## Alternativas descartadas

- **Librería oficial de Carbon para Compose:** no existe; mantener M3
  "inspirado" no cumple el requisito de fidelidad.
- **Copiar SVG como assets y `painterResource`:** multiplica recursos y
  complica el tint; `ImageVector` generado permite `Modifier.size` con
  la escala Carbon (16/20/24/32) sin assets binarios.
- **Descargar iconos en cada build:** acopla el build a la red y hace
  el resultado no reproducible; el sync es explícito y versionado.
- **Reescribir ADR-028:** se marca como parcialmente reemplazado para
  conservar el historial de la decisión original.

## Consecuencias

- Cero dependencia de Material Icons; `repoHygiene` deja de fallar por
  ese motivo.
- Todo el sistema de formas pasa a recto; la única excepción visible es
  la píldora de tags.
- Subir de versión de `@carbon/icons` exige actualizar
  `CARBON_ICONS_VERSION` + `CARBON_ICONS_INTEGRITY` en
  `SyncCarbonIconsTask` y regenerar `TcIconVectors.kt`.
- Los componentes que quedan de M3 por dentro (`Button`, `TextField`,
  `Card`) pueden migrarse a implementación propia en un cambio futuro
  sin cambiar la API `Tc*`.
- `DESIGN.md` y `docs/design-system/*` pasan de "influencia" a
  "implementación" de Carbon.
