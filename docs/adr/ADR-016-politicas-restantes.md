# ADR-016 — Políticas P01–P22 no resueltas: comportamiento seguro vigente

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

El análisis de brechas referencia políticas de negocio P01–P22. Las
resueltas por decisión explícita (D02→ADR-006/007, D04→ADR-013, D05→ADR-014,
D06→ADR-015, D07→ADR-008, D08→ADR-009, D09→ADR-010, D10→ADR-011,
D12→ADR-012) tienen su propio ADR. Este ADR fija el comportamiento seguro
vigente para el resto, sin inventar política de negocio.

## Decisión

Para toda política P sin decisión explícita, se conserva el comportamiento
implementado más restrictivo y trazable:

- **Cantidades/límites** (P07/P08 límites de canal, P10/P11 tasas especiales):
  no se implementan límites ni tasas por contraparte; la disponibilidad
  advierte pero no bloquea (D05). G-MON-06 queda diferido.
- **Tolerancias de importe** (P01/P02/P13/P14): igualdad estricta de importes
  en pagos y liquidaciones; cualquier diferencia es incidencia (D07/ADR-008).
- **Expiración** (P09): 24 h por defecto, configurable por organización
  (D04/ADR-013).
- **Evidencia** (P17/P18): exigida para finalizar liquidación (D07/ADR-008);
  la revisión de evidencias sigue siendo manual.
- **Reapertura/reenvío** (P15/P16): solo ADMIN con motivo y origen no
  confirmado (D06/ADR-015).
- **Multi-usuario concurrente**: `expectedVersion` + claves de idempotencia
  en todos los comandos; el servidor es autoridad en lo compartido (ADR-004).

## Alternativas descartadas

- Implementar valores por defecto "razonables" para cada P: sería inventar
  política de negocio, prohibido por el encargo.

## Consecuencias

- Ningún flujo queda "abierto por decisión de producto": lo no decidido
  opera con el comportamiento seguro documentado aquí. Cuando una política se
  ratifique distinto, se abre un ADR nuevo que la supersede.
