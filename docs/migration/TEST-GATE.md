# Gate obligatorio de validación — migración TuCambio

**Estado:** **EJECUTADO Y APROBADO** el 2026-11-29 en `main`.

Evidencia:

- Esquemas Room v1–v4 versionados en `app/app/schemas/com.tucambio.app.data.local.TuCambioDatabase/` y expuestos como assets para tests.
- `RoomSchemaMigrationTest` valida v1→v4 (todas las migraciones) y v3→v4 con `MigrationTestHelper` sobre SQLite real: conserva datos y valida el esquema final; `MigrationTest` sigue cubriendo el SQL de cada migración de forma aislada.
- `SettlementReminderWorker` reutiliza `TuCambioApplication.container.database` (misma instancia, migraciones y callback de auditoría).
- `:app:testDebugUnitTest` (61 tests), `:app:testReleaseUnitTest`, `:app:lintDebug` y `:app:assembleDebug` en verde; `cd backend && ./gradlew test` en verde (incluye los 31 vectores de paridad compartidos).
- No hay `fallbackToDestructiveMigration`; `AppContainer` registra MIGRATION_1_2, MIGRATION_2_3 y MIGRATION_3_4.

La migración v3→v4 (`effectiveZone` en `movements`, PR-04/G-MON-01) se añadió después de cerrar este gate y quedó cubierta por los mismos mecanismos.

## Qué puede avanzar antes del gate

Se permiten cambios de documentación, revisión estática, preparación de contratos sin persistencia y correcciones localizadas que no alteren el esquema ni los invariantes financieros. No se deben introducir nuevas migraciones Room ni reactivar el procesamiento de lotes.

## Qué exige este gate

1. Generar los esquemas Room desde el proyecto Gradle y versionar los JSON de las versiones soportadas.
2. Probar la migración real desde el esquema v1 hasta v3 mediante `MigrationTestHelper`.
3. Comprobar que el worker de recordatorios utiliza la misma instancia de base de datos del contenedor.
4. Ejecutar los tests de debug y release, lint y ensamblado.
5. Resolver todos los fallos antes de comenzar PR-04 (fecha/hora efectiva y zona IANA), porque introduce una nueva columna y requiere una migración basada en un esquema anterior comprobado.

## Comandos

Desde la raíz del repositorio:

```bash
cd app
./gradlew --no-daemon :app:kspDebugKotlin
./gradlew --no-daemon \
  :app:testDebugUnitTest \
  :app:testReleaseUnitTest \
  :app:lintDebug \
  :app:assembleDebug
```

Después de la generación, revisar y versionar `app/app/schemas/*.json`. La prueba de migración debe abrir la versión 1 con el helper de Room, aplicar las migraciones registradas hasta la versión 3 y validar el esquema final. No basta con ejecutar SQL manual contra una base vacía.

## Criterio de salida

- Existen snapshots Room versionados y coherentes con `@Database(version = 3)`.
- La migración v1→v3 pasa con Room real y conserva los datos.
- Tests debug y release, lint y assembleDebug terminan correctamente.
- No hay `fallbackToDestructiveMigration`.
- No se han eliminado archivos ni se han incorporado artefactos `build/` o `.gradle/`.

**El criterio quedó cumplido el 2026-11-29.** PR-04 se ejecutó después con la migración v3→v4 validada por el mismo mecanismo (`RoomSchemaMigrationTest` cubre v1→v4 y v3→v4). Cualquier cambio futuro de esquema debe mantener este nivel de validación antes de darse por terminado.

## Reejecución tras PR-23 a PR-28 (2026-11-29, `main`)

- Esquemas Room v1–v12 versionados; `RoomSchemaMigrationTest` valida la cadena completa de migraciones hasta v12 con `MigrationTestHelper`.
- `:app:testDebugUnitTest` (~130 tests), `:app:testReleaseUnitTest`, `:app:lintDebug` y `:app:assembleDebug` en verde tras los cambios de PR-21 a PR-28.
- Cobertura añadida: `ReportExportTest`, `DeepLinkTest`, `EvidenceImagesTest`, `LocalErrorLogTest`, tests de ventanas de tasa y matriz de capacidades en `FlowTest`, limpieza de huérfanos de evidencias.
