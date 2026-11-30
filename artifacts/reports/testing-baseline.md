# Testing baseline — TuCambio (app Android)

Fecha: 2026-11-30. Generado antes de cualquier modificación.

## Estado del repositorio auditado

- Raíz Gradle: `app/` (settings.gradle.kts, módulo `:app`).
- Raíz git: `TuCambio/` (contiene `app/`, `docs/`, `backend/`, `supabase/`, etc.).
- Kotlin 2.2.20 · AGP 8.11.1 · Compose BOM 2024.12.01 · Room 2.7.2 · Robolectric 4.15.1.
- `app/src/androidTest/` **no existe**: no hay pruebas instrumentadas que preservar.
  `androidTestImplementation` está declarado pero sin fuentes.
- `.github/workflows/` **no existe**: no hay CI configurado.
- `docs/migration/` existe fuera del módulo Gradle (`TuCambio/docs/migration/`),
  con `vectors/exchange-calculation.json` y `sync-contract.json`, ya consumidos
  por tests mediante la system property `tucambio.vectors`.

## Pruebas existentes (medidas)

Fuente de verdad: `app/build/test-results/testDebugUnitTest/*.xml` de la última
ejecución real de `./gradlew :app:testDebugUnitTest`.

- **242 tests ejecutados, 1 omitido, 0 fallos, 0 errores.**
- 36 clases de test en `app/src/test/` (27 archivos Kotlin + clases múltiples
  en `DomainTest.kt` + `MigrationDb.java`).

### Inventario por archivo

| Archivo | Tests | Tipo | Qué cubre |
|---|---|---|---|
| DomainTest.kt (9 clases: MoneyTest, ExchangeCalculatorTest, OperationStatusTest, MovementStatusTest, ExchangeRateTest, EvidenceStatusTest, RoleCapabilitiesTest, CurrencyPairTest, DepositWindowTest) | ~35 | JVM puro | Money/BigDecimal, calculadora de cambio, máquinas de estado, capacidades por rol, ventana de depósito |
| FlowTest.kt | 53–59 | Robolectric + Room en memoria | Casos de uso reales sobre Room: golden path operación→depósito→verificación→tasa→liquidación→pago→finalización, idempotencia, incidencias, lotes, perfiles, notas, contrapartes |
| SyncHardeningTest.kt | 25 | Robolectric + Room | Endurecimiento del outbox (ADR-019…022): adopción, edición de payload, cascadas, dependencias |
| OrganizationContextTest.kt | 17 | Robolectric + Room | Contexto de organización, membresías, verificación remota fail-closed |
| RoomSchemaMigrationTest.kt | 14 | Robolectric + MigrationTestHelper | Migraciones 1→17 contra esquemas exportados |
| MigrationTest.kt | 2 | Robolectric | Smoke de migraciones |
| CommandSyncTest.kt / CommandSyncDependencyTest.kt | 7+7 | Robolectric + Room | Dispatcher del outbox: dependencias, reintentos, orden |
| SyncUseCaseTest.kt | 6 | Robolectric + Room | Casos de uso de la pantalla de sincronización |
| SyncContractTest.kt | 2 | Robolectric | Contrato de sincronización (vectores docs/) |
| AvailabilityEvaluatorTest.kt | 8 | JVM puro | Evaluador de disponibilidad de operaciones |
| EffectiveInstantTest.kt | 6 | JVM puro | Cálculo de instante efectivo con zonas horarias |
| ExchangeParityVectorTest.kt | 1 | JVM puro | Vectores golden compartidos con backend (≥30 vectores) |
| NavGraphTest.kt | 7 | JVM puro | Rutas y guard de navegación por capacidad |
| OcrSuggestionsTest.kt | 6 | JVM puro | Sugerencias OCR de comprobantes |
| PaymentVerifierTest.kt | 5 | JVM puro | Verificación de pagos (selección local, sin auto-confirmación) |
| ReportExportTest.kt | 7 | JVM puro | Exportación de reportes |
| AuthPortTest.kt | 4 | JVM puro (fakes) | AuthPort offline/remoto con fakes |
| EvidenceImagesTest.kt / LocalErrorLogTest.kt / DeepLinkTest.kt / ReleaseSeedTest.kt | 3+2+4+1 | Robolectric | Utilidades de imágenes, log local, deep links, seed release |
| ui/theme/* (4 archivos) | ~9 | JVM puro | Tokens de diseño, contraste WCAG, guardas de tokens |
| ui/accessibility/InteractiveIconAccessibilityTest.kt | 1 | JVM puro | Contrato de accesibilidad de iconos interactivos |

## Cobertura funcional — diagnóstico

### Dominio financiero
Cubierto razonablemente: `Money` (exactitud, escala 0–18, división por cero,
comparación por moneda), `ExchangeCalculator` (ambas direcciones, precisión
previa al redondeo, par invertido, tasa de otro par, moneda fuera del par,
modos de redondeo), `ExchangeRate` (ventana semiabierta, tasas positivas),
`PairConfiguration` (ventana de depósito, cruces de medianoche), vectores
golden compartidos con backend.

**Gaps**: comisiones y totales no existen como concepto separado en el dominio
(los importes finalTarget/estimatedTarget se verifican en FlowTest). No hay
tests de límites de operaciones (montos mínimos/máximos) — verificar si el
dominio los define; `OperationUseCases` tiene validaciones que FlowTest
ejercita parcialmente.

### Reglas de negocio
Cubierto: transiciones de `OperationStatus`, `MovementStatus`,
`EvidenceReviewStatus`, `RoleCapabilities`, idempotencia (operaciones,
movimientos, payouts, outbox), auditoría append-only (triggers probados en
migraciones/FlowTest).

### ViewModels
**`AppViewModel` (ui/AppViewModel.kt) no tiene ninguna prueba.** Es el único
ViewModel; concentra selección de perfil/PIN, `run {}` con busy+mensaje,
`loadRates`, `rateSummaryForCurrency`, `themeMode`, acciones de sync.

### Repositorios
Cubiertos indirectamente por FlowTest/SyncHardeningTest/OrganizationContextTest
contra Room real en memoria. `DataStore`-backed stores
(`ThemePreferenceStore`, `SyncStatusStore`, selección de perfil en
`ProfileRepositoryImpl`) **no tienen tests dedicados** de persistencia.

### Room / migraciones
`RoomSchemaMigrationTest` (14 tests) verifica todas las migraciones 1→17 con
MigrationTestHelper y esquemas exportados. FlowTest cubre DAOs vía
repositorios. No hay tests de DAO puros para consultas específicas no
alcanzadas por casos de uso (p. ej. `balancesByCurrency` sí se usa; consultas
de outbox `dependingOn`, `adoptUnassigned`, `editPayloadIfUnsent` están
cubiertas por SyncHardeningTest/CommandSyncTest).

### Pruebas que dependen innecesariamente de Android
Algunas suites JVM-puras podrían ejecutarse sin Robolectric pero no es un
defecto: Robolectric solo arranca sandbox cuando el runner está presente.
`FlowTest`, `SyncHardeningTest`, etc. necesitan Android legítimamente (Room,
DataStore, contexto). `AuthPortTest` usa fakes y no necesita Robolectric.
Ninguna prueba de dominio puro depende de Android.

### Instrumentación
`src/androidTest` vacío: nada que migrar. Las capacidades que requerirían
dispositivo (cámara real, permisos, widgets, WorkManager real) no están
cubiertas hoy por ningún nivel.

### Compose / UI
No hay tests de UI locales ni snapshots. Componentes `Tc*` solo tienen tests
de tokens/contraste en JVM. `androidTestImplementation` de compose ui-test
existe pero sin fuentes.

## Dependencias ya disponibles para testing sin emulador

- `testImplementation`: junit, kotlinx-coroutines-test, robolectric,
  androidx.test:core, room:room-testing.
- `unitTests.isIncludeAndroidResources = true` ya habilitado.
- Esquemas Room exportados a `app/schemas/` y expuestos como assets para
  MigrationTestHelper.
- Vectores de paridad en `docs/migration/vectors/` vía system property.

## Conclusión del baseline

La suite actual (242 tests, verde) ya ejecuta **sin emulador**: es JVM +
Robolectric. El trabajo pendiente es: cubrir `AppViewModel`, añadir tests de
DataStore stores y `PinHash`, evaluación de Roborazzi para snapshots,
JaCoCo, scripts, CI y reportes. No hay `androidTest` que separar.
