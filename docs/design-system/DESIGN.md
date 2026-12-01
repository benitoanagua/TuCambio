# DESIGN.md

## Arquitectura Visual — TuCambio Design System

> **Versión:** 1.0  
> **Estado:** Canónico  
> **Referencia:** IBM Carbon Design System, **implementada de forma nativa** en Compose para TuCambio (plataforma de cambio multimoneda, offline-first) según ADR-034; Material 3 solo como infraestructura interna.

## 1. Propósito

Crear una interfaz densa pero clara para operaciones financieras repetitivas: operaciones de compra/venta, verificación de movimientos y evidencias, publicación de tasas, liquidaciones, cierre de caja e incidencias, incluso sin conexión.

## 2. Principios

1. **Grid first:** layouts alineados a `TcGrid`.
2. **Token first:** valores visuales desde `Tc*`.
3. **Content first:** la jerarquía parte del objetivo del usuario.
4. **Una acción primaria:** una pantalla no debe competir consigo misma.
5. **Capas claras:** background, layer y contenido deben distinguirse por roles.
6. **Estado visible:** loading, success, warning y error deben ser explícitos.
7. **Densidad controlada:** usar la escala productiva para información operativa.
8. **Accesibilidad por defecto:** foco visible, targets adecuados y contenido comprensible sin color.
9. **Categorías antes que estados:** Compra/Venta pueden tener acentos propios; esos acentos nunca sustituyen colores semánticos de éxito, error o advertencia.
10. **Anatomía consistente:** cards, tiles, headers y modales equivalentes comparten geometría y alineación.

## 3. Layout

`TcGrid` es la fuente de verdad para breakpoints, columnas, padding y gutters. Las pantallas existentes pueden conservar su composición, pero los nuevos bloques deben alinearse al grid.

El contenido no debe quedar centrado arbitrariamente si eso rompe las líneas de alineación de títulos, formularios, tablas y acciones.

## 4. Componentes

Los componentes de `ui/components/` son el vocabulario oficial: `TcButtons`, `TcCard`, `TcTextField`, `TcChips`, `TcTiles` (Content Switcher / Selectable Tile), `TcFeedback`, `TcStatePanel`, `TcTileGrid`, `TcBottomNav`, `TcOfflineBanner`, `MoneyDisplay`. Los componentes de dominio (`TcOperationCard`, `TcRateCard`…) se construyen según `COMPONENTS.md` §2. Las pantallas usan exclusivamente la API `Tc*`.

Antes de crear otro componente:

1. buscar una composición existente;
2. revisar `COMPONENTS.md`;
3. añadir una variante antes que duplicar código;
4. crear un componente nuevo solo si representa una unidad reutilizable.

## 5. Operaciones financieras: Compra y Venta

Compra y Venta son **terminología de usuario** sobre una operación genérica `monedaOrigen → monedaDestino` (especificación §4), no estados visuales ni dos modelos distintos.

- **Compra:** el usuario entrega la moneda origen del par y recibe la otra. Usa el acento categórico azul de `TcColor.Compra*`.
- **Venta:** el usuario entrega la otra moneda y recibe la primera. Usa el acento categórico verde de `TcColor.Venta*`.
- El par concreto (`ARS/BOB`, `USD/BOB`, …) viene de `CurrencyPair`; **la UI no asume monedas fijas** y siempre rotula el código de moneda junto al importe.
- Los colores no representan banderas nacionales.
- `Success`, `Error` y `Warning` conservan exclusivamente su significado de estado.
- Cuando se muestran ambas tasas de un par, cada dirección tiene su propia card.

## 6. Modales y jerarquía de acciones

La geometría de diálogos (ancho máximo, margen lateral, padding, superficie y scrim) es única y sale de `TcComponentTokens.Modal` / `TcGrid.ModalMaxWidth`. Las confirmaciones críticas usan `TcConfirmationDialog`. Las confirmaciones críticas usan `TcConfirmationDialog`; el resto de diálogos usa los componentes `Tc*` de feedback. Los features no deben crear anchos propios.

Dentro de un modal debe existir una única acción primaria. `Cancelar`/`Volver` usan una variante secundaria o textual; las acciones irreversibles usan una variante destructiva cuando corresponda.

### 6.1 Jerarquía Carbon aplicada a todas las pantallas

La jerarquía de acciones no es una regla exclusiva de los modales: se aplica a cada **contexto de acción** de la aplicación.

- **Primary (`TcPrimaryButton`)**: la única acción que completa el objetivo principal del contexto actual, por ejemplo `Publicar tasa`, `Confirmar movimiento` o `Finalizar liquidación`.
- **Secondary (`TcSecondaryButton`)**: acciones alternativas que el usuario puede ejecutar sin competir visualmente con la primaria, por ejemplo `Adjuntar evidencia` o `Cancelar` cuando el contexto no requiere un enlace textual.
- **Text (`TcTextButton`)**: acciones terciarias, navegación secundaria o cambios de preferencia, por ejemplo `Volver` o `Marcar todas como leídas`.
- **Danger (`TcDangerButton`)**: acciones destructivas o irreversibles, por ejemplo `Rechazar`, `Cancelar operación`, `Descartar comando` o `Desactivar perfil`.

**MUST**:
1. Una sola acción primaria por contexto visible. Si dos acciones aparecen juntas y ambas son posibles, la secundaria debe bajar a `Secondary` o `Text`.
2. Una acción destructiva nunca debe usar `Primary` azul.
3. Los iconos de acción deben mantener al menos `48×48dp` de área interactiva y un nombre accesible.
4. Las acciones de una card deben vivir en una fila o bloque propio; nunca deben superponerse al contenido principal.
5. En layouts compactos, las acciones deben poder pasar a una segunda línea sin comprimir texto financiero ni provocar solapamientos.
6. No usar color como único indicador de jerarquía: el texto y la posición también deben comunicar la acción.
7. La misma regla se aplica en Home, Operaciones, Movimientos, Tasas, Liquidaciones, Caja, Más (Administración, Incidencias, Reportes, Notificaciones, Evidencias, Mis destinos, Sincronización) y cualquier pantalla nueva.

**MUST NOT**:
- usar dos `TcPrimaryButton` hermanos para acciones equivalentes;
- convertir una acción destructiva en `TcSecondaryButton` solo para evitar el rojo;
- usar `IconButton` sin `contentDescription` cuando sea accionable;
- colocar botones absolutos/superpuestos sobre texto de cards;
- introducir una variante local de botón para resolver una única pantalla.

### 6.2 Header y safe areas

Los títulos de pantalla y acciones del header deben respetar `WindowInsets`/safe areas. Ningún contenido debe quedar debajo de la barra de estado del sistema. En pantallas sin `TopAppBar`, el primer bloque de contenido debe aplicar el inset superior.

### 6.3 Cards de datos

Una card de datos debe mantener esta anatomía:

`contenido principal → metadata → acciones`.

Las acciones no deben compartir el mismo espacio horizontal que un título que pueda crecer. Si la card contiene varias acciones, estas deben ocupar un bloque independiente y adaptarse al ancho disponible.

### 6.4 Auditoría de regresiones

Toda revisión visual debe comprobar como mínimo:

- Light y Dark;
- barra de estado y navegación;
- títulos sin solapamiento;
- una primaria por contexto;
- destructivas diferenciadas;
- cards sin solapamiento;
- acciones ≥48dp;
- contraste AA;
- textos largos y pantallas compactas;
- estados disabled/focus/pressed.

## 7. Grids y alineación

`TcTileGrid` iguala la altura de los elementos de una misma fila. Las métricas de dashboard deben usar el grid en lugar de filas/columnas ad hoc. `TcPageHeader` reorganiza las acciones debajo del título en layouts compactos para evitar que el título se parta o compita con botones.

## 8. Estados visuales

Los componentes interactivos deben tener, cuando aplique:

`default → hover → focus → pressed → selected → disabled → loading → error`

El estado no debe depender solamente de color.

## 9. Surfaces

Las tarjetas y contenedores deben usar roles de superficie. Las sombras se reservan para situaciones donde una capa realmente necesita separarse del flujo.

## 10. Tipografía

La tipografía productiva es **IBM Plex Sans** (interfaz) e **IBM Plex Mono** (importes y tasas, con números tabulares `tnum`), licenciadas SIL OFL 1.1 y empaquetadas en `res/font/`. La escala y los roles están normalizados en `TcTypography` y `TcType`; no se introducen familias por pantalla.

## 11. Iconografía

Los iconos son **`@carbon/icons` vendorizados** (`TcIcons`/`TcIconVectors`, Apache-2.0) a los tamaños Carbon 16/20/24/32 dp; deben ser consistentes en familia, tamaño y alineación. No usar iconos como sustituto de texto cuando la acción pueda ser ambigua.

## 12. Checklist

- [ ] La pantalla usa `TcGrid`.
- [ ] No hay valores visuales arbitrarios.
- [ ] Existe una acción primaria clara.
- [ ] Light y Dark mantienen la misma jerarquía.
- [ ] Estados interactivos son distinguibles.
- [ ] El foco es visible.
- [ ] La información financiera tiene jerarquía y formato consistente.

## Implementation contract

El lenguaje visual se implementa mediante la API `Tc*`. Las pantallas componen `TcPage`, `TcPageHeader`, `TcSection` y componentes de dominio en lugar de inventar geometría. Capas, ritmo de grid, tipografía productiva, estados explícitos y accesibilidad son decisiones obligatorias de diseño.
