# ADR-030 — Regresión visual con baseline no versionado

## Contexto

Las capturas visuales son binarios generados. Versionarlas infla el repo,
genera conflictos en merges y viola la regla "solo se versiona fuente".

## Decisión

Los goldens de Roborazzi **no se versionan**. Se graban en
`app/app/build/roborazzi/goldens/` con `./gradlew visualRecord`.

- `visualVerify` falla con un mensaje claro si no existe baseline e indica
  ejecutar `visualRecord`.
- En CI, `actions/cache` guarda/restaura la baseline con clave derivada del
  hash de `app/app/src/main/**` (UI) y `libs.versions.toml`. En miss de
  caché se graba la baseline en el propio job y se sube como cache para
  futuras ejecuciones.
- Los diffs (`*_compare.png`, `*_actual.png`) se suben como artifacts del
  workflow, nunca al repo.
- `roborazzi.record.filePathStrategy=relativePathFromRoborazziContextOutputDirectory`
  se mantiene para que las rutas de captura sean estables.

## Consecuencias

- Un clone limpio necesita un `visualRecord` inicial antes del primer
  `visualVerify` (documentado en `docs/testing/testing-strategy.md`).
- Los cambios visuales intencionales requieren regrabar la baseline
  conscientemente (`visualRecord`) y revisar el diff — no se actualizan
  goldens para ocultar diferencias.
- El repo permanece libre de PNG de testing; `.gitignore` lo garantiza.
