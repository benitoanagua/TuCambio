# TuCambio Android (offline-first)

Aplicación Android de TuCambio migrada desde Tu-Pago-App. Funciona
completamente en local: persistencia con Room (`tucambio.db`), sin
dependencia de red ni de Supabase/Docker.

## Requisitos

- JDK 17
- Android SDK (compileSdk 36)

## Funcionalidades de migración offline

- Destinos de pago: crear, editar, activar/desactivar, validación de moneda y selección al solicitar liquidación.
- QR: render local de bitmap a partir del payload.
- Ventana de depósitos configurable por par, con zona horaria IANA; fuera de ventana se registra incidencia y no se aplica tasa.
- Movimientos declarados: monto y fecha efectiva editables antes de la verificación; confirmados son inmutables.
- Evidencias: almacenamiento local, vista previa de imágenes y OCR on-device como texto editable (no confirma ni modifica movimientos automáticamente).
- Reportes: filtros por moneda y rango temporal, exportación CSV local.
- Recordatorios de liquidación: WorkManager crea una entrada única en la bandeja local para operaciones con más de 24 horas en liquidación.
- Deep link: `tucambio://operation/{id}`.

## Build y tests

```bash
cd app
./gradlew :app:assembleDebug     # APK debug
./gradlew :app:testDebugUnitTest # tests unitarios + Robolectric/Room en memoria
./gradlew :app:lintDebug         # lint
```

Los tests en `app/src/test` cubren dominio (Money, FSM de operaciones,
permisos) y persistencia local (Room en memoria con Robolectric),
incluido el flujo E2E a nivel de casos de uso: operación → depósito →
verificación → tasa → liquidación → pago → recepción → finalización,
reapertura de datos y casos de error (incidencias, lotes parciales,
idempotencia).

## Ejecutar

Instalar el APK en un dispositivo/emulador:

```bash
./gradlew :app:installDebug
```

La app arranca sin internet. Al primer inicio ejecuta un seed
determinista e idempotente solo en builds debug (monedas, pares,
tasas, perfiles de prueba ADMIN/OPERACIONES/TASAS/SOCIO); en release
arranca vacía.

## Modo offline y sincronización opcional

Toda la operación es offline-first: ningún flujo requiere red,
Docker ni Supabase. Los datos viven en Room (`tucambio.db`, versión
15, migraciones registradas y probadas con `MigrationTestHelper`).

La sincronización por comandos (PR-31, ADR-004) es opcional y
fail-closed. Para habilitarla hay que compilar con:

```bash
./gradlew :app:assembleDebug \
  -PSUPABASE_URL=https://<proyecto>.supabase.co \
  -PSUPABASE_ANON_KEY=<anon key> \
  -PTUCAMBIO_API_URL=https://<backend>
```

(o las variables de entorno equivalentes). Sin esas variables el
outbox sigue encolando comandos localmente y el dispatcher no envía
nada. El envío además exige sesión Supabase remota y membresía
verificada en el servidor (`my_tenant_memberships`); nunca se usa
`service_role` ni se marcan comandos como enviados sin confirmación
del backend.

## Estructura

- `domain/` — modelos (`Money` con BigDecimal, `Operation` con FSM,
  `Movement`, `Settlement`, `Incidence`) y `ExchangeCalculator`.
- `application/` — casos de uso (operaciones, movimientos, tasas,
  liquidaciones, caja, destinos, incidencias, catálogo).
- `data/` — Room (entidades, DAOs, mappers, seed), repositorios,
  `EvidenceFileStore` para comprobantes locales, `AppContainer` (DI
  manual, sin Hilt).
- `ui/` — Compose Material3, navegación por pestañas, ViewModel único
  que expone los casos de uso.

## Notas

- Los perfiles locales más el PIN son la identidad de operación
  offline (ADR-005); la identidad remota Supabase se vincula
  explícitamente y no concede membresía por sí sola.
- La matriz de migración funcional está en
  `../docs/migration/functional-migration-matrix.md`.
