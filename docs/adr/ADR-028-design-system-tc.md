# ADR-028 — Design system `Tc*` adoptado de Tu-Pago-App

**Estado:** Aceptada provisionalmente, pendiente de ratificación.
**Parcialmente reemplazada por ADR-034** en iconografía y estilo: los
iconos son ahora `@carbon/icons` vendorizados y la apariencia es la
implementación nativa de Carbon (esquinas rectas, sin ripple). El resto
de esta decisión (prefijo `Tc*`, docs en `docs/design-system/`,
adopción incremental) sigue vigente.

## Contexto

TuCambio no tenía sistema de diseño: `ui/` usa Material3 con `MaterialTheme {}` por defecto, un archivo de componentes (`Components.kt`, 97 líneas) y estilos locales en pantallas (~3.500 líneas). Tu-Pago-App, el repositorio de origen de la migración, tiene un design system propio (prefijo `Tp*`) inspirado en IBM Carbon, con 15 documentos canónicos, tokens, componentes base y tests de contrato. La especificación funcional de TuCambio (`especificacion/`) no define tecnología, por lo que la UI/UX no tiene hoy un lugar donde vivir.

## Decisión

1. **Copiar el design system de Tu-Pago-App renombrando `Tp*` → `Tc*`** (`TcColor`, `TcSpacing`, `TcType`, `TcTheme`, `TcPrimaryButton`…) y los paquetes a `com.tucambio.app.ui.{theme,components,layout}`. El prefijo `Tp*` no aparece en este repositorio.
2. **La documentación vive en `docs/design-system/`** (documentos de diseño) con `DESIGN.md` raíz como índice. No va en `especificacion/`, que sigue libre de tecnología. Ante contradicción, gana la especificación funcional.
3. **Se adapta al contexto de TuCambio**, no solo se renombra:
   - perfiles por **capacidad** (`Capability`, spec §39), no por rol;
   - Compra/Venta sobre **pares de monedas genéricos** (`CurrencyPair`), sin ARS↔BOB fijo; todo importe lleva moneda;
   - glosario alineado a la especificación (Operación, Movimiento, Evidencia, Liquidación, Caja, Incidencia, Sincronización);
   - **offline-first y sincronización** como parte de la UX (`UX.md` §11, ADR-018);
   - sin referencias a módulos, archivos o flujos que TuCambio no tiene (`:core`, `FeatureRegistry`, `AppModal`, `AGENTS.md`, FSM de Solicitud, Arqueo).
4. **Código portado (Fase 0):** 14 archivos de tokens/tema, layout, 9 archivos de componentes base, fuentes IBM Plex (SIL OFL 1.1) y 3 tests. `TuCambioApp` pasa de `MaterialTheme {}` a `TcTheme {}`.
5. **Íconos:** se mantiene **Material Icons Extended** (ya dependencia de TuCambio) en lugar de Lucide, para no añadir una dependencia solo por 5 íconos. Cambiarlo después es una sustitución localizada.
6. **No se portan** los componentes acoplados a un dominio externo; se construyen sobre los modelos de TuCambio.
7. **Correcciones respecto al origen:** `MoneyDisplay` usa `TextPrimary` y no `Success` por defecto; `TcTheme` construye fuentes y escala una sola vez (`remember`); el guardrail de `contentDescription` analiza paréntesis balanceados (el original aceptaba casi cualquier `Icon`); los colores de marca (`TcBrandColor`) quedan como **placeholders heredados** y no se presentan como la marca de TuCambio.
8. **Adopción incremental**: una pantalla por cambio, sin alterar reglas funcionales.

## Alternativas descartadas

- **Dejar Material3 por defecto y documentar solo principios:** no da tokens ni guardrails; cada pantalla seguiría resolviendo su geometría y sus colores.
- **Migrar todas las pantallas en el mismo cambio:** ~3.500 líneas de UI sin poder compilar ni correr tests en el entorno de análisis; riesgo alto para el gate .
- **Conservar el prefijo `Tp*`:** mezcla la identidad de dos productos y obliga a un renombrado posterior más caro.
- **Portar también los componentes de dominio:** dependen de modelos y reglas de Tu-Pago-App (solicitudes, arqueo) que TuCambio reemplazó por Operación y Cierre de caja (ADR-011).
- **Adoptar Lucide:** añade una dependencia externa (`icons-lucide-cmp`) sin necesidad inmediata.

## Consecuencias

- Toda la app hereda paleta, tipografía y formas de `TcTheme` desde ya, aunque las pantallas aún no usen componentes `Tc*`. **Cambio visible:** el tema por defecto es oscuro (`ThemeController`) y la tipografía pasa a IBM Plex.
- `+~900 KB` en el APK por las fuentes OTF.
- El tema de ventana del manifiesto debe seguir al tema de la app para evitar destellos.
- `TcBrandColor` debe reemplazarse al definir la identidad de TuCambio.
- Hay dos juegos de componentes conviviendo hasta terminar la adopción (`ui/Components.kt` y `ui/components/`).

## Validación pendiente

**No se ejecutó ningún build ni test** al preparar este cambio (el entorno de análisis no tiene Gradle ni acceso a Maven). Solo se hizo revisión estática: símbolos `Tc*` resueltos entre archivos, mismos Kotlin 2.2.20 y BOM Compose 2024.12.01 que el origen, e imports de íconos existentes en `material-icons-extended`. Antes de ratificar:

1. `cd app && ./gradlew :app:lintDebug :app:assembleDebug :app:testDebugUnitTest :app:testReleaseUnitTest` en verde (compilación + lint + tests en verde).
2. Revisión visual en dispositivo/emulador en Light y Dark (la app arranca en Dark).
3. Revisar el `lint` por recursos de fuente.
4. Decidir el tratamiento de la marca (`TOKENS.md` §Marca).
