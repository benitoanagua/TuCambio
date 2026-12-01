# Flujos E2E y capturas de UX

La suite E2E (`com.tucambio.app.e2e`) conduce la app real — `TuCambioApp`,
`NavGraph`, `AppViewModel`, `AppContainer` con Room en memoria y semilla
determinista — bajo Robolectric + Compose UI test, sin emulador. Las
pruebas verifican estado funcional (repositorios Room, outbox, estados de
operación) además de la UI, y cada paso relevante produce una captura PNG
como evidencia de UX.

## Ejecutar

```bash
cd app
./gradlew e2eTests     # suite E2E completa (regenera las capturas)
./gradlew e2eGallery   # galería HTML de las capturas
```

La galería queda en `app/app/build/reports/e2e-gallery/index.html`:
autocontenida, organizada por flujo y rol, abre con doble clic. Las
capturas viven en `app/app/build/outputs/e2e-screens/<flujo>/<rol>/` con
un sidecar `.json` por imagen (paso, título, aserción, tema).

Resolución fija del dispositivo de prueba: 320×470 dp (viewport pequeño
proposital, para ejercitar scroll). Tema claro por defecto; los pasos
clave de cada flujo principal llevan también variante `-dark`.

Las capturas **no** son baseline de regresión ni se versionan: el
contenido es dinámico (fechas, ids) y su valor es evidenciar la UX del
recorrido. La regresión visual de componentes vive en `visualVerify`
(goldens en `build/`, ver ADR de regresión visual).

## Flujo `ciclo-operacion` (rol: admin)

Camino feliz completo compra USD→BOB (`CaminoFelizE2ETest`).

| Paso | Pantalla / caso de uso | Aserción | Captura |
|------|------------------------|----------|---------|
| 1 | `ProfileSelectScreen` — perfiles semilla | 4 perfiles activos | `01-selector-de-perfil` |
| 2 | PIN local (vacío en debug) → `Entrar` | `vm.profile` establecido | `02-pin-local` |
| 3 | `HomeScreen` admin | Métricas y accesos por capacidad; variante `-dark` | `03-home-administrador[-dark]` |
| 4 | `OperationsScreen` | Estado vacío | `04-lista-de-operaciones-vacía` |
| 5 | `OperationCreateScreen` | Tipo, par USD/BOB y monto | `05-formulario-de-operación` |
| 6 | Estimación en vivo | Estimación BOB visible antes de crear | `06-estimación-calculada` |
| 7 | `createOperation` → detalle | Operación en `BORRADOR` | `07-operación-en-borrador` |
| 8 | `submit` | Operación `PENDIENTE` | `08-operación-pendiente` |
| 9 | `MovementsScreen` | Sin movimientos | `09-movimientos-vacíos` |
| 10 | `RegisterMovementScreen` | Moneda, monto, dirección | `10-formulario-de-movimiento` |
| 11 | `registerMovement` | Movimiento USD INGRESO `DECLARADO` sin asociar | `11-movimiento-declarado` |
| 12 | `MovementDetailScreen` → diálogo asociar | Candidatas ORIGEN en USD | `12-asociar-a-operación` |
| 13 | `associate` + `setVerification(CONFIRMADO)` | Origen confirmado; operación a `EN_VERIFICACION` | `13-movimiento-confirmado` |
| 14 | `OperationDetailScreen` | Acciones de revisión | `14-operación-en-verificación` |
| 15 | `confirmPayoutDestination` (diálogo destinos) | Destino BOB disponible | `15-selector-de-destino` |
| 16 | `requestLiquidation` | Operación `EN_LIQUIDACION`, snapshot destino | `16-operación-en-liquidación` |
| 17 | `LiquidationsScreen` | Operación elegible | `17-liquidaciones` |
| 18 | Diálogo "Registrar pago" | Importe = monto final | `18-registrar-pago` |
| 19 | `registerPayout` | Pago registrado; movimiento destino `DECLARADO` | `19-pago-registrado` |
| 20 | `OperationDetailScreen` | Pago y destino verificados | `20-listo-para-confirmar-recepción` |
| 21 | `confirmReceipt` | Operación `FINALIZADA` | `21-operación-finalizada` |
| 22 | `CajaScreen` | Saldos coherentes tras el ciclo | `22-caja` |

## Flujo `socio-operacion` (rol: socio)

`RolesFlowE2ETest`: el perfil SOCIO (capacidad `OPERAR`, sin `VERIFICAR`)
crea y envía su operación y declara el movimiento, pero la UI no le
ofrece confirmar/verificar.

| Paso | Pantalla / caso de uso | Aserción | Captura |
|------|------------------------|----------|---------|
| 1 | `ProfileSelectScreen` | Solo ve sus capacidades | `01-selector-de-perfil` |
| 2 | `HomeScreen` socio | Accesos limitados a operar | `02-home-socio` |
| 3 | `OperationCreateScreen`/`submit` | El socio crea su operación (`BORRADOR`→`PENDIENTE`) | `03-operación-en-borrador`, `04-operación-pendiente` |
| 4 | `registerMovement` + asociación | Movimiento `DECLARADO`; sin `VERIFICAR` la UI no ofrece confirmar | `05-movimiento-declarado` |

## Flujo `tasas-publicacion` (rol: tasas)

`RolesFlowE2ETest`: el perfil TASAS publica una nueva tasa vigente del
par USD/BOB; la ventana anterior queda cerrada.

| Paso | Pantalla / caso de uso | Aserción | Captura |
|------|------------------------|----------|---------|
| 1 | `RatesScreen` | Tasa vigente sembrada (6.95/7.00) | `01-historial-de-tasas` |
| 2 | Formulario de publicación | Compra y venta del par | `02-formulario-de-publicación` |
| 3 | `publishRate` | Nueva ventana cierra la anterior | `03-tasa-publicada` |

## Caminos alternativos (`operacion-expirada`, `evidencia-observada`, `sync-offline`)

`AlternatePathsE2ETest` cubre los tres caminos críticos no felices:

| Flujo | Escenario | Aserción | Capturas |
|-------|-----------|----------|----------|
| `operacion-expirada` | `expireStale()` sobre `PENDIENTE` vencida | Estado `EXPIRADA` terminal; la UI no ofrece transiciones | `01-lista-con-operación-expirada`, `02-detalle-expirada` |
| `evidencia-observada` | `evidenceUseCases.review(OBSERVADA, nota)` | `ReviewStatus.OBSERVADA` con motivo visible en detalle | `01-detalle-con-evidencia-observada` |
| `sync-offline` | `commandSync()` sin gateway (`sync_not_configured`) | Comandos del outbox quedan `PENDING`; pantalla "Sincronización" muestra `Inactiva`/`Pendientes` | `01-estado-de-sincronización` |

## Escenarios de operación (`EscenariosOperacionE2ETest`)

Casos borde reales rescatados de la app origen, conducidos por la UI
(Robolectric + Compose UI test) salvo donde se indica:

| Flujo | Escenario | Aserción | Capturas |
|-------|-----------|----------|----------|
| `canal-inhabilitado` | Par suspendido (`pair.enabled=false`) antes de confirmar el depósito | Incidencia `CANAL_NO_DISPONIBLE`; la operación queda `PENDIENTE` sin tasa aplicada | `01-depósito-con-canal-suspendido` |
| `transferencia-tardia` | Movimiento origen registrado por use case con `effectiveAt` hace 3 días (fuera de la ventana de la tasa) y confirmado por UI | Incidencia `SIN_TASA_APLICABLE`; no se inventa tasa | `01-depósito-sin-tasa-aplicable` |
| `confirmaciones-repetidas` | Reintento de `setVerification(CONFIRMADO)` y re-registro con misma clave de idempotencia | La FSM rechaza el reintento; la clave devuelve el mismo movimiento; sin duplicados | `01-reintentos-idempotentes` |
| `comprobante-sin-remitente` | Evidencia imagen sin remitente en `EvidencesScreen` + campo OCR editable | Aviso condicional "no declara remitente" visible; el campo del movimiento es opcional | `01-evidencia-presentada`, `02-ocr-sin-remitente` |
| `venta-liquidacion` | Operación VENTA completa hasta `FINALIZADA` con destino USD cuyo `qrPayload` declara la moneda | Pago y snapshot del destino en USD; `destinationSnapshot` conserva el QR | `01-selector-de-destino-usd`, `02-venta-finalizada-en-usd` |

## Notas de implementación

- `FlowRecorder` (en `E2eSupport.kt`) numera los pasos por flujo/rol y
  escribe el sidecar `.json` que consume `E2eGalleryTask`.
- Los `AlertDialog` se capturan como imagen adicional del mismo paso
  (`-r2`) porque viven en una ventana de semántica propia.
- La barra inferior restaura el back stack de cada pestaña
  (`saveState`/`restoreState`); cuando un flujo necesita la raíz de una
  pestaña tras visitar detalles, la prueba usa `pressBack`.
- No hay `Thread.sleep`: toda espera es `waitUntil`/`waitForIdle` del
  compose test rule más `Dispatchers.setMain(Unconfined)`.
