# UX.md

## Arquitectura de la Experiencia — TuCambio Design System

> **Versión:** 1.0
> **Estado:** Canónico
> **Referencia:** claridad, eficiencia y divulgación progresiva de IBM Carbon, implementados en operaciones de cambio multimoneda **offline-first** (ADR-034).
> **Lenguaje:** se priorizan roles y descripciones funcionales sobre nombres propios (ver `CONTENT.md`).

## 1. Principios

1. claridad antes que decoración;
2. reconocer antes que recordar;
3. divulgación progresiva;
4. feedback en toda acción;
5. prevención de errores;
6. recuperación explícita;
7. trazabilidad financiera;
8. consistencia;
9. eficiencia operativa;
10. **la app funciona sin red**: ningún flujo exige conectividad y el estado de sincronización nunca bloquea al usuario.

## 2. Perfiles y capacidades

La especificación (§39) modela **usuario → permisos**; los roles son agrupaciones de capacidades, no conceptos de negocio inmutables. La UI se decide por **capacidad** (`Capability`), nunca por `if (role == …)`:

| Rol (`Role`) | Capacidades | Experiencia esperada |
|---|---|---|
| Socio | `OPERAR` | Mínima complejidad, una acción primaria clara |
| Tasas | `OPERAR`, `GESTIONAR_TASAS` | Publicación rápida de tasa |
| Operaciones | `OPERAR`, `VERIFICAR`, `LIQUIDAR`, `VER_SINCRONIZACION` | Verificación, liquidación y cierre de caja |
| Administrador | todas | Acceso completo y herramientas de control |

La matriz vive en `RoleCapabilities` (`domain/model/UserProfile.kt`) y es la **única fuente de verdad**. Este documento no la duplica: si cambia la matriz, esta tabla se actualiza.

La complejidad debe crecer con la responsabilidad, no con la cantidad de funcionalidades del producto.

## 3. Flujos

Se conservan los flujos funcionales de la especificación:

- crear y seguir una operación (Compra/Venta);
- declarar y asociar un movimiento;
- adjuntar y verificar evidencia;
- publicar una tasa;
- liquidar (individual y por lote);
- cierre de caja;
- registrar y resolver una incidencia;
- revisar la sincronización.

Cada flujo define explícitamente happy path, loading, error y recovery.

## 4. Navegación

La navegación parte del perfil autenticado. Una capacidad no disponible **no se muestra como acción deshabilitada**: no forma parte de la superficie de ese perfil.

Los detalles preservan el contexto de origen: filtros, selección y estado de la operación.

### Estructura actual y objetivo

- **Barra inferior** con **máximo 5 destinos** (ADR-045): Inicio, Operaciones, Movimientos, Caja y Más. Tasas y Liquidaciones viven en **Más → Gestión**, junto a Administración y Sincronización, con accesos rápidos desde Inicio y desde la pantalla de la operación. La barra solo muestra los destinos que el perfil puede ver; si hay menos de 5 no se rellena. Etiquetas de una sola línea, icono de 20 dp, indicador de selección de 3 dp y área táctil ≥ 48 dp. **Más** muestra un punto indicador cuando sus entradas tienen pendientes (notificaciones sin leer o incidencias abiertas).
- **Home** es un panel operativo (HUD): 2–3 acciones frecuentes del perfil, no un catálogo. Las nuevas capacidades entran en **Más** salvo que justifiquen uso diario.
- Una entrada de **Más** o de la barra se muestra solo si el perfil tiene la capacidad requerida.

### Defensa de navegación

Ocultar una opción no es una autorización. Las rutas protegidas se validan también al navegar (deep link `tucambio://operation/{id}`, restauración de back-stack, navegación programática): si el perfil no tiene la capacidad, la pantalla no se renderiza y se redirige a Home. Las reglas reales siguen aplicándose en los casos de uso y en el servidor (RLS); la UI nunca es la barrera de seguridad.

> **Estado actual:** la barra inferior y *Más* se filtran con `profile.can(...)` vía `NavGraph` (`ui/NavGraph.kt`, única fuente de labels y capacidades por ruta); cada destino pasa por `GuardedDestination`, que redirige a Home si el perfil no tiene la capacidad — cubre deep links, back-stack y navegación programática. La matriz capacidad × ruta vive en `NavGraph.requiredCapability` y está cubierta por `NavGraphTest`.

## 5. Feedback

Toda acción financiera comunica: `procesando → resultado → siguiente paso`.

## 6. Confianza

Para operaciones, movimientos y liquidaciones mostrar, cuando exista:

- monto **con moneda**
- fecha/hora efectiva
- estado (etiqueta legible, no el código)
- identificador
- estado de sincronización
- actor que confirmó o verificó

## 7. Carga cognitiva

- un objetivo primario por pantalla;
- grupos de información relacionados;
- títulos que describen el resultado esperado;
- acciones próximas al objeto que modifican;
- evitar duplicar información en varias superficies.

## 8. Accesibilidad

La experiencia sigue siendo comprensible sin color, sin animación y sin puntero.

## 9. Checklist

- [ ] El objetivo se entiende sin explicación externa.
- [ ] La acción primaria es evidente.
- [ ] El usuario sabe qué está ocurriendo.
- [ ] Los errores explican cómo recuperarse.
- [ ] La información financiera es verificable y lleva moneda.
- [ ] Light y Dark conservan jerarquía.
- [ ] La interfaz funciona con reduced motion.
- [ ] La navegación respeta las capacidades del perfil.
- [ ] El flujo funciona sin conexión.

## 10. Checkpoints de la máquina de estados

Las transiciones válidas de una operación están definidas por `OperationStatus.allowedTransitions()` (especificación §29–32). La UI **no reimplementa** esa lógica: solo ofrece las acciones cuya transición es válida desde el estado actual y la capacidad del perfil.

Cuando una acción produce un estado terminal (Finalizada, Cancelada, Expirada, Rechazada), el resultado debe ser visible y comprensible antes de volver a la lista. El retorno automático se ejecuta solo por la transición producida por la acción actual, no porque una operación histórica se cargue ya en estado terminal.

## 11. Offline y sincronización

TuCambio guarda primero en local y sincroniza por comandos (ADR-004, ADR-018).

| Situación | Comunicación | Componente |
|---|---|---|
| Sin conexión | Informativo, no error; el usuario sigue operando | `TcOfflineBanner` |
| Cambio local pendiente de envío | Estado "Pendiente" discreto | chip con `OutboxStatus.PENDING` |
| Bloqueado por dependencia | "Bloqueado": se resolverá cuando su dependencia se sincronice | chip `BLOCKED` |
| Fallo permanente | Requiere revisión; solo perfiles con `VER_SINCRONIZACION` ven el detalle, solo Administrador puede reintentar o descartar | chip `FAILED` + pantalla Sincronización |
| Sincronización no configurada | Mostrar el motivo; la app sigue operando igual | texto explicativo |

Reglas:

- Nunca bloquear un flujo por falta de red ni mostrar pantallas de error de conectividad a pantalla completa.
- Descartar un comando exige motivo y queda auditado; nunca borra el cambio local.
- Los estados de sincronización no usan los acentos `Compra`/`Venta` ni los colores de estado de negocio: usan tokens semánticos (`Info`, `Warning`, `Error`).
