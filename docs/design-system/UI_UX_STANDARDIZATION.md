# TuCambio — UI/UX Standardization

> **Versión:** 1.0 (ver ADR-028)  
> **Estado:** Vigente  
> **Relacionado:** `DESIGN.md`, `TOKENS.md`, `COMPONENTS.md`, `PATTERNS.md`, `IA_GUIDE.md`

## Objetivo

Esta regla consolida la UI/UX de TuCambio sin cambiar su modelo funcional (`especificacion/`). Las pantallas deben parecer partes del mismo producto y no implementaciones visuales independientes.

La estandarización se aplica tanto a nuevas pantallas como a refactors. Cuando exista un componente compartido para un patrón, la pantalla debe usarlo en lugar de recrear la anatomía con `Row`, `Column`, colores o dimensiones locales.

---

## 1. Semántica de Compra/Venta

Compra y Venta son terminología de usuario sobre una operación genérica `monedaOrigen → monedaDestino` (especificación §4).

- **Compra:** el usuario entrega la moneda origen del par y recibe la moneda destino.
- **Venta:** el usuario entrega la otra moneda y recibe la primera.
- El par proviene de `CurrencyPair`; no existe un par fijo en la UI.
- Cuando ambas tasas de un par están vigentes, se muestran como **dos cards independientes** (`TcRateCard`, ver `COMPONENTS.md` §2).
- Compra usa el grupo `TcColor.Compra*` (azul); Venta, `TcColor.Venta*` (verde).
- Los colores de operación son **categorías**, no estados. Nunca usar `Success`, `Error` o `Warning` para Compra/Venta, ni colores de banderas.
- Si una dirección no está habilitada (`buyEnabled`/`sellEnabled`), no se muestra; si está temporalmente no disponible (especificación §28), se comunica con texto/estado semántico sin cambiar el significado del color categórico.

### 1.1 Regla de dirección

Toda UI financiera explica sin ambigüedad:

1. qué moneda entrega el usuario;
2. qué moneda recibe;
3. qué tasa se aplicó;
4. cuál es la vigencia de esa tasa;
5. cuál es el monto final **con su moneda**.

No introducir defaults silenciosos de moneda.

---

## 2. Superficies de salida (widget, reportes, compartir)

El widget de cotizaciones (`widget/`) y la exportación de reportes (`ui/reports/ReportExport.kt`) siguen las mismas reglas:

- una superficie de salida representa **una sola operación o una sola dirección de un par**; no se fusionan Compra y Venta en una imagen combinada;
- la UI textual es la fuente principal de información; cualquier imagen o archivo es auxiliar;
- conserva tasa, vigencia, dirección y moneda;
- el código que genera la salida recibe una operación/tasa explícita y no decide por sí mismo cuál es;
- los widgets de Glance/RemoteViews que no pueden consumir `TcTheme` usan los valores de `TcColor.Dark*/Light*` documentados como excepción en `TOKENS.md`.

---

## 3. Jerarquía de acciones

La jerarquía canónica es:

| Variante | Uso |
|---|---|
| `TcPrimaryButton` | siguiente paso principal y acción positiva |
| `TcSecondaryButton` | alternativa importante o acción secundaria |
| `TcTextButton` | baja prominencia, navegación secundaria o cancelar/volver |
| `TcDangerButton` | eliminación, cancelación irreversible, rechazo u otra acción destructiva |

### 3.1 Regla de una acción primaria

Un modal estándar debe tener como máximo una acción principal. Si la acción principal es destructiva, usar `TcDangerButton` en vez de simularla con un botón primario rojo local.

No crear variantes locales como `Button(color = Color.Red)`, `DeleteButton`, `CancelButton` o `DangerOutlinedButton` si el patrón puede resolverse con `TcDangerButton`.

### 3.2 Destructivas

`TcDangerButton` usa el rol semántico de error del tema (`TcColor.Error` + `onError` del `MaterialTheme`). Esto mantiene contraste y consistencia entre Light/Dark.

Ejemplos:

- rechazar una operación o una evidencia;
- confirmar una cancelación definitiva;
- descartar un comando de sincronización fallido;
- confirmar una acción que no puede deshacerse.

En diálogos de confirmación construidos con `TcConfirmationDialog`, la acción destructiva se marca con `confirmButtonColor = TcColor.Error` cuando esa confirmación ES la decisión destructiva (p. ej. desactivar un perfil, descartar un comando). Acciones operativas reversibles (p. ej. confirmar el cierre de caja ordinario) mantienen el color primario; un cierre **forzado** con motivo se trata como destructivo.

El icono de una acción destructiva no debe depender únicamente del color: el label debe expresar la consecuencia.

---

## 4. Modales

La geometría de los diálogos estándar sale de `TcComponentTokens.Modal` y `TcGrid.ModalMaxWidth`; las confirmaciones críticas usan `TcConfirmationDialog`.

- ancho máximo: 640dp;
- margen horizontal tomado de `TcSpacing.Screen.Compact`;
- padding tomado de `TcComponentTokens.Modal`;
- superficie y borde del sistema; scrim del tema;
- una sola acción primaria; cancelar/volver como acción secundaria o textual;
- acciones irreversibles con `TcDangerButton`;
- errores de validación próximos al campo o a la acción que los provoca.

Las pantallas usan los componentes `Tc*` de feedback para confirmaciones; los editores de pantalla completa pueden conservar un `Dialog` propio si la excepción queda documentada.

---

## 5. Grids y tiles

`TcTileGrid` es obligatorio para métricas y accesos que pertenezcan a una misma grilla.

- usar el gutter del componente;
- las celdas de una misma fila tienen altura uniforme;
- usar `span` explícito para una card que ocupe toda una fila;
- no usar `Row`/`Column` ad hoc para recrear un dashboard existente;
- cuando un dashboard tiene dos elementos, usar `columns = 2` en vez de reservar una tercera celda vacía;
- cuando hay tres elementos en una grilla de tres columnas, el tercer elemento puede cerrar la fila sin introducir una altura o gutter diferente;
- no compensar manualmente alturas con `height`, `fillMaxHeight` o paddings asimétricos si `TcTileGrid` puede resolverlo.
- los tiles de métrica/KPI usan fondo neutro `layer-01` con borde sutil y número en heading (ADR-046): la señal de estado, si hace falta, es una franja de soporte de 4 dp (`TcComponentTokens.MetricTile.AccentStrip`) o un `Tag` semántico — **nunca fondo saturado**.

### 5.1 Accesos rápidos

Los accesos rápidos que se presentan como tarjetas hermanas forman una grilla, aunque su contenido sea navegación. Deben usar `TcTileGrid` y conservar igual altura dentro de la fila.

---

## 6. Headers

`TcPageHeader` es responsive.

- layout amplio: título/descripcion a la izquierda y acciones a la derecha;
- layout compacto: título/descripcion arriba y acciones debajo;
- un título no debe partirse para competir con acciones;
- no duplicar lógica responsive con `BoxWithConstraints` local si `TcPageHeader` ya cubre el patrón.

---

## 7. Superficies, categorías y estados

Separar siempre cuatro significados:

- **superficie:** contención;
- **acento de operación:** Compra/Venta;
- **color semántico:** éxito, error, advertencia, información;
- **acción:** interacción primaria/secundaria/destructiva.

Una card azul no significa “vigente”. Una card verde no significa “éxito”.

Los estados de operaciones, movimientos, evidencias, liquidaciones, sincronización y errores usan tokens semánticos (`Success`, `Error`, `Warning`, `Info`) y no los tokens Compra/Venta.

---

## 8. Accesibilidad

Toda implementación debe conservar:

- touch targets de al menos 48dp para acciones táctiles;
- contraste suficiente en texto y controles;
- foco visible;
- orden lógico de foco;
- `contentDescription` o semántica apropiada para acciones icon-only;
- información importante expresada también mediante texto, icono o estructura, nunca únicamente por color;
- labels completos para acciones destructivas;
- estados `Disabled` y `Loading` sin permitir doble ejecución;
- no usar un icono como único indicador de consecuencia irreversible.

Los componentes compartidos deben centralizar estas garantías cuando sea posible.

---

## 9. Responsive y densidad

- No fijar anchos de pantalla completos en componentes reutilizables salvo que la anatomía lo requiera.
- Preferir `fillMaxWidth`, pesos de grid y tokens de spacing.
- Evitar `dp` literales en UI compartida cuando exista un token equivalente.
- En pantallas estrechas, priorizar wrapping y apilado antes que comprimir tipografía.
- No reducir touch targets para que una fila “quepa”.
- Las cards hermanas deben mantener la misma jerarquía aunque cambie el layout.

---

## 10. Texto y contenido

- Los labels de destinos de navegación y secciones viven en una única fuente (el `NavItem` de `TuCambioApp`). No duplicar nombres de pantallas como strings locales.
- Los textos dinámicos (nombres, montos, fechas, motivos) pueden construirse localmente.
- Las etiquetas de estado salen de los `label` de los enums del dominio.
- Las acciones destructivas nombran la acción: `Rechazar`, `Sí, cancelar operación`, `Descartar`.
- Evitar labels vagos como `Aceptar` cuando la consecuencia pueda expresarse con mayor precisión.
- Las cadenas fijas se migrarán a `strings.xml` en una fase posterior; hasta entonces el copy sigue `CONTENT.md`.

---

## 11. Compra/Venta en pantallas de cotización

- no fusionar Compra y Venta en una única card genérica si ambas están vigentes;
- la tasa mostrada es la misma del contexto de la operación (la tasa congelada de la operación, no la vigente);
- la vigencia es legible y no queda escondida en un tooltip;
- la UI distingue tasa **vigente** de tasa **aplicada**.

---

## 12. Testing de UI

Cada patrón nuevo o refactor de patrón debe tener evidencia de test apropiada.

### 12.1 Componentes

Para un componente compartido nuevo:

- probar render mínimo;
- probar estado Disabled si aplica;
- probar Loading si aplica;
- probar callback principal;
- probar que el texto/semántica crítica exista.

Para `TcDangerButton`, el test mínimo debe comprobar que el label se renderiza y que el callback se ejecuta una sola vez.

### 12.2 Pantallas

Los tests de UI (Robolectric/Compose en `app/app/src/test`, instrumentados en `androidTest`) comprueban los patrones estructurales relevantes:

- Home: acciones frecuentes visibles y accionables para el perfil;
- Operación detalle: solo se ofrecen las transiciones válidas para el estado y la capacidad;
- Liquidación: finalizar exige destino confirmado y evidencia;
- Sincronización: reintentar/descartar solo para Administrador, descarte con motivo;
- Más: entradas filtradas por capacidad.

Los tests no deben validar únicamente navegación: deben demostrar que el patrón visual/comportamental está presente.

### 12.3 No debilitar tests

No eliminar assertions ni cambiar el contrato para hacer pasar una prueba. Si un cambio de UI rompe un selector, actualizar el selector estable o añadir uno nuevo con una razón documentada.

---

## 13. Gobernanza de componentes

Antes de crear un componente nuevo:

1. buscar en `COMPONENTS.md`;
2. revisar `ui/components/` (`TcButtons.kt`, `TcTileGrid.kt`, `TcFeedback.kt`…);
3. revisar la tabla de mapeo de `COMPONENTS.md` §3;
4. preferir una variante reusable;
5. derivar geometría de `TcComponentTokens`;
6. derivar color de `TcColor`;
7. añadir/actualizar test;
8. actualizar documentación si el patrón es compartido.

No crear componentes con nombres de proveedor, color, versión o pantalla (`GreenButton`, `CarbonButton`, `Card2`, `ButtonNew`, etc.).

---

## 14. Checklist de auditoría

### Operación
- [ ] Compra y Venta están separadas cuando corresponde.
- [ ] La dirección monetaria es explícita y todo importe lleva moneda.
- [ ] No hay colores literales de bandera.
- [ ] Los tokens Compra/Venta no se usan como estados.

### Acciones
- [ ] Primary, Secondary y Text conservan su jerarquía.
- [ ] Toda acción destructiva usa `TcDangerButton`.
- [ ] No existen botones destructivos con colores locales.
- [ ] Un modal estándar tiene una sola acción primaria.
- [ ] Ninguna acción se muestra deshabilitada por falta de capacidad: se oculta.

### Layout
- [ ] Los dashboards usan `TcTileGrid`.
- [ ] Los accesos rápidos hermanos usan `TcTileGrid`.
- [ ] Los tiles de una fila tienen igual altura.
- [ ] No hay celdas vacías accidentales por una cantidad de columnas incorrecta.
- [ ] `TcPageHeader` se adapta al ancho.

### Salidas (widget, reportes)
- [ ] Cada salida representa una operación o dirección de par.
- [ ] Incluye tasa, vigencia, dirección y moneda.

### Offline
- [ ] El flujo funciona sin red.
- [ ] El estado de sincronización se comunica según `UX.md` §11.

### Accesibilidad
- [ ] Touch targets ≥ 48dp.
- [ ] Contraste y foco son adecuados.
- [ ] Icon-only actions tienen semántica.
- [ ] La consecuencia destructiva está expresada en texto.

### Testing
- [ ] Los componentes nuevos tienen test.
- [ ] Los patrones críticos de pantalla tienen test.
- [ ] Los tests verifican comportamiento además de existencia.
- [ ] No se debilitaron assertions existentes.

### Documentación
- [ ] `COMPONENTS.md` refleja la API.
- [ ] `UI_UX_STANDARDIZATION.md` refleja las reglas.
- [ ] `IA_GUIDE.md` contiene las reglas operativas para futuros agentes.
- [ ] Si la decisión es nueva, existe un ADR en `docs/adr/`.
