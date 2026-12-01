# ADR-043 — Decisiones genéricas adoptadas de la app origen

## Contexto

Al rescatar funcionalidad de la aplicación origen, cuatro decisiones de
producto ya resueltas allí aplican de forma genérica a TuCambio y no
tenían ADR propio: simplicidad primero (simple-first), cierre diario
como agregado, interruptores de funcionalidad por entidad y roles
unificados por permisos.

## Decisión

1. **Simple-first**: se implementa el flujo operativo mínimo completo
   antes que variantes; toda capacidad adicional queda detrás de un
   flag y no bloquea el camino principal.
2. **Cierre diario como agregado**: el cierre de caja es un agregado
   por organización y fecha con reapertura acotada (ADR-011,
   ADR-036); no existen cierres por canal ni por contraparte.
3. **Interruptores por entidad**: cada moneda, par y configuración de
   par tiene `enabled`; un par deshabilitado bloquea operaciones nuevas
   (incidencia `CANAL_NO_DISPONIBLE`, ADR-035) sin borrar historia.
   No hay feature flags globales ni por build.
4. **Roles unificados por permisos**: los roles son agrupaciones de
   permisos (especificación 14); no hay jerarquías de rol hardcodeadas
   en reglas de negocio.

## Alternativas descartadas

- **Feature flags por build/remoto**: infraestructura no disponible y
  fuera del modelo offline-first.
- **Cierres por canal**: fragmentaría la conciliación diaria sin caso
  de uso en la especificación.

## Consecuencias

- Las políticas quedan cerradas sin preguntar; cambios futuros se hacen
  por permisos y flags de entidad, no por forks de flujo.
