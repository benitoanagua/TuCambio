# ADR-045 — Barra inferior con máximo 5 destinos

## Contexto

`NavGraph.bottomBarRoutes` exponía 7 destinos (Inicio, Operaciones,
Movimientos, Tasas, Liquidaciones, Caja, Más). En pantallas de 320–360 dp
las etiquetas se partían en dos líneas y la barra quedaba sobrecargada.
Carbon mobile navigation guía admite como máximo 5 destinos por barra;
lo que excede debe vivir en una sección de menú (aquí, *Más*).

## Decisión

1. La barra inferior tiene como máximo 5 destinos: **Inicio,
   Operaciones, Movimientos, Caja y Más**. Tasas y Liquidaciones salen
   de la barra y pasan a *Más*, agrupadas bajo la sección **Gestión**
   (junto a Administración y Sincronización, que ya eran entradas de
   gestión).
2. La barra solo muestra los destinos que el perfil puede ver
   (`visibleBottomBar` filtra por capacidad); si hay menos de 5 no se
   rellena con huecos. **Más** siempre está disponible.
3. Se mantienen accesos rápidos: Inicio ya ofrece "Gestionar tasas"
   (rol TASAS), "Caja" (OPERACIONES) y se añade "Liquidaciones" donde la
   capacidad `LIQUIDAR` lo permite (OPERACIONES, ADMIN); la pantalla de
   la operación muestra accesos directos a Tasas/Liquidaciones cuando el
   perfil puede verlos.
4. Etiquetas de una sola línea (`maxLines = 1`, sin ajuste de palabras),
   estilo `LabelSmall`, icono de 20 dp (`TcIcons.Md`), indicador de
   selección de 3 dp en `interactive`, área táctil ≥ 48 dp, sin píldora
   ni ripple — igual que antes (ADR-034).
5. **Insignia**: *Más* muestra un punto indicador cuando sus entradas
   tienen pendientes: notificaciones no leídas o incidencias abiertas/en
   revisión. Es un indicador, no un contador, porque las entradas no se
   leen desde una única fuente de verdad en la barra.

## Alternativas descartadas

- **Mantener 7 destinos con etiquetas abreviadas**: rompe la regla de
  Carbon (máx. 5) y las abreviaturas dañan la claridad en un flujo
  financiero.
- **Scroll horizontal en la barra**: Carbon mobile no contempla scroll en
  la navegación inferior; esconde destinos y es un patrón de Material.
- **Ocultar Más cuando no hay pendientes**: Más también contiene entradas
  de configuración (identidad, apariencia) siempre necesarias.

## Consecuencias

- `bottomBarRoutes` = `[home, operations, movements, caja, more]`;
  `rates` y `liquidations` pasan a `moreRoutes` bajo el grupo Gestión.
  Ninguna ruta queda inalcanzable: `NavGraphTest` lo verifica para todos
  los roles.
- SOCIO y TASAS ven 4 destinos (sin Caja); OPERACIONES y ADMIN ven los 5.
- La navegación a Tasas/Liquidaciones desde la barra desaparece; los E2E
  que llegaban por barra deben navegar vía Inicio → Gestión o *Más*.
