# ADR-029 — Automatización en tareas Gradle (Kotlin DSL), no scripts de shell

## Contexto

La automatización de testing existía como scripts de shell (`scripts/*.sh`).
El proyecto exige una sola herramienta: Kotlin/Gradle. Los scripts son código
ajeno al ecosistema, no tipados, no integrables en `dependsOn` y duplican la
lógica que Gradle ya sabe orquestar.

## Decisión

Toda la automatización vive en el convention plugin
`build-logic/src/main/kotlin/com/tucambio/buildlogic/TuCambioTestingPlugin.kt`
(included build), con tareas tipadas en grupo `verification`:

- `unitTests`, `e2eTests`, `visualRecord`, `visualVerify`, `visualCompare`,
  `coverage`, `e2eGallery`, `testAll`.

El plugin envuelve las tareas estándar de AGP/Roborazzi/JaCoCo (`Test`,
`verifyRoborazzi*`, `jacocoTestReport`) filtrando `--tests` y configurando
salidas bajo `build/`. No hay `Exec` hacia shell: `e2eGallery` es una clase
`DefaultTask` que lee los JSON de captura y escribe el HTML directamente.
CI solo invoca `./gradlew <tarea>`.

## Excepción Kotlin-only

`supabase/tests/*.sh` (scripts de aserción SQL del backend Supabase) son
código ajeno al stack Android/Kotlin de `app/`: pertenecen a la
infraestructura de base de datos y se ejecutan con `psql`/`supabase`, no
con Gradle. Se conservan por decisión de alcance — la política Kotlin-only
aplica al código de la app Android.

## Consecuencias

- `dependsOn`/`finalizedBy` garantizan orden y evitan dobles ejecuciones.
- Los scripts quedan eliminados; la única excepción Kotlin-only del repo es
  `gradlew`/`gradlew.bat`.
- Añadir una verificación futura = añadir una tarea en el plugin, no un
  script nuevo.
