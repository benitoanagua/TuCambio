# Gate obligatorio de validación — migración TuCambio

**Estado:** pendiente de ejecución local.  
**Propósito:** cerrar PR-01 y establecer una base verificable antes de agregar más cambios persistentes.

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

**Hasta cumplir este criterio, PR-04 y cualquier cambio que requiera otra migración quedan en espera.** El código añadido a PR-02/03/07/08 tampoco se considera validado hasta ejecutar sus pruebas.
