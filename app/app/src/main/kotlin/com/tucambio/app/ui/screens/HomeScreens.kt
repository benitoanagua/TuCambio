package com.tucambio.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import androidx.compose.ui.graphics.Color
import com.tucambio.app.ui.AppViewModel
import com.tucambio.app.ui.components.*
import com.tucambio.app.ui.layout.TcSection
import com.tucambio.app.ui.theme.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R
import com.tucambio.app.share.publicRateCard
import com.tucambio.app.share.shareRateCard
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── Home por rol: cada capacidad ve su panel (pares de monedas,
// operaciones, movimientos, incidencias y caja). La navegación llega por
// callbacks; la autorización real sigue en casos de uso y RLS.

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onNavigate: (String) -> Unit,
    onOpenOperation: (String) -> Unit,
) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    when (me.role) {
        Role.SOCIO -> HomeSocio(vm, me, onNavigate, onOpenOperation)
        Role.OPERACIONES -> HomeOperaciones(vm, me, onNavigate, onOpenOperation)
        Role.TASAS -> HomeTasas(vm, me, onNavigate, onOpenOperation)
        Role.ADMIN -> HomeAdmin(vm, me, onNavigate, onOpenOperation)
    }
}

// ── Piezas compartidas ───────────────────────────────────────────────

@Composable
private fun HomeHeader(me: UserProfile, onLogout: () -> Unit, subtitle: String? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text(stringResource(R.string.hola_nombre, me.displayName), style = TcType.Heading03, color = TcColor.TextPrimary)
            Text(subtitle ?: me.role.label, style = TcType.Body01, color = TcColor.TextSecondary)
        }
        IconButton(onClick = onLogout) {
            Icon(TcIcons.Logout, contentDescription = stringResource(R.string.cerrar_sesion_local))
        }
    }
}

/** Tarjetas Compra/Venta de la tasa vigente por par habilitado. */
@Composable
private fun VigenteRateCards(vm: AppViewModel) {
    var cards by remember { mutableStateOf<List<Pair<CurrencyPair, ExchangeRate>>>(emptyList()) }
    LaunchedEffect(Unit) { cards = vm.currentRatesByPair() }
    if (cards.isEmpty()) {
        TcCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.sin_tasa_vigente), style = TcType.Body01, color = TcColor.TextSecondary)
        }
        return
    }
    val now = System.currentTimeMillis()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    cards.forEach { (pair, rate) ->
        val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
        val validity = stringResource(
            R.string.vigente_desde_hasta,
            fmt.format(Date(rate.validFrom)),
            rate.validUntil?.let { fmt.format(Date(it)) } ?: stringResource(R.string.vigencia_abierta),
        )
        // ADR-040: tarjeta compartible por dirección (U5): tasa, vigencia y
        // datos del canal de depósito en la moneda que el cliente entrega.
        fun shareCard(operation: CommercialType) {
            scope.launch {
                val depositCurrency = if (operation == CommercialType.COMPRA)
                    pair.baseCurrencyCode else pair.quoteCurrencyCode
                val deposit = vm.destUC.depositChannelsFor(depositCurrency, now).firstOrNull()
                val card = publicRateCard(pair, rate, operation, deposit)
                runCatching { shareRateCard(context, card) }
                    .onFailure { vm.notify(context.getString(R.string.no_se_pudo_compartir, it.message)) }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.MD)) {
            TcExchangeRateCard(
                rate = rate.buy.toPlainString(),
                label = "",
                direction = TcRateDirection.COMPRA,
                pairDirection = "${pair.baseCurrencyCode} → ${pair.quoteCurrencyCode}",
                compact = true,
                subtitle = validity,
                trailing = {
                    TcTextButton(onClick = { shareCard(CommercialType.COMPRA) }) {
                        Text(stringResource(R.string.compartir_tarjeta))
                    }
                },
            )
            TcExchangeRateCard(
                rate = rate.sell.toPlainString(),
                label = "",
                direction = TcRateDirection.VENTA,
                pairDirection = "${pair.quoteCurrencyCode} → ${pair.baseCurrencyCode}",
                compact = true,
                subtitle = validity,
                trailing = {
                    TcTextButton(onClick = { shareCard(CommercialType.VENTA) }) {
                        Text(stringResource(R.string.compartir_tarjeta))
                    }
                },
            )
        }
    }
}

/**
 * Tile de métrica Carbon (ADR-046): fondo neutro `layer-01` con borde
 * sutil, número en heading y, si hace falta señal de estado, una franja
 * de soporte de 4 dp — nunca fondo saturado.
 */
@Composable
private fun MetricTile(
    value: String,
    label: String,
    accent: Color? = null,
) {
    Box(Modifier.fillMaxHeight()) {
        TcCard(
            modifier = Modifier.fillMaxSize(),
            containerColor = TcColor.SuperficieSecundaria,
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                MoneyDisplay(value, size = MoneySize.Medium, color = TcColor.TextPrimary)
                Spacer(Modifier.height(TcSpacing.XS))
                Text(label, style = TcTypography.LabelSmall, color = TcColor.TextSecondary)
            }
        }
        if (accent != null) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .width(TcComponentTokens.MetricTile.AccentStrip)
                    .fillMaxHeight()
                    .background(accent),
            )
        }
    }
}

@Composable
private fun QuickTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    TcCard(onClick = onClick, modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
        Column(
            Modifier.fillMaxWidth().padding(TcSpacing.MD),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(TcIcons.Lg + TcSpacing.Space02)
                    .padding(TcSpacing.SM)
                    .background(TcColor.PrimaryActionContainer, shape = TcShapes.Avatar),
            ) {
                Icon(icon, contentDescription = null, tint = TcColor.TextPrimary, modifier = Modifier.size(TcIcons.Lg))
            }
            Spacer(Modifier.height(TcSpacing.XS))
            Text(label, style = TcTypography.LabelMedium, color = TcColor.TextPrimary,
                maxLines = 2)
        }
    }
}

@Composable
private fun BalancesCard(balances: Map<String, java.math.BigDecimal>) {
    TcSection(title = stringResource(R.string.saldos_confirmados)) {
        TcCard {
            if (balances.isEmpty()) {
                Text(stringResource(R.string.sin_movimientos_confirmados), style = TcType.Body01, color = TcColor.TextSecondary)
            }
            balances.forEach { (code, value) ->
                TcKvRow(code, value.stripTrailingZeros().toPlainString())
            }
        }
    }
}

@Composable
private fun PendingOpsSection(
    title: String,
    operations: List<Operation>,
    onOpenOperation: (String) -> Unit,
) {
    TcSection(title = title) {
        if (operations.isEmpty()) {
            TcCard {
                Text(stringResource(R.string.sin_pendientes), style = TcType.Body01, color = TcColor.TextSecondary)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                operations.take(5).forEach { op ->
                    TcOperationCard(op, onClick = { onOpenOperation(op.id) })
                }
            }
        }
    }
}

@Composable
private fun rememberBalances(vm: AppViewModel): Map<String, java.math.BigDecimal> {
    var balances by remember { mutableStateOf<Map<String, java.math.BigDecimal>>(emptyMap()) }
    LaunchedEffect(Unit) { balances = vm.balances() }
    return balances
}

// ── SOCIO (≈ HomeSocioContent) ───────────────────────────────────────

@Composable
private fun HomeSocio(
    vm: AppViewModel,
    me: UserProfile,
    onNavigate: (String) -> Unit,
    onOpenOperation: (String) -> Unit,
) {
    val operations by vm.operations.collectAsStateWithLifecycle()
    val balances = rememberBalances(vm)
    val myOps = operations.filter { it.ownerId == me.id }
        .sortedByDescending { it.createdAt }
    val recent = myOps.take(5)

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item { HomeHeader(me, onLogout = { vm.logout() }) }
        item { VigenteRateCards(vm) }
        if (me.can(Capability.OPERAR)) {
            item {
                TcTileGrid(columns = 2, modifier = Modifier.fillMaxWidth()) {
                    tile(span = 1) {
                        QuickTile(TcIcons.Add, stringResource(R.string.nueva_operacion)) {
                            onNavigate("operation/new")
                        }
                    }
                    tile(span = 1) {
                        QuickTile(TcIcons.Finance, stringResource(R.string.movimientos)) {
                            onNavigate("movements")
                        }
                    }
                }
            }
        }
        item {
            TcSection(title = stringResource(R.string.mis_operaciones_recientes)) {
                if (recent.isEmpty()) {
                    TcCard {
                        Text(stringResource(R.string.sin_operaciones_recientes), style = TcType.Body01,
                            color = TcColor.TextSecondary)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        recent.forEach { op -> TcOperationCard(op, onClick = { onOpenOperation(op.id) }) }
                    }
                }
            }
        }
        item { BalancesCard(balances) }
        if (me.can(Capability.OPERAR)) {
            item {
                TcPrimaryButton(onClick = { onNavigate("operation/new") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(TcIcons.Add, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                    Spacer(Modifier.width(TcSpacing.Space03))
                    Text(stringResource(R.string.nueva_operacion), style = TcTypography.LabelLarge)
                }
            }
        }
    }
}

// ── OPERACIONES (≈ HomeOperadoraCierreContent) ───────────────────────

@Composable
private fun HomeOperaciones(
    vm: AppViewModel,
    me: UserProfile,
    onNavigate: (String) -> Unit,
    onOpenOperation: (String) -> Unit,
) {
    val operations by vm.operations.collectAsStateWithLifecycle()
    val movements by vm.movements.collectAsStateWithLifecycle()
    val incidences by vm.incidences.collectAsStateWithLifecycle()
    val balances = rememberBalances(vm)
    val pendingVerify = operations.count {
        it.status == OperationStatus.PENDIENTE || it.status == OperationStatus.EN_VERIFICACION
    }
    val openInc = incidences.count { it.status == IncidenceStatus.ABIERTA || it.status == IncidenceStatus.EN_REVISION }
    val declaredMovs = movements.count { it.status == MovementStatus.DECLARADO }
    val unassoc = movements.count { it.operationId == null && it.status != MovementStatus.NO_CONFIRMADO }
    val pendingOps = operations.filter {
        it.status == OperationStatus.PENDIENTE || it.status == OperationStatus.EN_VERIFICACION
    }.sortedByDescending { it.createdAt }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item { HomeHeader(me, onLogout = { vm.logout() }) }
        item {
            TcTileGrid(columns = 2, modifier = Modifier.fillMaxWidth()) {
                tile(span = 1) {
                    MetricTile(pendingVerify.toString(), stringResource(R.string.por_verificar),
                        accent = TcColor.Warning)
                }
                tile(span = 1) {
                    MetricTile(openInc.toString(), stringResource(R.string.incidencias_abiertas),
                        accent = TcColor.Success)
                }
                tile(span = 1) {
                    MetricTile(declaredMovs.toString(), stringResource(R.string.movimientos_declarados))
                }
                tile(span = 1) {
                    MetricTile(unassoc.toString(), stringResource(R.string.movimientos_sin_asociar))
                }
            }
        }
        item { PendingOpsSection(stringResource(R.string.pendientes_de_verificacion), pendingOps, onOpenOperation) }
        item { BalancesCard(balances) }
        item {
            TcPrimaryButton(onClick = { onNavigate("operations") }, modifier = Modifier.fillMaxWidth()) {
                Icon(TcIcons.ArrowsHorizontal, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                Spacer(Modifier.width(TcSpacing.Space03))
                Text(stringResource(R.string.ir_a_operaciones), style = TcTypography.LabelLarge)
            }
        }
        if (me.can(Capability.LIQUIDAR)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcSecondaryButton(onClick = { onNavigate("caja") }, modifier = Modifier.weight(1f)) {
                        Icon(TcIcons.Wallet, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                        Spacer(Modifier.width(TcSpacing.Space03))
                        Text(stringResource(R.string.caja))
                    }
                    // ADR-045: Liquidaciones salió de la barra; acceso rápido.
                    TcSecondaryButton(onClick = { onNavigate("liquidations") }, modifier = Modifier.weight(1f)) {
                        Icon(TcIcons.Money, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                        Spacer(Modifier.width(TcSpacing.Space03))
                        Text(stringResource(R.string.liquidaciones))
                    }
                }
            }
        }
    }
}

// ── TASAS (≈ HomeOperadoraTasasContent) ──────────────────────────────

@Composable
private fun HomeTasas(
    vm: AppViewModel,
    me: UserProfile,
    onNavigate: (String) -> Unit,
    onOpenOperation: (String) -> Unit,
) {
    val balances = rememberBalances(vm)
    val operations by vm.operations.collectAsStateWithLifecycle()
    val inProgress = operations.count {
        it.status != OperationStatus.FINALIZADA && it.status != OperationStatus.RECHAZADA &&
            it.status != OperationStatus.CANCELADA && it.status != OperationStatus.EXPIRADA
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item { HomeHeader(me, onLogout = { vm.logout() }) }
        item { VigenteRateCards(vm) }
        item {
            TcTileGrid(columns = 2, modifier = Modifier.fillMaxWidth()) {
                tile(span = 1) {
                    MetricTile(inProgress.toString(), stringResource(R.string.operaciones_en_curso))
                }
                tile(span = 1) {
                    MetricTile(operations.count { it.status == OperationStatus.FINALIZADA }.toString(),
                        stringResource(R.string.finalizadas))
                }
            }
        }
        item { BalancesCard(balances) }
        item {
            TcPrimaryButton(onClick = { onNavigate("rates") }, modifier = Modifier.fillMaxWidth()) {
                Icon(TcIcons.Calendar, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                Spacer(Modifier.width(TcSpacing.Space03))
                Text(stringResource(R.string.gestionar_tasas), style = TcTypography.LabelLarge)
            }
        }
    }
}

// ── ADMIN (≈ HomeAdminContent) ───────────────────────────────────────

@Composable
private fun HomeAdmin(
    vm: AppViewModel,
    me: UserProfile,
    onNavigate: (String) -> Unit,
    onOpenOperation: (String) -> Unit,
) {
    val operations by vm.operations.collectAsStateWithLifecycle()
    val movements by vm.movements.collectAsStateWithLifecycle()
    val incidences by vm.incidences.collectAsStateWithLifecycle()
    val notifications by vm.notificationsFlow.collectAsStateWithLifecycle()
    val balances = rememberBalances(vm)
    val dateFormat = remember { SimpleDateFormat("EEEE d · HH:mm", Locale.forLanguageTag("es")) }
    val pendingVerify = operations.count {
        it.status == OperationStatus.PENDIENTE || it.status == OperationStatus.EN_VERIFICACION
    }
    val openInc = incidences.count { it.status == IncidenceStatus.ABIERTA || it.status == IncidenceStatus.EN_REVISION }
    val unassoc = movements.count { it.operationId == null && it.status != MovementStatus.NO_CONFIRMADO }
    val unread = notifications.count { !it.read }
    val pendingOps = operations.filter {
        it.status == OperationStatus.PENDIENTE || it.status == OperationStatus.EN_VERIFICACION
    }.sortedByDescending { it.createdAt }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item {
            HomeHeader(me, onLogout = { vm.logout() }, subtitle = dateFormat.format(Date()).replaceFirstChar { it.uppercase() })
        }
        item {
            TcTileGrid(columns = 2, modifier = Modifier.fillMaxWidth()) {
                tile(span = 1) {
                    MetricTile(pendingVerify.toString(), stringResource(R.string.pendientes),
                        accent = TcColor.Warning)
                }
                tile(span = 1) {
                    MetricTile(openInc.toString(), stringResource(R.string.incidencias_abiertas),
                        accent = TcColor.Success)
                }
                tile(span = 1) {
                    MetricTile(unassoc.toString(), stringResource(R.string.movimientos_sin_asociar))
                }
                tile(span = 1) {
                    MetricTile(unread.toString(), stringResource(R.string.notificaciones))
                }
            }
        }
        item { PendingOpsSection(stringResource(R.string.pendientes_de_verificacion), pendingOps, onOpenOperation) }
        item { BalancesCard(balances) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                // ADR-045: accesos rápidos a Gestión (salieron de la barra).
                TcSecondaryButton(onClick = { onNavigate("rates") }, modifier = Modifier.weight(1f)) {
                    Icon(TcIcons.Currency, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                    Spacer(Modifier.width(TcSpacing.Space03))
                    Text(stringResource(R.string.tasas))
                }
                TcSecondaryButton(onClick = { onNavigate("liquidations") }, modifier = Modifier.weight(1f)) {
                    Icon(TcIcons.Money, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                    Spacer(Modifier.width(TcSpacing.Space03))
                    Text(stringResource(R.string.liquidaciones))
                }
            }
        }
        item {
            TcPrimaryButton(onClick = { onNavigate("admin") }, modifier = Modifier.fillMaxWidth()) {
                Icon(TcIcons.UserAdmin, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                Spacer(Modifier.width(TcSpacing.Space03))
                Text(stringResource(R.string.administracion), style = TcTypography.LabelLarge)
            }
        }
    }
}
