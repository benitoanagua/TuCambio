package com.tucambio.app.ui.screens

import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.*
import com.tucambio.app.ui.components.*
import com.tucambio.app.ui.layout.*
import com.tucambio.app.ui.theme.*
import com.tucambio.app.ui.reports.ReportExport
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.*

// ── Liquidaciones ────────────────────────────────────────────────────

@Composable
fun LiquidationsScreen(vm: AppViewModel) {
    val batches by vm.batches.collectAsStateWithLifecycle()
    val operations by vm.operations.collectAsStateWithLifecycle()
    val payouts by produceState(initialValue = emptyList<PayoutRecord>()) {
        value = vm.payouts()
    }
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return

    var showBatchCreate by remember { mutableStateOf(false) }
    var selectedOps by remember { mutableStateOf(setOf<String>()) }
    var payoutOp by remember { mutableStateOf<Operation?>(null) }
    var payoutAmount by remember { mutableStateOf("") }
    var payoutRef by remember { mutableStateOf("") }
    var payoutInstitution by remember { mutableStateOf("") }
    var batchPaying by remember { mutableStateOf<SettlementBatch?>(null) }
    var batchPayAmount by remember { mutableStateOf("") }
    var batchPayRef by remember { mutableStateOf("") }
    var batchPayInstitution by remember { mutableStateOf("") }
    var batchPayKey by remember { mutableStateOf("") }

    val eligibleForBatch = operations.filter { it.status == OperationStatus.EN_LIQUIDACION }
    val eligibleForPayout = operations.filter { it.status == OperationStatus.EN_LIQUIDACION }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()), verticalArrangement = Arrangement.spacedBy(TcSpacing.Space04)) {
        item { Text("Liquidaciones", style = TcType.HeadingCompact02) }

        item {
            TcSection(title = "Pagos de destino (${payouts.size})") {
                TcCard {

                payouts.take(20).forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space01),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(formatMoneyShort(p.amount), style = TcType.Body01,
                                fontWeight = FontWeight.Medium)
                            Text("${p.operationId.take(13)} · ${formatInstant(p.paidAt)}",
                                style = TcType.Label01,
                                color = TcColor.TextSecondary)
                        }
                        Text(p.batchId?.let { "lote" } ?: "individual",
                            style = TcType.Label01)
                    }
                }
                if (payouts.isEmpty()) Text("Sin pagos registrados", style = TcType.Label01)
            
                }
            }
        }

        item {
            TcSection(title = "Operaciones en liquidación (${eligibleForPayout.size})") {
                TcCard {

                eligibleForPayout.forEach { op ->
                    Row(Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space02),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(op.id.take(13), style = TcType.Label01)
                            op.finalTargetAmount?.let { Text(formatMoneyShort(it), style = TcType.Body01) }
                        }
                        if (me.can(Capability.LIQUIDAR)) {
                            TcTextButton(onClick = {
                                payoutOp = op
                                payoutAmount = op.finalTargetAmount?.toPlainString() ?: ""
                            }) { Text("Pagar") }
                        }
                    }
                }
                if (eligibleForPayout.isEmpty()) Text("Ninguna operación en liquidación", style = TcType.Label01)
            
                }
            }
        }

        item {
            TcSection(title = "Lotes (${batches.size})") {
                TcCard {

                batches.forEach { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space02),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(b.id.take(13), style = TcType.Label01)
                            Text("${b.operationIds.size} operaciones · ${b.status.label}",
                                style = TcType.Label01)
                        }
                        if (me.can(Capability.LIQUIDAR) &&
                            (b.status == SettlementBatchStatus.CREADO || b.status == SettlementBatchStatus.COMPLETADO_CON_ERRORES)) {
                            TcTextButton(onClick = {
                                batchPaying = b
                                val opsInBatch = operations.filter { it.id in b.operationIds }
                                val total = opsInBatch.mapNotNull { it.finalTargetAmount }
                                    .reduceOrNull { acc, m -> acc + m }
                                batchPayAmount = total?.toPlainString() ?: ""
                                batchPayRef = ""
                                batchPayInstitution = ""
                                // Una clave por apertura del diálogo: los reintentos
                                // del mismo envío reutilizan los pagos ya registrados.
                                batchPayKey = "batchpay-${b.id}-${System.currentTimeMillis()}"
                            }) { Text("Registrar pago único") }
                        }
                    }
                }
                if (me.can(Capability.LIQUIDAR)) {
                    TcSecondaryButton(onClick = { showBatchCreate = true }, modifier = Modifier.padding(top = TcSpacing.Space02)) {
                        Text("Crear lote con seleccionadas")
                    }
                }
            
                }
            }
        }
    }

    // Selector de lote
    if (showBatchCreate) {
        AlertDialog(
            onDismissRequest = { showBatchCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Crear lote") },
            text = {
                Column {
                    operations.filter { it.status == OperationStatus.EN_LIQUIDACION }
                        .forEach { op ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = op.id in selectedOps,
                                    onCheckedChange = {
                                        selectedOps = if (it) selectedOps + op.id else selectedOps - op.id
                                    },
                                )
                                Text("${op.id.take(13)} — ${op.status.label}")
                            }
                        }
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = selectedOps.isNotEmpty(),
                    onClick = {
                        vm.run { settleUC.createBatch(me, selectedOps.toList(), null) }
                        selectedOps = emptySet()
                        showBatchCreate = false
                    },
                ) { Text("Crear") }
            },
            dismissButton = { TcTextButton(onClick = { showBatchCreate = false }) { Text("Cancelar") } },
        )
    }

    // Registrar pago individual
    payoutOp?.let { op ->
        AlertDialog(
            onDismissRequest = { payoutOp = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Registrar pago — ${op.id.take(13)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text("Monto final esperado: ${op.finalTargetAmount?.let { formatMoneyShort(it) } ?: "—"}",
                        style = TcType.Label01)
                    TcTextField(payoutAmount, { payoutAmount = it }, label = "Monto", singleLine = true)
                    TcTextField(payoutRef, { payoutRef = it }, label = "Referencia", singleLine = true)
                    TcTextField(payoutInstitution, { payoutInstitution = it }, label = "Institución", singleLine = true)
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = Money.parseOrNull(op.targetCurrencyCode, payoutAmount) != null &&
                        payoutRef.isNotBlank() && payoutInstitution.isNotBlank(),
                    onClick = {
                        val amount = Money.parseOrNull(op.targetCurrencyCode, payoutAmount) ?: return@TcTextButton
                        vm.run {
                            settleUC.registerPayout(
                                actor = me, operationId = op.id, amount = amount,
                                paidAt = System.currentTimeMillis(),
                                reference = payoutRef, institution = payoutInstitution,
                                idempotencyKey = "pay-${op.id}-${System.currentTimeMillis()}",
                            )
                        }
                        payoutOp = null
                    },
                ) { Text("Registrar pago") }
            },
            dismissButton = { TcTextButton(onClick = { payoutOp = null }) { Text("Cancelar") } },
        )
    }

    // Pago externo único del lote (PR-08)
    batchPaying?.let { batch ->
        val batchOps = operations.filter { it.id in batch.operationIds }
        val batchCurrency = batchOps.firstOrNull()?.targetCurrencyCode ?: ""
        val expectedTotal = batchOps.mapNotNull { it.finalTargetAmount }
            .reduceOrNull { acc, m -> acc + m }
        AlertDialog(
            onDismissRequest = { batchPaying = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Pago externo del lote") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text("Total esperado: ${expectedTotal?.let { formatMoneyShort(it) } ?: "—"}",
                        style = TcType.Label01)
                    Text("El importe debe ser exactamente la suma de las operaciones del lote.",
                        style = TcType.Label01,
                        color = TcColor.TextSecondary)
                    TcTextField(batchPayAmount, { batchPayAmount = it },
                        label = "Importe total ($batchCurrency)", singleLine = true)
                    TcTextField(batchPayRef, { batchPayRef = it },
                        label = "Referencia del pago", singleLine = true)
                    TcTextField(batchPayInstitution, { batchPayInstitution = it },
                        label = "Institución", singleLine = true)
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = Money.parseOrNull(batchCurrency, batchPayAmount) != null &&
                        batchPayRef.isNotBlank() && batchPayInstitution.isNotBlank(),
                    onClick = {
                        val amount = Money.parseOrNull(batchCurrency, batchPayAmount) ?: return@TcTextButton
                        vm.run {
                            settleUC.processBatch(
                                me, batch.id,
                                BatchPayment(
                                    amount = amount,
                                    paidAt = System.currentTimeMillis(),
                                    reference = batchPayRef.trim(),
                                    institution = batchPayInstitution.trim(),
                                    idempotencyKey = batchPayKey,
                                ),
                            )
                        }
                        batchPaying = null
                    },
                ) { Text("Registrar pago del lote") }
            },
            dismissButton = { TcTextButton(onClick = { batchPaying = null }) { Text("Cancelar") } },
        )
    }
}

// ── Caja ─────────────────────────────────────────────────────────────

@Composable
fun CajaScreen(vm: AppViewModel) {
    val movements by vm.movements.collectAsStateWithLifecycle()
    val closings by vm.closings.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    var balances by remember { mutableStateOf<Map<String, BigDecimal>>(emptyMap()) }
    var cpSummary by remember {
        mutableStateOf<List<com.tucambio.app.domain.model.CounterpartySummary>>(emptyList())
    }
    LaunchedEffect(movements.size) {
        balances = vm.balances()
        cpSummary = vm.cajaUC.counterpartySummary()
    }

    var showAdjustment by remember { mutableStateOf(false) }
    var showClose by remember { mutableStateOf(false) }
    var reopenTarget by remember { mutableStateOf<String?>(null) }
    var reverseTarget by remember { mutableStateOf<String?>(null) }
    var adjCurrency by remember { mutableStateOf("USD") }
    var adjAmount by remember { mutableStateOf("") }
    var adjDirection by remember { mutableStateOf(MovementDirection.INGRESO) }
    var adjReason by remember { mutableStateOf("") }

    val currencies by vm.currencies.collectAsStateWithLifecycle()

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()), verticalArrangement = Arrangement.spacedBy(TcSpacing.Space04)) {
        item { Text("Caja", style = TcType.HeadingCompact02) }
        item {
            TcSection(title = "Saldos por moneda (confirmados)") {
                TcCard {

                if (balances.isEmpty()) Text("Sin movimientos confirmados", style = TcType.Label01)
                balances.forEach { (code, v) ->
                    TcKvRow(code, v.setScale(8, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString())
                }
            
                }
            }
        }
        item {
            // G-CAJ-01/04, PR-19/20: saldos informativos por contraparte y
            // moneda, derivados de movimientos — nunca editables.
            TcSection(title = "Saldos por contraparte") {
                TcCard {

                if (cpSummary.isEmpty()) {
                    Text("Sin movimientos clasificados por contraparte",
                        style = TcType.Label01)
                }
                cpSummary.forEach { s ->
                    val sign = if (s.balance.signum() >= 0) "a favor" else "en contra"
                    Column(Modifier.padding(vertical = TcSpacing.Space01)) {
                        Text("${s.counterparty.name} · ${s.currencyCode}",
                            style = TcType.Body01)
                        Text(
                            "Saldo $sign: ${s.balance.setScale(2, RoundingMode.HALF_EVEN)}" +
                                " · pendiente ${s.pendingIn.subtract(s.pendingOut).setScale(2, RoundingMode.HALF_EVEN)}",
                            style = TcType.Label01,
                            color = TcColor.TextSecondary,
                        )
                    }
                }
            
                }
            }
        }
        item {
            TcSection(title = "Acciones") {
                TcCard {

                if (me.can(Capability.ADMINISTRAR)) {
                    TcPrimaryButton(onClick = { showAdjustment = true }) { Text("Registrar ajuste") }
                    TcSecondaryButton(onClick = { showClose = true }) { Text("Cerrar caja (snapshot)") }
                } else {
                    Text("Solo administradores pueden ajustar o cerrar cajaUC.", style = TcType.Label01)
                }
            
                }
            }
        }
        item {
            val unassociated by vm.unassociatedMovementsFlow.collectAsStateWithLifecycle()
            TcSection(title = "Movimientos sin operación (${unassociated.size})") {
                TcCard {

                if (unassociated.isEmpty()) {
                    Text("Todos los movimientos están asociados", style = TcType.Label01)
                }
                unassociated.take(20).forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space01),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${formatMoneyShort(m.amount)} · ${m.direction.label} · ${m.kind.label}",
                            style = TcType.Label01)
                        Text(m.status.label, style = TcType.Label01)
                    }
                }
            
                }
            }
        }
        item {
            TcSection(title = "Movimientos recientes (${movements.size})") {
                TcCard {

                movements.take(30).forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space01),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${formatMoneyShort(m.amount)} · ${m.direction.label} · ${m.kind.label}",
                            style = TcType.Label01)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.status.label, style = TcType.Label01)
                            if (me.can(Capability.ADMINISTRAR) &&
                                m.kind == MovementKind.AJUSTE &&
                                m.status == MovementStatus.CONFIRMADO &&
                                m.reference == null) {
                                TcTextButton(onClick = { reverseTarget = m.id }) { Text("Revertir") }
                            }
                        }
                    }
                }
            
                }
            }
        }
        item {
            TcSection(title = "Cierres (${closings.size})") {
                TcCard {

                closings.forEach { c ->
                    Column(Modifier.padding(vertical = TcSpacing.Space01)) {
                        Text("${formatInstant(c.closedAt)} — ${c.closedBy}: ${c.balancesSnapshot}",
                            style = TcType.Label01,
                            color = TcColor.TextSecondary)
                        c.totalsSnapshot?.let {
                            Text("Período: $it", style = TcType.Label01,
                                color = TcColor.TextSecondary)
                        }
                        if (c.isReopened) {
                            Text("REABIERTO ${formatInstant(c.reopenedAt!!)} por ${c.reopenedBy}: ${c.reopenReason}",
                                style = TcType.Label01,
                                color = TcColor.Error)
                        } else if (me.can(Capability.ADMINISTRAR)) {
                            TcTextButton(onClick = { reopenTarget = c.id }) { Text("Reabrir") }
                        }
                    }
                }
                if (closings.isEmpty()) Text("Sin cierres", style = TcType.Label01)
            
                }
            }
        }
    }

    if (showClose) {
        var note by remember { mutableStateOf("") }
        var forceReason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showClose = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Cerrar caja") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(note, { note = it },
                        label = "Nota (opcional)", modifier = Modifier.fillMaxWidth())
                    TcTextField(forceReason, { forceReason = it },
                        label = "Motivo para forzar con pendientes (opcional)",
                        modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                // ADR-011: el cierre forzado con pendientes es destructivo
                // y exige motivo; se presenta como acción de peligro.
                val close = {
                    vm.run { cajaUC.closeCaja(me, note.ifBlank { null },
                        forceReason.ifBlank { null }) }
                    showClose = false
                }
                if (forceReason.isNotBlank()) {
                    TcDangerButton(onClick = close) { Text("Cerrar forzado") }
                } else {
                    TcPrimaryButton(onClick = close) { Text("Cerrar") }
                }
            },
            dismissButton = { TcTextButton(onClick = { showClose = false }) { Text("Cancelar") } },
        )
    }

    reverseTarget?.let { id ->
        var reason by remember(id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reverseTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Revertir ajuste") },
            text = {
                TcTextField(reason, { reason = it },
                    label = "Motivo de la reversión", modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TcTextButton(enabled = reason.isNotBlank(), onClick = {
                    vm.run { cajaUC.reverseAdjustment(me, id, reason) }
                    reverseTarget = null
                }) { Text("Revertir") }
            },
            dismissButton = { TcTextButton(onClick = { reverseTarget = null }) { Text("Cancelar") } },
        )
    }

    reopenTarget?.let { id ->
        var reason by remember(id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reopenTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Reabrir cierre") },
            text = {
                TcTextField(reason, { reason = it },
                    label = "Motivo de la reapertura", modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TcTextButton(enabled = reason.isNotBlank(), onClick = {
                    vm.run { cajaUC.reopenCaja(me, id, reason) }
                    reopenTarget = null
                }) { Text("Reabrir") }
            },
            dismissButton = { TcTextButton(onClick = { reopenTarget = null }) { Text("Cancelar") } },
        )
    }

    if (showAdjustment) {
        AlertDialog(
            onDismissRequest = { showAdjustment = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Ajuste contable") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = adjCurrency == c.code, onClick = { adjCurrency = c.code })
                            Text(c.code)
                        }
                    }
                    TcTextField(adjAmount, { adjAmount = it }, label = "Monto", singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        TcFilterChip(selected = adjDirection == MovementDirection.INGRESO,
                            onClick = { adjDirection = MovementDirection.INGRESO }, label = "Ingreso")
                        TcFilterChip(selected = adjDirection == MovementDirection.EGRESO,
                            onClick = { adjDirection = MovementDirection.EGRESO }, label = "Egreso")
                    }
                    TcTextField(adjReason, { adjReason = it }, label = "Motivo (obligatorio)")
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = Money.parseOrNull(adjCurrency, adjAmount) != null && adjReason.isNotBlank(),
                    onClick = {
                        val m = Money.parseOrNull(adjCurrency, adjAmount) ?: return@TcTextButton
                        vm.run {
                            cajaUC.registerAdjustment(
                                me, adjCurrency, m, adjDirection, adjReason,
                                "adj-${System.currentTimeMillis()}",
                            )
                            balances = vm.balances()
                        }
                        showAdjustment = false
                    },
                ) { Text("Registrar") }
            },
            dismissButton = { TcTextButton(onClick = { showAdjustment = false }) { Text("Cancelar") } },
        )
    }
}

// ── Incidencias ──────────────────────────────────────────────────────

@Composable
fun IncidencesScreen(vm: AppViewModel) {
    val incidences by vm.incidences.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()), verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item { Text("Incidencias", style = TcType.HeadingCompact02) }
        items(incidences, key = { it.id }) { inc ->
            TcCard(Modifier.fillMaxWidth()) {
                Column(Modifier) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(inc.type.label, style = TcType.Heading01, fontWeight = FontWeight.SemiBold)
                        TcStatusChip(label = inc.status.label, color = tcStatusTone(inc.status.name))
                    }
                    Text(inc.description, style = TcType.Label01)
                    Text("${inc.entityType}:${inc.entityId.take(13)} · ${formatInstant(inc.createdAt)}",
                        style = TcType.Label01,
                        color = TcColor.TextSecondary)
                    inc.resolution?.let { Text("Resolución: $it", style = TcType.Label01) }
                    if (inc.status == IncidenceStatus.ABIERTA || inc.status == IncidenceStatus.EN_REVISION) {
                        Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                            TcTextButton(onClick = {
                                vm.run { incUC.transition(me, inc.id, IncidenceStatus.EN_REVISION, null) }
                            }) { Text("Revisar") }
                            TcTextButton(onClick = {
                                vm.run { incUC.transition(me, inc.id, IncidenceStatus.RESUELTA, "Resuelta manualmente") }
                            }) { Text("Resolver") }
                            TcTextButton(onClick = {
                                vm.run { incUC.transition(me, inc.id, IncidenceStatus.DESCARTADA, "Sin acción") }
                            }) { Text("Descartar") }
                        }
                    }
                }
            }
        }
    }
}

// ── Reportes e historial ─────────────────────────────────────────────

@Composable
fun ReportsScreen(vm: AppViewModel) {
    val operations by vm.operations.collectAsStateWithLifecycle()
    val movements by vm.movements.collectAsStateWithLifecycle()
    val payouts by produceState(initialValue = emptyList<PayoutRecord>()) {
        value = vm.payouts()
    }
    val incidences by vm.incidences.collectAsStateWithLifecycle()
    val closings by vm.closings.collectAsStateWithLifecycle()
    val unassociated by vm.unassociatedMovementsFlow.collectAsStateWithLifecycle()
    val balances by produceState(initialValue = emptyMap<String, BigDecimal>()) {
        value = vm.balances()
    }
    var tab by remember { mutableStateOf(0) }
    var currencyFilter by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var fromRaw by remember { mutableStateOf("") }
    var toRaw by remember { mutableStateOf("") }
    var csvToExport by remember { mutableStateOf("") }
    val context = LocalContext.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(csvToExport)
                } ?: error("No se pudo abrir el archivo de destino")
            }.onSuccess { vm.notify("CSV exportado") }
                .onFailure { vm.notify("No se pudo exportar: ${it.message}") }
        }
    }

    val from = fromRaw.toLongOrNull()
    val to = toRaw.toLongOrNull()
    fun inRange(timestamp: Long) = (from == null || timestamp >= from) && (to == null || timestamp <= to)
    val currency = currencyFilter.trim().uppercase().ifBlank { null }
    val q = query.trim().lowercase()
    fun matchesQuery(vararg fields: String?) =
        q.isEmpty() || fields.any { it?.lowercase()?.contains(q) == true }
    val filteredOperations = operations.filter {
        inRange(it.createdAt) && (currency == null || currency == it.sourceCurrencyCode || currency == it.targetCurrencyCode) &&
            matchesQuery(it.id, it.type.name, it.status.name, it.ownerId)
    }
    val filteredMovements = movements.filter {
        inRange(it.effectiveAt) && (currency == null || currency == it.currencyCode) &&
            matchesQuery(it.id, it.reference, it.counterpartyName, it.operationId, it.status.name)
    }
    val filteredPayouts = payouts.filter {
        inRange(it.paidAt) && (currency == null || currency == it.amount.currencyCode) &&
            matchesQuery(it.id, it.operationId, it.reference, it.batchId)
    }
    val filteredIncidences = incidences.filter {
        inRange(it.createdAt) &&
            matchesQuery(it.id, it.type.name, it.status.name, it.entityId, it.description)
    }
    val filteredClosings = closings.filter {
        inRange(it.closedAt) && matchesQuery(it.id, it.closedBy, it.note)
    }
    val filteredUnassociated = unassociated.filter {
        inRange(it.effectiveAt) && (currency == null || currency == it.currencyCode) &&
            matchesQuery(it.id, it.reference, it.counterpartyName)
    }

    fun exportCurrent() {
        csvToExport = when (tab) {
            0 -> ReportExport.operationsCsv(filteredOperations)
            1 -> ReportExport.movementsCsv(filteredMovements)
            2 -> ReportExport.payoutsCsv(filteredPayouts)
            3 -> ReportExport.incidencesCsv(filteredIncidences)
            4 -> ReportExport.closingsCsv(filteredClosings)
            else -> ReportExport.arqueoCsv(balances, filteredUnassociated)
        }
        val fileName = listOf("operaciones", "movimientos", "pagos", "incidencias",
            "cierres", "arqueo")[tab] + "-tucambio.csv"
        exportLauncher.launch(fileName)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin())) {
        Text("Reportes e historial", style = TcType.HeadingCompact02)
        Spacer(Modifier.height(TcSpacing.Space03))
        TabRow(selectedTabIndex = tab) {
            listOf("Operaciones", "Movimientos", "Pagos", "Incidencias", "Cierres", "Arqueo")
                .forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
        }
        TcTextField(query, { query = it },
            label = "Buscar (id, referencia, estado, ordenante…)",
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
            TcTextField(currencyFilter, { currencyFilter = it.take(12) },
                label = "Moneda (opcional)", modifier = Modifier.weight(1f), singleLine = true)
            TcPrimaryButton(onClick = { exportCurrent() }) { Text("Exportar CSV") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
            TcTextField(fromRaw, { fromRaw = it.filter(Char::isDigit) },
                label = "Desde epoch ms", modifier = Modifier.weight(1f), singleLine = true)
            TcTextField(toRaw, { toRaw = it.filter(Char::isDigit) },
                label = "Hasta epoch ms", modifier = Modifier.weight(1f), singleLine = true)
        }
        // Totales derivados del dominio (mismas cifras que el CSV exportado).
        val totalsText = when (tab) {
            0 -> {
                val byStatus = filteredOperations.groupingBy { it.status }.eachCount()
                    .entries.joinToString(" ") { "${it.key.label}:${it.value}" }
                "Ops: ${filteredOperations.size} — $byStatus"
            }
            1 -> ReportExport.confirmedNetByCurrency(filteredMovements).entries
                .joinToString(" ") { "${it.key}=${it.value.stripTrailingZeros().toPlainString()}" }
                .ifBlank { "Sin movimientos confirmados" }
            2 -> filteredPayouts.groupBy { it.amount.currencyCode }
                .mapValues { (_, l) -> l.fold(BigDecimal.ZERO) { a, p -> a + p.amount.amount } }
                .entries.joinToString(" ") { "${it.key}=${it.value.stripTrailingZeros().toPlainString()}" }
                .ifBlank { "Sin pagos" }
            3 -> "Incidencias: ${filteredIncidences.size} — abiertas " +
                filteredIncidences.count { it.status == IncidenceStatus.ABIERTA ||
                    it.status == IncidenceStatus.EN_REVISION }
            else -> ""
        }
        if (totalsText.isNotEmpty()) {
            Text(totalsText, style = TcType.Label01,
                color = TcColor.PrimaryAction)
        }
        Text("Filas: " + when (tab) {
            0 -> filteredOperations.size
            1 -> filteredMovements.size
            2 -> filteredPayouts.size
            3 -> filteredIncidences.size
            4 -> filteredClosings.size
            else -> filteredUnassociated.size
        }, style = TcType.Label01)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
            when (tab) {
                0 -> items(filteredOperations, key = { "op-${it.id}" }) { op -> TcOperationCard(op, {}) }
                1 -> items(filteredMovements, key = { "mov-${it.id}" }) { m -> TcMovementCard(m, {}) }
                2 -> items(filteredPayouts, key = { "pay-${it.id}" }) { p ->
                    TcCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${formatMoneyShort(p.amount)} → ${p.operationId.take(13)}")
                            Text(formatInstant(p.paidAt), style = TcType.Label01)
                        }
                    }
                }
                3 -> items(filteredIncidences, key = { "inc-${it.id}" }) { inc ->
                    TcCard(Modifier.fillMaxWidth()) {
                        Column(Modifier) {
                            Text("${inc.type.label} — ${inc.status.label}")
                            Text(inc.description, style = TcType.Label01)
                        }
                    }
                }
                4 -> items(filteredClosings, key = { "caja-${it.id}" }) { c ->
                    TcCard(Modifier.fillMaxWidth()) {
                        Column(Modifier) {
                            Text("${formatInstant(c.closedAt)} — ${c.closedBy}" +
                                (if (c.isReopened) " · REABIERTO" else ""))
                            Text("Saldos: ${c.balancesSnapshot}",
                                style = TcType.Label01)
                            c.totalsSnapshot?.let {
                                Text("Período: $it", style = TcType.Label01)
                            }
                        }
                    }
                }
                else -> {
                    item {
                        TcSection(title = "Saldos confirmados") {
                TcCard {

                            balances.forEach { (code, v) ->
                                TcKvRow(code, v.stripTrailingZeros().toPlainString())
                            }
                            if (balances.isEmpty()) {
                                Text("Sin movimientos confirmados",
                                    style = TcType.Label01)
                            }
                        
                }
            }
                    }
                    items(filteredUnassociated, key = { "una-${it.id}" }) { m ->
                        TcCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${formatMoneyShort(m.amount)} · ${m.direction.label} · ${m.kind.label}",
                                    style = TcType.Label01)
                                Text(m.status.label, style = TcType.Label01)
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun EvidencesScreen(vm: AppViewModel) {
    val evidences by vm.evidences.collectAsStateWithLifecycle()
    val evidenceFile by vm.evidenceFile.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    var previewEvidenceId by remember { mutableStateOf<String?>(null) }
    var ocrEvidenceId by remember { mutableStateOf<String?>(null) }
    var ocrText by remember { mutableStateOf("") }
    val shared by vm.sharedImage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingCaptureFile by remember { mutableStateOf<File?>(null) }
    val me = profile ?: return

    suspend fun registerEvidenceBytes(
        bytes: ByteArray, fileName: String, mimeType: String,
        kind: EvidenceKind = EvidenceKind.COMPROBANTE_BANCARIO,
    ) {
        vm.run {
            evUC.registerEvidence(
                actor = me, kind = kind, fileName = fileName,
                mimeType = mimeType, bytes = bytes,
            )
            notify("Evidencia registrada")
        }
    }

    // G-EVI-02: imagen compartida (WhatsApp u otra app) → registro local.
    val sharedPreview by produceState<android.graphics.Bitmap?>(null, shared?.uri) {
        value = shared?.let { img ->
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(img.uri)
                    ?.use { EvidenceImages.decode(it.readBytes()) }
            }
        }
    }

    // Adjuntar: archivo del dispositivo o captura con la cámara.
    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { u ->
            scope.launch {
                val bytes = context.contentResolver.openInputStream(u)
                    ?.use { it.readBytes() }
                val mime = context.contentResolver.getType(u) ?: "application/octet-stream"
                val name = u.lastPathSegment ?: "evidencia"
                if (bytes != null) registerEvidenceBytes(bytes, name, mime)
            }
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        if (ok) pendingCaptureFile?.let { file ->
            scope.launch {
                registerEvidenceBytes(
                    file.readBytes(), file.name, "image/jpeg", EvidenceKind.CAPTURA,
                )
            }
        }
        pendingCaptureFile = null
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()), verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item { Text("Evidencias", style = TcType.HeadingCompact02) }

        // Imagen compartida pendiente de registrar (G-EVI-02).
        shared?.let { img ->
            item {
                TcSection(title = "Imagen compartida") {
                TcCard {

                    Text(img.displayName, style = TcType.Label01)
                    sharedPreview?.let {
                        Image(it.asImageBitmap(), contentDescription = "Imagen compartida",
                            modifier = Modifier.fillMaxWidth().heightIn(max = TcSpacing.Space13 + TcSpacing.Space10 + TcSpacing.Space09))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                        TcPrimaryButton(onClick = {
                            scope.launch {
                                val bytes = context.contentResolver.openInputStream(img.uri)
                                    ?.use { it.readBytes() }
                                if (bytes != null) {
                                    registerEvidenceBytes(bytes, img.displayName, img.mimeType)
                                }
                                vm.clearSharedImage()
                            }
                        }) { Text("Registrar") }
                        TcSecondaryButton(onClick = {
                            scope.launch {
                                val bytes = context.contentResolver.openInputStream(img.uri)
                                    ?.use { it.readBytes() }
                                val cropped = bytes?.let { EvidenceImages.squareCenterCropJpeg(it) }
                                if (cropped != null) {
                                    val base = img.displayName
                                        .replace(Regex("\\.[^.]+$"), "")
                                    registerEvidenceBytes(
                                        cropped, "$base-crop.jpg", "image/jpeg",
                                    )
                                } else {
                                    vm.notify("No se pudo recortar la imagen")
                                }
                                vm.clearSharedImage()
                            }
                        }) { Text("Recorte 1:1") }
                        TcTextButton(onClick = { vm.clearSharedImage() }) { Text("Descartar") }
                    }
                
                }
            }
            }
        }

        item {
            TcSection(title = "Nueva evidencia") {
                TcCard {

                Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcSecondaryButton(onClick = {
                        pickLauncher.launch(arrayOf("image/*", "application/pdf"))
                    }) { Text("Elegir archivo") }
                    TcSecondaryButton(onClick = {
                        val dir = File(context.cacheDir, "share").apply { mkdirs() }
                        val file = File(dir, "capture-${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(
                            context, "${context.packageName}.fileprovider", file,
                        )
                        pendingCaptureFile = file
                        cameraLauncher.launch(uri)
                    }) { Text("Tomar foto") }
                }
            
                }
            }
        }
        items(evidences, key = { it.id }) { e ->
            TcCard(Modifier.fillMaxWidth()) {
                Column(Modifier) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(e.fileName, style = TcType.Heading01, fontWeight = FontWeight.SemiBold)
                        TcStatusChip(label = e.reviewStatus.label, color = tcStatusTone(e.reviewStatus.name))
                    }
                    Text("${e.kind.label} · ${e.mimeType} · ${e.sizeBytes / 1024} KB",
                        style = TcType.Label01)
                    e.operationId?.let { Text("Op: ${it.take(13)}", style = TcType.Label01) }
                    e.movementId?.let { Text("Mov: ${it.take(13)}", style = TcType.Label01) }
                    e.reviewNote?.let { Text("Nota: $it", style = TcType.Label01) }
                    TcTextButton(onClick = {
                        previewEvidenceId = e.id
                        vm.loadEvidenceFile(e)
                    }) { Text("Vista previa") }
                    if (e.mimeType.startsWith("image/")) {
                        TcTextButton(onClick = {
                            ocrEvidenceId = e.id
                            ocrText = "Procesando OCR..."
                            vm.run {
                                val bytes = evUC.readFile(e)
                                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    ?: error("No se pudo decodificar la imagen")
                                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
                                    }
                                    ocrText = result.text
                                    notify("OCR terminado: revisa manualmente el texto detectado")
                                } finally {
                                    recognizer.close()
                                }
                            }
                        }) { Text("Reconocer texto (OCR)") }
                    }
                    if (ocrEvidenceId == e.id) {
                        TcTextField(
                            value = ocrText,
                            onValueChange = { ocrText = it },
                            label = "Texto OCR — revisar manualmente",
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                        )
                        Text("El OCR solo propone texto. No modifica el monto, la fecha ni confirma el movimiento.",
                            style = TcType.Label01,
                            color = TcColor.TextSecondary)
                        // D12/ADR-012: sugerencias estructuradas editables;
                        // nunca se aplican solas al movimiento.
                        val parsed = remember(ocrText) {
                            com.tucambio.app.domain.service.OcrSuggestions.parse(ocrText)
                        }
                        if (!parsed.isEmpty) {
                            Text("Sugerencias detectadas (editables, no aplicadas):",
                                style = TcType.Label01)
                            var sugAmount by remember(ocrText) {
                                mutableStateOf(parsed.amount?.toPlainString() ?: "")
                            }
                            var sugDate by remember(ocrText) {
                                mutableStateOf(parsed.dateIso ?: "")
                            }
                            var sugRef by remember(ocrText) {
                                mutableStateOf(parsed.reference ?: "")
                            }
                            var sugInst by remember(ocrText) {
                                mutableStateOf(parsed.institution ?: "")
                            }
                            TcTextField(sugAmount, { sugAmount = it },
                                label = "Monto sugerido" + (parsed.currencyCode?.let { " ($it)" } ?: ""),
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                            TcTextField(sugDate, { sugDate = it },
                                label = "Fecha sugerida (AAAA-MM-DD)",
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                            TcTextField(sugRef, { sugRef = it },
                                label = "Referencia sugerida",
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                            TcTextField(sugInst, { sugInst = it },
                                label = "Institución sugerida",
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                        }
                    }
                    if (previewEvidenceId == e.id) {
                        val bitmap = remember(evidenceFile, e.id) {
                            evidenceFile?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                        }
                        bitmap?.let {
                            Image(it.asImageBitmap(), contentDescription = "Vista previa de evidencia",
                                modifier = Modifier.fillMaxWidth().heightIn(max = TcSpacing.Space13 + TcSpacing.Space12 + TcSpacing.Space10))
                        } ?: Text("Archivo almacenado localmente. La vista previa de este tipo de archivo no está disponible.",
                            style = TcType.Label01)
                    }
                    if (me.can(Capability.VERIFICAR)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                            if (e.reviewStatus == EvidenceReviewStatus.PRESENTADA) {
                                TcTextButton(onClick = {
                                    vm.run { evUC.review(me, e.id, EvidenceReviewStatus.EN_REVISION, null) }
                                }) { Text("Revisar") }
                            }
                            if (e.reviewStatus == EvidenceReviewStatus.EN_REVISION) {
                                TcTextButton(onClick = {
                                    vm.run { evUC.review(me, e.id, EvidenceReviewStatus.VALIDA, null) }
                                }) { Text("Válida") }
                                TcTextButton(onClick = {
                                    vm.run { evUC.review(me, e.id, EvidenceReviewStatus.OBSERVADA, "Observada en revisión") }
                                }) { Text("Observar") }
                            }
                        }
                    }
                }
            }
        }
    }
}
