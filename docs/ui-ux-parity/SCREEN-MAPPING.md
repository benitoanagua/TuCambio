# SCREEN-MAPPING — Paridad UI/UX Tu-Pago-App → TuCambio

Fuente de verdad visual/UX: `Tu-Pago-App` (`~/Code/Tu-Pago-App`, core `com.tupago.ui.*`, app wrappers). Destino: `TuCambio` (`app/app/src/main/kotlin/com/tucambio/app/ui/`).

El design system `Tc*` ya es un port de `Tp*` (ADR-028), por lo que la fidelidad de componentes base es alta por construcción. Los gaps se concentran en **estructura de pantalla, chrome de navegación y patrones de contenido**.

## Chrome / navegación

| Origen (Tu-Pago-App) | Destino (TuCambio) | Equivalencia | Gap | Prioridad |
|---|---|---|---|---|
| `TpBrandTopBar` / `RoleAwareTopBar` (título + badge de rol + campana notificaciones con punto + menú) | — (no existe top bar; cada pantalla pone `TcPageHeader`) | Ausente | P0: no hay top chrome global con badge de rol, campana ni menú de perfil | P0 |
| `AdvancedOptionsSheet` (bottom sheet: usuario + opciones por categoría + cambiar contraseña + cerrar sesión) | `MoreScreen` (lista de rutas + tema + vinculación remota) | Parcial | TuCambio usa pantalla *Más* en bottom nav; Tu-Pago usa sheet desde top bar. Mantener *Más* (dominio mayor) y añadir sheet de cuenta/ajustes | P1 |
| `MainScreenWithBottomNav` — roots por rol (SOCIO: Home/NuevoDepósito/Cuenta; ADMIN: +Cierre/Cotización/Usuarios; OPERADORA_TASAS: Home/Cotización/Cuenta) | `NavGraph.visibleBottomBar` — lista fija filtrada por `Capability` | Equivalente funcional | El conjunto de destinos difiere por dominio (TuCambio tiene Tasas/Liquidaciones/Caja/Sync/Evidencias que Tu-Pago resuelve en hubs). Barra inferior ya filtrada por capacidad | — |
| `NotificationSheet` (sheet de notificaciones desde campana) | `NotificationsScreen` (ruta en *Más*) | Parcial | Tu-Pago abre bandeja desde campana en top bar; TuCambio tiene pantalla propia | P1 |
| `AppModal` / `LogoutDialog` | `AlertDialog` + `TcConfirmationDialog` | Equivalente | — | — |

## Autenticación y cuenta

| Origen | Destino | Equivalencia | Gap | Prioridad |
|---|---|---|---|---|
| `LoginContent` (logo + card: email/password, recordarme, banners error/éxito, "Olvidé contraseña") | `ProfileSelectScreen` + diálogo PIN | Adaptación de dominio | TuCambio autentica por perfil local + PIN (offline-first, G-IDP-01); no hay email/password principal. La vinculación Supabase existe en *Más* | Documentado; sin gap P0 |
| `CuentaScreen` + `CuentaSections` (saldo, perfil, cambiar contraseña, tema, logout) | `MoreScreen` (identidad, apariencia, rutas) | Parcial | TuCambio no tiene pantalla de cuenta con secciones; el logout está en Home | P1 |
| `EditarPerfilDialog`, `CambiarPasswordDialog`, `ForzarCambioPasswordContent`, `AvatarCropDialog` | — | Sin equivalente | TuCambio no tiene edición de perfil/password propio (PIN local, sin password) | N/A dominio |
| `ThemeSelector` | `ThemeMode` chips en *Más → Apariencia* | Equivalente | — | — |

## Home por rol (P0)

| Origen | Destino actual | Gap | Prioridad |
|---|---|---|---|
| `HomeSocioContent`: `ExchangeRateCard` Compra/Venta (dirección + subtítulo vigencia), `TpTileGrid` 2 acciones rápidas, "Mis cobros recientes" (`TransactionCard`), CTA inferior "Registrar comprobante" | `HomeScreen` genérico: saludo + saldos KV + contadores KV + panel por rol | **Grande**: sin tarjetas de tasa, sin accesos rápidos, sin actividad reciente, sin CTA | P0 |
| `HomeAdminContent`: "Hola, {nombre}" + fecha, 2 `MetricCard` con acento (Yellow/Green), "Pendientes de revisión" (filas con estado+icono+"Esperando socio"), CTA "Ir a depósitos" | Igual genérico | Grande: sin métricas destacadas ni lista de pendientes | P0 |
| `HomeOperadoraCierreContent` (rol OPERADORA_OPERACIONES): "Operaciones del día" + chip estado de cierre + secciones pendientes/recientes + CTA "Cierre del día" | Igual genérico | Grande | P0 |
| `HomeOperadoraTasasContent`: `ExchangeRateCard` ×2 + CTA "Cotización" + "Historial hoy" | Igual genérico | Grande | P0 |

## Operación comercial (P1)

| Origen | Destino | Gap | Prioridad |
|---|---|---|---|
| `CotizacionContent`: selector de par, `ExchangeRateCard` ×2 con estado "Vigente/Vence en…/Vencida" + cuenta regresiva, inputs publicación, historial, nota legal | `RatesScreen`: `TcRateCard` historial + diálogo publicar | Medio: TuCambio muestra historial pero no una tarjeta de tasa vigente con vigencia/estado; publicación es diálogo, no sección | P1 |
| `SolicitudNuevaContent`: form progresivo (operación Compra/Venta, monto, cotización informativa, cuenta de cobro exacta, comprobante foto/galería, fecha/hora, observaciones, CTA enviar) | `OperationCreateScreen` | Medio-grande: estructura distinta; TuCambio tiene campos propios (origen/destino/par/tipo). Adaptar patrón visual sin tocar dominio | P1 |
| `SolicitudesContent`: título + contador, `TpFilterChip` por estado en `LazyRow`, `SolicitudManagementCard` (monto MoneyMedium + fecha + `TpStatusChip` + socio/remitente + chevron), empty state con icono | `OperationsScreen`: `TcPageHeader` + `LazyRow` de `TcFilterChip` + `TcOperationCard` + FAB | Parcial: ya tiene chips y cards; faltan subtítulo contador, chevron, datos socio/remitente | P1 |
| `SolicitudDetalle*` (12 archivos): progress bar de estado, `ResumenSection` (monto/tasa/ventana), secciones Validación/Pago/Liquidación/QR/Historial/Comentarios/OCR, `SolicitudDetalleActions` | `OperationDetailScreen`: secciones Tc con KvRow + acciones por `canTransitionTo` | Grande en riqueza de secciones; TuCambio cubre estados con otra FSM. Adaptar jerarquía visual | P1 |
| `OcrContent` / `CreditoSocioUi` | `EvidencesScreen` (OCR como sugerencias) | Parcial: TuCambio ya tiene OCR on-device (G-AUX-06); patrón visual del banner/estado puede alinearse | P2 |
| `ComprobanteLightbox` | `EvidenceImages.kt` visor | Verificar paridad de visor | P2 |

## Operación administrativa (P2)

| Origen | Destino | Gap | Prioridad |
|---|---|---|---|
| `CierreContent`: `TcPageHeader` + export CSV + `CierreActionCard` (icono+ título+desc+CTA) por estado + chip "Cierre ejecutado hoy" + reapertura | `CajaScreen` → diálogo cerrar caja | Medio: Tu-Pago tiene pantalla dedicada; TuCambio cierra desde Caja con diálogo. Evaluar pantalla dedicada si el dominio lo soporta | P2 |
| `ArqueoContent` | `ReportsScreen` pestaña Arqueo | Parcial | P2 |
| `SeleccionLiquidacionContent` + `LoteLiquidacionContent` | `LiquidationsScreen` (lotes + pago externo) | Parcial: TuCambio modela payouts/batches propio | P2 |
| `ReporteLiquidacionesContent` | `ReportsScreen` pestañas | Parcial | P2 |
| `HistorialScreen` (cuenta) | `ReportsScreen` | Parcial | P2 |

## Auxiliares (P3)

| Origen | Destino | Gap | Prioridad |
|---|---|---|---|
| `MisQrsContent` (QRs bancarios con compartir) | `MyDestinationsScreen` + share card PNG | Parcial: TuCambio "destinos de pago" ≈ cuentas de cobro/QR. Ya hay share card con QR | P3 |
| `CuentasTercerosContent` | destinos `thirdParty` en admin | Parcial | P3 |
| `UsuariosContent` + dialogs | `AdminScreen` sección usuarios | Parcial | P3 |
| `AdminCasasContent`, `CuentasCobroAdminContent`, `CatalogoMonedasScreen`, `ConfiguracionNegocioScreen`, `VentanaDepositosScreen`, `AjusteContableScreen` | `AdminScreen` secciones (orgs, counterparties, currencies, pairs, settings) | Equivalencia aproximada por dominio; cada sub-screen de Tu-Pago es una pantalla, TuCambio las agrupa | P3 |
| `NotificationBandejaContent` | `NotificationsScreen` | Parcial | P3 |
| `ImageEditorScreen` | — | Sin equivalente (TuCambio no edita imágenes; OCR sugiere, usuario confirma) | N/A |

## Estados transversales

| Patrón origen | TuCambio | Gap |
|---|---|---|
| `PullToRefreshBox` en casi todas las pantallas | No existe | P1: evaluar `PullToRefreshBox` M3 en listas principales (Home, Operations, Movements, Rates) — refresco local, no red |
| `TpLoading`/`TpErrorState`/`TcStatePanel` | `TcLoading`/`TcErrorState`/`TcStatePanel` existen | Verificar uso consistente en cada pantalla |
| Empty states con icono + título + descripción | Texto plano en varias listas | P1 |
| `TpSpreadsheetExportButton` | Botón exportar CSV propio en Reportes | Equivalente funcional |
| Banners de error/éxito con `ErrorBannerBg`/`SuccessBannerBg` | `TcOfflineBanner`; mensajes por snackbar | Parcial |
