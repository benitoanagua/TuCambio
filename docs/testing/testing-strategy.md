# Estrategia de testing — TuCambio (sin emulador Android)

Todo el pipeline corre en JVM con Robolectric: **no se usa ADB ni emulador**
en desarrollo, validación cotidiana ni CI principal. Las pruebas
instrumentadas (`androidTest`) quedan en un job de CI separado, manual o
por agenda (hoy no hay fuentes `androidTest`).

## 1. Arquitectura de testing final

```text
app/app/src/test/                     (todo en JVM — sin ADB)
├── JVM puro            Money, calculadora, estados, vectores, NavGraph, tema
├── Robolectric 4.15    Room en memoria, migraciones, DataStore, casos de uso,
│                       AppViewModel, flujos funcionales
├── Roborazzi 1.26      snapshots Compose (ui.snapshots.*) → goldens en build/
└── e2e/                suite E2E: app real + Room :memory: + capturas de flujo

app/build-logic/        convention plugin com.tucambio.tucambio-testing
                        (todas las tareas de verificación, en Kotlin DSL)
```

### Tareas Gradle (grupo `verification`, desde `app/`)

| Tarea | Qué hace |
|---|---|
| `unitTests` | `testDebugUnitTest` excluyendo `com.tucambio.app.e2e.*` |
| `e2eTests` | task `e2eTest`: solo `com.tucambio.app.e2e.*`, con Roborazzi en modo record para las capturas |
| `visualRecord` | graba goldens en `app/app/build/roborazzi/goldens` (revisión manual) |
| `visualVerify` | verifica contra esos goldens; **falla con mensaje claro si no hay baseline** e indica `visualRecord` |
| `visualCompare` | genera actual/diff en `build/outputs/roborazzi/` |
| `coverage` | `jacocoTestReport` XML+HTML en `build/reports/`, excluye `jdk.internal.*` |
| `e2eGallery` | depende de `e2eTests`; genera `build/reports/e2e-gallery/index.html` |
| `testAll` | `unitTests` + `e2eTests` + `visualVerify` + `coverage` + `e2eGallery` |

Regla: los goldens visuales **no se versionan**. En CI se restauran de
`actions/cache` con clave = hash de `app/app/src/main/**` +
`libs.versions.toml`; en un clone local nuevo hay que ejecutar
`./gradlew visualRecord` una vez antes del primer `visualVerify`/`testAll`.

## 2. Pruebas implementadas

| Suite | Nivel | Cobertura |
|---|---|---|
| `DomainTest`, `FlowTest`, `SyncHardeningTest`, `CommandSync*`, `RoomSchemaMigrationTest`, `SyncContractTest`, `ContractVectorsTest`, `ExchangeContractVectorsTest`, `NavGraphTest`, etc. | JVM/Robolectric | Dominio financiero, máquina de estados, outbox, migraciones Room 1→17, contratos |
| `PinHashTest` | JVM puro | Hash PIN salted |
| `DataStoreStoresTest` | Robolectric | Theme/SyncStatus stores |
| `AppViewModelTest` | Robolectric + `StandardTestDispatcher` | Estado, perfil, tasas, tema, errores, logout |
| `ComponentSnapshotsTest` | Roborazzi | 11 goldens de componentes (botones, campos, tarjetas, estados, banner) |
| `e2e/CaminoFelizE2ETest` | Robolectric + Compose UI | Ciclo completo compra USD→BOB: perfil → operación → movimientos → asociación → verificación → destino → liquidación → pago → recepción → `FINALIZADA` → caja |
| `e2e/RolesFlowE2ETest` | Robolectric + Compose UI | Rol SOCIO (sin VERIFICAR) y publicación de tasa por rol TASAS |
| `e2e/AlternatePathsE2ETest` | Robolectric + Compose UI | Operación expirada, evidencia OBSERVADA con motivo, sync offline con outbox pendiente |

Los flujos E2E y sus capturas están documentados en
[`e2e-flows.md`](e2e-flows.md). Las pruebas E2E también afirman estado en
Room y en el outbox, no solo la UI.

## 3. Dependencias

### Añadidas

| Dependencia | Motivo |
|---|---|
| `io.github.takahirom.roborazzi` (plugin + `roborazzi`, `roborazzi-compose` 1.26.0) | Snapshots Compose y capturas de flujo bajo Robolectric, sin emulador. Compatible con Kotlin 2.2.20 / AGP 8.11.1 / Robolectric 4.15.1. |
| `androidx.compose.ui:ui-test-junit4` en `testImplementation` | Compose UI test dentro de tests JVM. Misma versión de catálogo que la variante `androidTest`. |

### Reutilizadas

JUnit 4, Robolectric 4.15.1, `androidx.test:core`, `room:room-testing`,
`kotlinx-coroutines-test`, `unitTests.isIncludeAndroidResources`, esquemas
Room exportados, vectores `contracts/vectors/`.

## 4. Cobertura (JaCoCo)

`jacocoTestReport` genera XML+HTML en `app/app/build/reports/jacoco/`.

**Limitación permanente (medida, no supuesta):** JaCoCo no atribuye
cobertura a clases cargadas por el `SandboxClassLoader` de Robolectric —
`data/`, `application/` y ViewModels aparecen con 0% aunque los tests las
ejecutan y pasan. El reporte solo refleja tests JVM puros (domain,
theme, reports). **No hay umbral global** porque sería engañoso con esta
limitación; los objetivos progresivos se plantean por capa cuando se
resuelva la medición (p. ej. cobertura en dispositivo).

## 5. CI (`.github/workflows/ci.yml`)

- **Job principal** (push/PR): `./gradlew testAll` — compila, tests
  unitarios+Robolectric, E2E con capturas, verificación visual, cobertura
  y galería. Caché de Gradle y de goldens visuales (clave = hash de UI +
  `libs.versions.toml`); en miss de caché graba con `visualRecord` y la
  guarda. Artefactos: reportes JUnit, cobertura, galería E2E + capturas,
  resultados Roborazzi (actual/diff).
- **Job `instrumented-tests`**: solo `workflow_dispatch`/`schedule`, con
  emulador, para `connectedDebugAndroidTest` cuando existan fuentes.

## 6. Lo que sigue necesitando dispositivo

Nada implementado hoy (no hay `androidTest`). Candidatos: cámara/OCR,
permisos, widgets, WorkManager real, Activity/navegación E2E sobre SO.

## 7. Gaps

- Cobertura JaCoCo real de la capa Robolectric (ver §4).
- Snapshots de pantallas completas (hoy componentes; las capturas E2E
  cubren pantallas pero no son baseline).
- `androidTest` real cuando haga falta validar en dispositivo.

## 8. Estado de verificación

| Elemento | Implementado | Ejecutado | Pasó |
|---|---|---|---|
| `unitTests` | sí | sí | sí |
| `e2eTests` (7 tests, 40 capturas) | sí | sí, 3 ejecuciones seguidas | sí |
| `visualVerify` (11 goldens en build/) | sí | sí | sí |
| `coverage` (XML+HTML) | sí | sí | sí (con limitación §4) |
| `e2eGallery` | sí | sí | sí |
| `testAll` | sí | sí | sí |
| CI sin emulador | sí | configurado en `.github/workflows/ci.yml` | — |
| Job instrumentado separado | sí | no (sin fuentes) | — |

Los conteos exactos de tests/cobertura se consultan en los reportes de
cada ejecución (`build/reports/tests/`, `build/reports/jacoco/`); no se
copian aquí porque cambian con cada cambio del código.
