# ADR-031 — Política de no versionar artefactos generados

## Contexto

El commit `f0ad1ea` introdujo ~900 archivos generados (`artifacts/` con
reportes y copias de capturas, goldens en `src/test/screenshots/`). Eran
evidencias de una ejecución puntual, no fuente: se regeneran con las tareas
Gradle.

## Decisión

Solo se versiona fuente. Todo output vive bajo `build/`:

- Reportes JUnit/JaCoCo: `app/app/build/reports/`.
- Capturas E2E y galería: `app/app/build/outputs/e2e-screens/` y
  `app/app/build/reports/e2e-gallery/`.
- Goldens visuales: `app/app/build/roborazzi/goldens/`.
- Capturas de componente (record): `app/app/build/outputs/roborazzi/`.

Se eliminaron `artifacts/` y `app/app/src/test/screenshots/` del índice
(`git rm --cached`) y `.gitignore` se endureció (`artifacts/`, `**/roborazzi/`,
`*.png`/`*.webp`/`*.jpg` en rutas de test y salida, `*.bin`, `*.idx`,
`*.bak`, `*.orig`), con excepción explícita para recursos reales de la app
en `src/main/res/`.

**Sobre el historial:** el peso del commit `f0ad1ea` permanece en el
repositorio. Reescribirlo exigiría `git filter-repo`/`filter-branch`
(herramientas externas al stack Kotlin-only) y un force push que rompe los
clones existentes. Se prefiere aceptar el costo histórico único y mantener
la política hacia adelante.

## Consecuencias

- `git ls-files` refleja solo fuente; las evidencias se regeneran con
  `./gradlew testAll` y se suben como artifacts de CI.
- Las métricas puntuales (número de tests, cobertura) no se versionan en
  docs: `docs/testing/testing-strategy.md` enlaza a las tareas que las
  generan.
