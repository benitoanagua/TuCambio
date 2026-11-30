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
17, migraciones registradas y probadas con `MigrationTestHelper`).

La sincronización por comandos (PR-31, ADR-004) es opcional y
fail-closed. Para habilitarla hay que compilar con:

```bash
./gradlew :app:assembleDebug \
  -PSUPABASE_URL=https://<proyecto>.supabase.co \
  -PSUPABASE_ANON_KEY=<anon key> \
  -PTUCAMBIO_API_URL=https://<backend>
```

(o las variables de entorno equivalentes `SUPABASE_URL`,
`SUPABASE_ANON_KEY`, `TUCAMBIO_API_URL`). Sin esas variables el
outbox sigue encolando comandos localmente y el dispatcher no envía
nada. El envío además exige sesión Supabase remota y membresía
verificada en el servidor (`my_tenant_memberships`); nunca se usa
`service_role` ni se marcan comandos como enviados sin confirmación
del backend.

### Pantalla "Sincronización" (Más → Sincronización)

Visible para ADMIN y OPERACIONES (lectura); las acciones son solo de
ADMIN y quedan auditadas:

- **Resumen**: conteos por estado (pendiente, enviado, fallido,
  bloqueado, descartado), fecha del último intento y el motivo cuando
  la sincronización está inactiva (sin configuración, sin sesión o
  membresía no verificada).
- **Lista de comandos**: tipo, recurso, estado, intentos y último
  error. Los comandos "bloqueados" esperan a que sus dependencias
  (moneda → par → operación/movimiento) se sincronicen; nunca se
  envían antes que su padre.
- **Reintentar** (una entrada fallida o bloqueada) y **Reintentar
  fallidos**: vuelven a pendiente y desbloquean a sus hijos.
- **Descartar**: entradas fallidas **o bloqueadas**, exige motivo y
  muestra cuántos dependientes se descartarían en cascada; conserva
  la entrada y el cambio local (nunca borra datos).
- **Restaurar**: entradas descartadas vuelven a pendiente; si fueron
  descartadas en cascada, restaurar el padre original restaura a sus
  hijos. Un hijo no se puede restaurar mientras su padre siga
  descartado.
- **Re-escanear datos locales** (ADMIN, auditado): repite el backfill
  de sincronización inicial sobre los datos ya existentes.
- **Sincronizar ahora**: ejecuta el dispatcher una vez; si la
  sincronización no está configurada muestra el motivo.

### Sincronización inicial (backfill) y edición de payloads

La primera vez que una organización queda verificada, el dispatcher
ejecuta un backfill idempotente (`SyncBackfill`) que encola los datos
preexistentes que aún no tenían comando: monedas, pares, tasas,
operaciones, movimientos, asociaciones y las transiciones necesarias
para llegar al estado actual. Los datos del seed de demostración no se
encolan. El backfill corre una sola vez por organización (marca en
`SyncStatusStore`); "Re-escanear datos locales" lo repite sin duplicar.

Las entradas encoladas sin organización (por ejemplo, antes de
verificar la membresía) se adoptan automáticamente para el perfil que
las originó cuando ese perfil verifica su organización; nunca se
reasignan a otra organización.

Regla de edición (ADR-022): mientras una entrada nunca pudo llegar al
servidor (pendiente/bloqueada/fallida sin intentos), editar el borrador
de una operación o un movimiento declarado actualiza también el
payload encolado. Si la entrada ya se envió o tuvo al menos un intento,
la edición se rechaza con un mensaje claro: el servidor es la
autoridad sobre ese hecho. Sin sincronización configurada la edición
sigue funcionando igual que siempre (offline-first).

Sin red ni configuración la app funciona igual: la pantalla solo
muestra el estado y el motivo de inactividad.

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
