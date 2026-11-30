# GAP-ANALYSIS — Paridad UI/UX Tu-Pago-App → TuCambio

Estados: OPEN / IN_PROGRESS / IMPLEMENTED / TESTED / VISUALLY_VERIFIED / BLOCKED.
`IMPLEMENTED` ≠ `TESTED` ≠ `VISUALLY_VERIFIED`. La validación visual en dispositivo/emulador queda **pendiente** (sin capturas en este entorno; ver VISUAL-VALIDATION.md).

## G-P0 — Chrome y Home (experiencia principal)

| ID | Gap | Estado | Notas |
|---|---|---|---|
| G-P0-01 | No existe top bar global con título por ruta, badge de rol, campana de notificaciones con contador y menú de perfil/ajustes | IN_PROGRESS | `TcTopBar` implementado y conectado en `TuCambioApp` (título por ruta, badge de rol, campana con badge de no leídas → `notifications`). Pendiente: menú de perfil/ajustes (`AdvancedOptionsSheet`) |
| G-P0-02 | Home genérico con paneles KV; no reproduce los homes por rol de Tu-Pago (métricas, tarjetas de tasa, accesos rápidos, actividad reciente, CTA) | IMPLEMENTED | `ui/screens/HomeScreens.kt`: `HomeSocio`/`HomeOperaciones`/`HomeTasas`/`HomeAdmin` con `TcTileGrid`, `TcExchangeRateCard` (vía `AppViewModel.currentRatesByPair()`), `TcOperationCard` recientes, `BalancesCard`, CTAs por capacidad. Validación visual pendiente |
| G-P0-03 | No existe `TcExchangeRateCard` (equivalente de `ExchangeRateCard`: Compra/Venta con contenedores de categoría, dirección, subtítulo de vigencia, estado) | IMPLEMENTED | `ui/components/TcExchangeRateCard.kt` + `TcRateDirection`; usado en Home por rol. Pendiente integrarlo en `RatesScreen` (ver G-P1-01) |
| G-P0-04 | No existe `TcTransactionCard` (monto + `TcStatusChip` + fila secundaria opcional) equivalente a `TransactionCard` | IMPLEMENTED | `ui/components/TcTransactionCard.kt` creado. Las listas de dominio usan `TcOperationCard`/`TcMovementCard` (más ricas); `TcTransactionCard` queda como componente genérico para contextos sin entidad propia |

## G-P1 — Operación comercial

| ID | Gap | Estado | Notas |
|---|---|---|---|
| G-P1-01 | `RatesScreen` no muestra tarjeta de tasa vigente con estado/vigencia estilo `CotizacionContent`; publicación es solo diálogo | OPEN | `TcRateCard` ya existe para historial; añadir bloque "vigente" |
| G-P1-02 | `OperationCreateScreen` no sigue el patrón progresivo de `SolicitudNuevaContent` (operación → monto → cuenta destino → comprobante → fecha/hora → enviar) | OPEN | Adaptar estructura visual; dominio TuCambio difiere (par origen/destino, tipo) |
| G-P1-03 | `OperationsScreen` sin subtítulo contador ni chevron; `TcOperationCard` sin datos de contraparte/remitente | OPEN | Menor |
| G-P1-04 | `OperationDetailScreen` menos secciones que `SolicitudDetalle*` (progress bar, resumen, validación, pago, liquidación, QR, historial, comentarios) | OPEN | Jerarquía visual por secciones; la FSM de TuCambio ya gobierna acciones |
| G-P1-05 | Sin pull-to-refresh en listas principales | OPEN | `PullToRefreshBox` M3 (experimental); refresco local vía ViewModel |
| G-P1-06 | Empty states sin icono/título/descripción en varias listas | OPEN | Patrón `EmptySolicitudesState` |

## G-P2 — Administración

| ID | Gap | Estado | Notas |
|---|---|---|---|
| G-P2-01 | Cierre de caja es diálogo dentro de `CajaScreen`, no pantalla dedicada tipo `CierreContent` | OPEN | Evaluar: TuCambio `CajaClosing` es snapshot; puede bastar mejorar el diálogo o crear pantalla |
| G-P2-02 | Liquidaciones: Tu-Pago tiene `SeleccionLiquidacion` + `LoteLiquidacion` dedicadas; TuCambio lo resuelve en `LiquidationsScreen` | OPEN | Dominio propio (payouts/batches); mejorar jerarquía si aplica |
| G-P2-03 | Arqueo/reportes como pestañas vs pantallas dedicadas | OPEN | Aceptable por dominio; documentar |

## G-P3 — Auxiliares

| ID | Gap | Estado | Notas |
|---|---|---|---|
| G-P3-01 | Notificaciones: pantalla propia vs sheet desde campana | OPEN | Depende de G-P0-01 |
| G-P3-02 | Cuenta/perfil: Tu-Pago tiene `CuentaScreen` con secciones; TuCambio reparte en *Más* + Home logout | OPEN | Crear sección "Cuenta" o mejorar *Más* |
| G-P3-03 | Destinos de pago ≈ MisQrs/cuentas de cobro; share card ya existe | OPEN | Verificar paridad visual de la card compartida |
| G-P3-04 | Admin sub-screens de Tu-Pago (casas, cuentas cobro, catálogo, config negocio, ventana depósitos, ajuste contable) agrupadas en `AdminScreen` de TuCambio | OPEN | Aceptable; evaluar subdivisión solo si la pantalla crece |

## Sin gap / documentados

- **Login**: TuCambio usa perfil local + PIN (offline-first). No hay email/password; la vinculación Supabase cubre identidad remota. Decisión de dominio, no gap visual.
- **Compra/Venta bidireccional, M12–M21 de Tu-Pago**: aplican a Tu-Pago; TuCambio tiene su propia FSM (`OperationStatus`, `allowedTransitions`) ya respetada por `canTransitionTo` en UI.
- **Validación TalkBack en dispositivo**: pendiente (ACCESSIBILITY.md §15 del design system; arrastrar a ACCESSIBILITY-VALIDATION.md).
