# Estrategia de testing — TuCambio (sin emulador Android)

Fecha: 2026-11-30. Complementa a `testing-baseline.md` (auditoría previa).
Todos los números citados provienen de ejecuciones reales en este entorno
(WSL2, JDK 17, sin ADB ni AVD).

## 1. Arquitectura de testing final

```
src/test/  (todo corre en JVM — NO requiere emulador ni ADB)
├── JVM puro          → Money, calculadora, estados, vectores, NavGraph, tema
├── Robolectric 4.15  → Room en memoria, migraciones, DataStore,
│                        casos de uso, AppViewModel, flujos funcionales
└── Roborazzi 1.26    → snapshots Compose (ComponentSnapshotsTest)

src/androidTest/      → no existe hoy; el job de CI queda preparado
scripts/*.sh          → puntos de entrada locales
.github/workflows/ci.yml → pipeline principal (sin emulador) + job instrumentado manual
```

### Ejecución real medida

- `./gradlew :app:testDebugUnitTest` → **273 tests, 0 fallos, 0 errores, 1 omitido**
  en 39 clases (baseline previo: 242). Duración observada con JaCoCo activo y
  sistema cargado: ~48 min; sin instrumentación de cobertura es considerablemente
  menor (la suite es inherentemente lenta por Robolectric + Room reales).
- `./gradlew :app:verifyRoborazziDebug` → **11/11 snapshots verificados, 0 diffs**.
- `./gradlew :app:jacocoTestReport` → XML + HTML generados.
- **No se usó ADB ni emulador en ninguna ejecución.**

## 2. Dependencias

### Añadidas

| Dependencia | Motivo |
|---|---|
| `io.github.takahirom.roborazzi` plugin + `roborazzi`, `roborazzi-compose` 1.26.0 | Regresión visual de componentes Compose bajo Robolectric, sin emulador. Compatible con Kotlin 2.2.20 / AGP 8.11.1 / Robolectric 4.15.1 (verificado ejecutando). |
| `androidx.compose.ui:ui-test-junit4` en `testImplementation` | `createComposeRule`/`onRoot` dentro de tests JVM-Robolectric. Ya existía en `androidTestImplementation`; se reutilizó el mismo catálogo, sin duplicar versión. |

### Reutilizadas (ya existían)

JUnit 4.13.2, Robolectric 4.15.1, `androidx.test:core`, `room:room-testing`,
`kotlinx-coroutines-test` 1.9.0, `unitTests.isIncludeAndroidResources = true`,
esquemas Room exportados como assets para `MigrationTestHelper`, vector de
paridad `docs/migration/vectors/` vía `-Dtucambio.vectors`.

### Cambios de configuración

- `app/app/build.gradle.kts`: plugin Roborazzi, bloque `roborazzi { outputDir }`,
  deps de test, extensión JaCoCo en `tasks.withType<Test>`
  (`excludes = jdk.internal.*`, `destfile` por task) y task `jacocoTestReport`.
- `app/gradle.properties`: `roborazzi.record.filePathStrategy=
  relativePathFromRoborazziContextOutputDirectory` (requerido por el plugin
  para que los goldens caigan en `src/test/screenshots`).
- `AppContainer(context, databaseName = "tucambio.db")`: nuevo parámetro
  opcional para que los tests aíslen su base de datos del seed demo que
  `TuCambioApplication.onCreate` escribe en `tucambio.db` bajo Robolectric.
  Sin cambio de comportamiento en producción.

## 3. Pruebas nuevas (todas ejecutadas y en verde)

| Suite | Tests | Nivel | Qué cubre |
|---|---|---|---|
| `PinHashTest` | 5 | JVM puro | Hash PIN con sal: determinismo, sal única, longitudes, caracteres especiales |
| `DataStoreStoresTest` | 3 | Robolectric | `ThemePreferenceStore`, `SyncStatusStore` (round-trip `DispatchReport`, marcas de backfill por org) |
| `AppViewModelTest` | 12 | Robolectric + `StandardTestDispatcher` | Estado inicial, selección de perfil/PIN, carga de tasas, `rateSummaryForCurrency`, cambio de tema, errores de repositorio, sync, logout |
| `ComponentSnapshotsTest` | 11 | Roborazzi | Snapshots ligeros/oscuros de botones, campos+chips, tarjetas de dominio, estados vacío/error/loading, banner offline |

### Pruebas existentes reutilizadas (sin modificar)

Las 242 del baseline: `DomainTest` (Money, calculadora, estados, roles),
`FlowTest` (53, golden path operación→depósito→verificación→tasa→liquidación→
pago→finalización, idempotencia, lotes), `SyncHardeningTest` (25),
`RoomSchemaMigrationTest` (14, todas las migraciones 1→17), `CommandSync*`,
`OrganizationContextTest`, `SyncUseCaseTest`, `SyncContractTest`,
`ExchangeParityVectorTest`, `NavGraphTest`, etc.

## 4. Cobertura (JaCoCo) — medición real y limitación conocida

`jacocoTestReport.xml` / `html/` en `app/app/build/reports/jacoco/` y
copiados a `artifacts/reports/`.

**Limitación importante (verificada, no supuesta):** JaCoCo + Robolectric no
atribuye cobertura a las clases cargadas dentro del sandbox de Robolectric
(clases de `data/`, `application/` y ViewModels aparecen con 0% aunque los
tests las ejercitan y pasan). Es un problema conocido de classloaders: el
bytecode reescrito por `SandboxClassLoader` no coincide con los `.class`
analizados. Por tanto:

- La cobertura medida **solo refleja tests JVM puros**.
- Paquetes con cobertura real medida: `domain/model` 57.2% líneas,
  `domain/service` 89.7%, `ui/theme` 56.8%, `ui/reports` 96.2%, más
  `NavGraph`/`EvidenceImages` parcialmente.
- `data/local`, `data/repository`, `application`, `di`, `ui` (ViewModels)
  figuran en 0% **por el artefacto de medición**, no por falta de tests —
  FlowTest/SyncHardeningTest/AppViewModelTest los ejecutan de verdad.

Se decidió **no imponer umbral global** (sería engañoso con esta limitación)
y documentar la lectura correcta del reporte. Si se quiere cobertura real de
la capa Robolectric haría falta otra estrategia (p. ej. cobertura vía
`connectedDebugAndroidTest` con device, o reformular tests de integración
como JVM puros donde sea posible — Room lo impide).

## 5. Flujos funcionales cubiertos sin dispositivo

Ya existían y siguen verdes (FlowTest + nuevos):

1. Operación completa: creación → depósito → verificación → tasa → liquidación
   → pago → finalización, con persistencia real en Room en memoria.
2. Idempotencia de operaciones, movimientos, payouts y outbox.
3. Endurecimiento del outbox: adopción, edición de payload, cascadas,
   dependencias entre comandos (SyncHardeningTest, CommandSyncTest).
4. Contexto de organización, membresías, verificación remota fail-closed.
5. Migraciones Room 1→17 con `MigrationTestHelper` sobre esquemas exportados.
6. Nuevo: ciclo de `AppViewModel` (selección de perfil → carga → tasas →
   acciones de usuario → logout) con `StandardTestDispatcher`.

No son E2E sobre Activity real: son integraciones JVM con Room/DataStore
reales y dominio real.

## 6. Snapshots visuales

`ComponentSnapshotsTest` (11 goldens en `app/app/src/test/screenshots/components/`):

- `buttons_{light,dark}`, `fields_chips_{light,dark}`,
  `domain_cards_{light,dark}`, `state_empty_{light,dark}`,
  `state_error_light`, `state_loading_light`, `offline_banner`.

Fixtures 100% deterministas (`Instant` fijo, nombres estables, sin red).
`recordRoborazziDebug` regraba (revisión manual obligatoria — nunca
actualizar goldens para ocultar diffs); `verifyRoborazziDebug` falla ante
cualquier diferencia; `compareRoborazziDebug` genera `_compare`/`_actual`.

**Pendiente**: pantallas completas (Login, selección de perfil, Inicio,
Tasas, Operaciones) — los componentes base ya están; las pantallas requieren
montar NavHost/estado y son el siguiente incremento natural.

## 7. Comandos locales

Desde la raíz del repo `TuCambio/`:

```bash
./scripts/test-all.sh        # compile + testDebugUnitTest + verifyRoborazzi + jacoco
./scripts/test-unit.sh       # solo :app:testDebugUnitTest
./scripts/test-integration.sh# solo suites Robolectric/Room/DataStore/flujo
./scripts/test-visual.sh verify|record|compare
./scripts/coverage.sh        # solo jacocoTestReport
./scripts/report.sh          # todo + copia evidencias a artifacts/
```

Filtros directos: `cd app && ./gradlew :app:testDebugUnitTest --tests "com.tucambio.app.ui.AppViewModelTest"`.

## 8. CI (`.github/workflows/ci.yml`)

- **Job principal** `unit-and-visual-tests` (push/PR): JDK 17 + caché Gradle,
  ejecuta `assembleDebug testDebugUnitTest verifyRoborazziDebug jacocoTestReport`.
  **Sin emulador, sin ADB, sin `connectedDebugAndroidTest`.**
  Artefactos: reportes JUnit, cobertura XML/HTML, resultados Roborazzi.
- **Job `instrumented-tests`**: solo `workflow_dispatch` o `schedule`.
  Usa `reactivecircus/android-emulator-runner` para `connectedDebugAndroidTest`.
  Hoy `src/androidTest` está vacío, así que no hay nada que ejecutar aún;
  el job documenta el cauce para cuando existan pruebas de dispositivo.

## 9. Pruebas que siguen necesitando dispositivo

Ninguna existente (no hay `androidTest`). Candidatas futuras: cámara/OCR
real, permisos, widgets, WorkManager real, navegación E2E sobre Activity.

## 10. Gaps pendientes

- Cobertura JaCoCo real de la capa Robolectric (ver §4).
- Snapshots de pantallas completas, no solo componentes.
- Tests de límites de operaciones (montos min/máx) si el dominio los define.
- Umbrales de cobertura progresivos por capa una vez resuelta la limitación.
- `androidTest` real cuando haga falta validar en dispositivo.

## 11. Estado de verificación

| Elemento | Implementado | Ejecutado | Pasó |
|---|---|---|---|
| Suite JVM+Robolectric (273 tests) | sí | sí | sí (0 fallos) |
| Snapshots Roborazzi (11) | sí | sí | sí (verify 0 diffs) |
| JaCoCo XML+HTML | sí | sí | sí (con limitación §4) |
| Scripts locales | sí | parcial* | — |
| CI sin emulador | sí | no (sin remoto configurado) | — |
| Job instrumentado separado | sí | no (sin fuentes androidTest) | — |

\* Los scripts replican exactamente los comandos Gradle verificados arriba;
`report.sh` no se ejecutó de punta a punta para no repetir ~48 min de suite,
pero cada comando que invoca está verificado individualmente.
