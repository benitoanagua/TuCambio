# ADR-014 — Disponibilidad: advertir sin bloquear (D05) y ventana de depósito (G-OPS-07)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

D05 pedía ratificar la política de disponibilidad. G-OPS-07 pedía ratificar
el comportamiento de la ventana de depósito configurada por par
(`PairConfiguration.depositWindow*`) frente al origen, que aceptaba y no
tasaba; el destino registra incidencia.

## Decisión

1. **Disponibilidad (D05):** `AvailabilityEvaluator` advierte con razones
   visibles (sin tasa, fuera de ventana, canal no utilizable) y **no
   bloquea** la creación del borrador. El usuario puede continuar; la
   advertencia queda visible en la UI. Se ratifica el comportamiento
   implementado en PR-10.
2. **Ventana de depósito (G-OPS-07):** se ratifica el comportamiento del
   destino, que es más conservador que el origen: un movimiento ORIGEN
   confirmado fuera de la ventana genera incidencia
   `FUERA_VENTANA_DEPOSITO`, **no aplica tasa** y notifica; la operación
   queda para resolución manual (nunca se tasa automáticamente fuera de
   política). Se documenta como divergencia deliberada y segura: preferimos
   incidencia+revisión humana a aceptar sin tasa.
3. **Excepciones de feriado / hora por día:** no se implementan — la spec no
   las define sin ambigüedad (la ventana es por minuto del día en zona
   IANA). Si se requieren, será una política nueva con ADR propio.

## Alternativas descartadas

- Bloquear la creación cuando la disponibilidad es nula: contradice D05.
- Replicar el origen (aceptar sin tasa): deja operaciones sin tasa aplicable
   de forma silenciosa; el destino prefiere incidencia explícita.

## Consecuencias

- Sin cambios de código: se ratifican `AvailabilityEvaluator` y
  `onSourceMovementConfirmed`. G-OPS-07 pasa a implementado/documentado.
