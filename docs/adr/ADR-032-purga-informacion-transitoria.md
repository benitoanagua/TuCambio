# ADR-032 — Purga de información transitoria, de migración y huérfana

## Contexto

El repo arrastraba documentación del proceso de migración desde el proyecto
origen (planes por fases, gap analysis, matrices de paridad, notas de
sesión, informes puntuales) y referencias al nombre anterior. El estado
actual del sistema no debe cargar con su historia.

## Decisión

Se eliminó todo documento que describiera un proceso terminado en lugar del
sistema actual: `docs/migration/` completo, planes por fases, TODOs,
changelogs de migración e informes de estado. Los documentos que mezclaban
estado actual con historia se reescribieron dejando solo lo vigente.

Se conservan:

- Documentación del estado actual (especificación, design system, contratos
  de sync, modelo de dominio, guías) y los ADR (son la memoria de
  decisiones, no transitorios).
- Las migraciones de Room `MIGRATION_x_y` y los esquemas exportados: son
  funcionales y protegen instalaciones existentes. No son "código de
  migración" en el sentido de esta purga.
- Tests renombrados por lo que verifican, conservando la cobertura.

Referencias al proyecto origen en código, docs y configuración fueron
eliminadas o reescritas. `docs/README.md` indexa lo que queda.

## Consecuencias

- El repo describe el sistema actual; la historia vive en git, no en docs.
- La trazabilidad de decisiones se mantiene vía ADR.
- Cualquier documento nuevo debe describir estado vigente, no proceso.
