# ADR-044 — Límite mensual por canal/destino

## Contexto

La app origen resolvía P07/P08 con una capacidad mensual por cuenta de
cobro (`limiteMensualCentavos` + acumulado del mes). En TuCambio la
especificación deja P07/P08 abiertas y ADR-016 fijó "sin límites" como
comportamiento seguro provisional. El encargo manda adoptar lo que el
origen ya resolvió cuando es genérico: un tope mensual por canal es
genérico y multimoneda.

## Decisión

1. `Destination.monthlyLimit: Money?` — capacidad mensual opcional en la
   moneda del destino; null = sin límite. Debe coincidir con
   `currencyCode` (validado en `init`).
2. Se configura en el formulario de destinos de administración
   ("Límite mensual (opcional)"); `create`/`update` lo aceptan y
   `replaceWith` lo conserva por `copy`.
3. Al confirmarse el movimiento ORIGEN de una operación cuyo
   `depositDestinationId` apunta al canal, se acumulan los movimientos
   ORIGEN confirmados del mismo canal+moneda+mes (UTC del instante
   efectivo). Superar el límite genera **una** incidencia abierta
   `LIMITE_MENSUAL_CANAL` por destino+mes — informativa, nunca bloquea
   (mismo patrón que `LIMITE_CREDITO_EXCEDIDO`, ADR-038).
4. Persistencia: `monthlyLimitAmount TEXT` en `destinations`,
   MIGRATION_20_21, Room v21. Los destinos no sincronizan al backend
   (son configuración local de la casa/cliente), así que no hay cambio
   de contrato ni de Supabase.

## Alternativas descartadas

- **Bloquear la operación al superar el límite**: el origen solo
  advertía capacidad; bloquear un hecho de dinero ya ocurrido contradice
  el principio "la incidencia no reemplaza el hecho" (spec 10).
- **Límite por período configurable**: P08 sigue abierta; se fija mes
  natural UTC como convención documentada y la política puede ampliarse
  después sin migración de datos.
- **Acumular por fecha de creación de la operación**: el instante
  efectivo del movimiento es el dato financiero (M13); el mes se deriva
  de él.

## Consecuencias

- P07/P08 quedan parcialmente cerradas: existe límite mensual por
  canal; los topes por operación/contraparte acumulada siguen pendientes
  en la especificación.
- La incidencia es por destino (entityType `Destination`), no por
  operación: el hecho que supera es del canal.
