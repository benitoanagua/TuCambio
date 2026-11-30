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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.*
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

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Liquidaciones", style = MaterialTheme.typography.headlineSmall) }

        item {
            SectionCard("Pagos de destino (${payouts.size})") {
                payouts.take(20).forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(formatMoneyShort(p.amount), style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium)
                            Text("${p.operationId.take(13)} · ${formatInstant(p.paidAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(p.batchId?.let { "lote" } ?: "individual",
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (payouts.isEmpty()) Text("Sin pagos registrados", style = MaterialTheme.typography.bodySmall)
            }
        }

        item {
            SectionCard("Operaciones en liquidación (${eligibleForPayout.size})") {
                eligibleForPayout.forEach { op ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(op.id.take(13), style = MaterialTheme.typography.bodySmall)
                            op.finalTargetAmount?.let { Text(formatMoneyShort(it), style = MaterialTheme.typography.bodyMedium) }
                        }
                        if (me.can(Capability.LIQUIDAR)) {
                            TextButton(onClick = {
                                payoutOp = op
                                payoutAmount = op.finalTargetAmount?.toPlainString() ?: ""
                            }) { Text("Pagar") }
                        }
                    }
                }
                if (eligibleForPayout.isEmpty()) Text("Ninguna operación en liquidación", style = MaterialTheme.typography.bodySmall)
            }
        }

        item {
            SectionCard("Lotes (${batches.size})") {
                batches.forEach { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(b.id.take(13), style = MaterialTheme.typography.bodySmall)
                            Text("${b.operationIds.size} operaciones · ${b.status.label}",
                                style = MaterialTheme.typography.labelSmall)
                        }
                        if (me.can(Capability.LIQUIDAR) &&
                            (b.status == SettlementBatchStatus.CREADO || b.status == SettlementBatchStatus.COMPLETADO_CON_ERRORES)) {
                            TextButton(onClick = {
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
                    OutlinedButton(onClick = { showBatchCreate = true }, modifier = Modifier.padding(top = 4.dp)) {
                        Text("Crear lote con seleccionadas")
                    }
                }
            }
        }
    }

    // Selector de lote
    if (showBatchCreate) {
        AlertDialog(
            onDismissRequest = { showBatchCreate = false },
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
                TextButton(
                    enabled = selectedOps.isNotEmpty(),
                    onClick = {
                        vm.run { settleUC.createBatch(me, selectedOps.toList(), null) }
                        selectedOps = emptySet()
                        showBatchCreate = false
                    },
                ) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showBatchCreate = false }) { Text("Cancelar") } },
        )
    }

    // Registrar pago individual
    payoutOp?.let { op ->
        AlertDialog(
            onDismissRequest = { payoutOp = null },
            title = { Text("Registrar pago — ${op.id.take(13)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Monto final esperado: ${op.finalTargetAmount?.let { formatMoneyShort(it) } ?: "—"}",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(payoutAmount, { payoutAmount = it }, label = { Text("Monto") }, singleLine = true)
                    OutlinedTextField(payoutRef, { payoutRef = it }, label = { Text("Referencia") }, singleLine = true)
                    OutlinedTextField(payoutInstitution, { payoutInstitution = it }, label = { Text("Institución") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = Money.parseOrNull(op.targetCurrencyCode, payoutAmount) != null &&
                        payoutRef.isNotBlank() && payoutInstitution.isNotBlank(),
                    onClick = {
                        val amount = Money.parseOrNull(op.targetCurrencyCode, payoutAmount) ?: return@TextButton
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
            dismissButton = { TextButton(onClick = { payoutOp = null }) { Text("Cancelar") } },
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
            title = { Text("Pago externo del lote") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Total esperado: ${expectedTotal?.let { formatMoneyShort(it) } ?: "—"}",
                        style = MaterialTheme.typography.bodySmall)
                    Text("El importe debe ser exactamente la suma de las operaciones del lote.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(batchPayAmount, { batchPayAmount = it },
                        label = { Text("Importe total ($batchCurrency)") }, singleLine = true)
                    OutlinedTextField(batchPayRef, { batchPayRef = it },
                        label = { Text("Referencia del pago") }, singleLine = true)
                    OutlinedTextField(batchPayInstitution, { batchPayInstitution = it },
                        label = { Text("Institución") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = Money.parseOrNull(batchCurrency, batchPayAmount) != null &&
                        batchPayRef.isNotBlank() && batchPayInstitution.isNotBlank(),
                    onClick = {
                        val amount = Money.parseOrNull(batchCurrency, batchPayAmount) ?: return@TextButton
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
            dismissButton = { TextButton(onClick = { batchPaying = null }) { Text("Cancelar") } },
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

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Caja", style = MaterialTheme.typography.headlineSmall) }
        item {
            SectionCard("Saldos por moneda (confirmados)") {
                if (balances.isEmpty()) Text("Sin movimientos confirmados", style = MaterialTheme.typography.bodySmall)
                balances.forEach { (code, v) ->
                    KvRow(code, v.setScale(8, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString())
                }
            }
        }
        item {
            // G-CAJ-01/04, PR-19/20: saldos informativos por contraparte y
            // moneda, derivados de movimientos — nunca editables.
            SectionCard("Saldos por contraparte") {
                if (cpSummary.isEmpty()) {
                    Text("Sin movimientos clasificados por contraparte",
                        style = MaterialTheme.typography.bodySmall)
                }
                cpSummary.forEach { s ->
                    val sign = if (s.balance.signum() >= 0) "a favor" else "en contra"
                    Column(Modifier.padding(vertical = 2.dp)) {
                        Text("${s.counterparty.name} · ${s.currencyCode}",
                            style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Saldo $sign: ${s.balance.setScale(2, RoundingMode.HALF_EVEN)}" +
                                " · pendiente ${s.pendingIn.subtract(s.pendingOut).setScale(2, RoundingMode.HALF_EVEN)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item {
            SectionCard("Acciones") {
                if (me.can(Capability.ADMINISTRAR)) {
                    Button(onClick = { showAdjustment = true }) { Text("Registrar ajuste") }
                    OutlinedButton(onClick = { showClose = true }) { Text("Cerrar caja (snapshot)") }
                } else {
                    Text("Solo administradores pueden ajustar o cerrar cajaUC.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            val unassociated by vm.unassociatedMovementsFlow.collectAsStateWithLifecycle()
            SectionCard("Movimientos sin operación (${unassociated.size})") {
                if (unassociated.isEmpty()) {
                    Text("Todos los movimientos están asociados", style = MaterialTheme.typography.bodySmall)
                }
                unassociated.take(20).forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${formatMoneyShort(m.amount)} · ${m.direction.label} · ${m.kind.label}",
                            style = MaterialTheme.typography.bodySmall)
                        Text(m.status.label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item {
            SectionCard("Movimientos recientes (${movements.size})") {
                movements.take(30).forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${formatMoneyShort(m.amount)} · ${m.direction.label} · ${m.kind.label}",
                            style = MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.status.label, style = MaterialTheme.typography.labelSmall)
                            if (me.can(Capability.ADMINISTRAR) &&
                                m.kind == MovementKind.AJUSTE &&
                                m.status == MovementStatus.CONFIRMADO &&
                                m.reference == null) {
                                TextButton(onClick = { reverseTarget = m.id }) { Text("Revertir") }
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionCard("Cierres (${closings.size})") {
                closings.forEach { c ->
                    Column(Modifier.padding(vertical = 2.dp)) {
                        Text("${formatInstant(c.closedAt)} — ${c.closedBy}: ${c.balancesSnapshot}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        c.totalsSnapshot?.let {
                            Text("Período: $it", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (c.isReopened) {
                            Text("REABIERTO ${formatInstant(c.reopenedAt!!)} por ${c.reopenedBy}: ${c.reopenReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error)
                        } else if (me.can(Capability.ADMINISTRAR)) {
                            TextButton(onClick = { reopenTarget = c.id }) { Text("Reabrir") }
                        }
                    }
                }
                if (closings.isEmpty()) Text("Sin cierres", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (showClose) {
        var note by remember { mutableStateOf("") }
        var forceReason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showClose = false },
            title = { Text("Cerrar caja") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(note, { note = it },
                        label = { Text("Nota (opcional)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(forceReason, { forceReason = it },
                        label = { Text("Motivo para forzar con pendientes (opcional)") },
                        modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.run { cajaUC.closeCaja(me, note.ifBlank { null },
                        forceReason.ifBlank { null }) }
                    showClose = false
                }) { Text("Cerrar") }
            },
            dismissButton = { TextButton(onClick = { showClose = false }) { Text("Cancelar") } },
        )
    }

    reverseTarget?.let { id ->
        var reason by remember(id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reverseTarget = null },
            title = { Text("Revertir ajuste") },
            text = {
                OutlinedTextField(reason, { reason = it },
                    label = { Text("Motivo de la reversión") }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(enabled = reason.isNotBlank(), onClick = {
                    vm.run { cajaUC.reverseAdjustment(me, id, reason) }
                    reverseTarget = null
                }) { Text("Revertir") }
            },
            dismissButton = { TextButton(onClick = { reverseTarget = null }) { Text("Cancelar") } },
        )
    }

    reopenTarget?.let { id ->
        var reason by remember(id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reopenTarget = null },
            title = { Text("Reabrir cierre") },
            text = {
                OutlinedTextField(reason, { reason = it },
                    label = { Text("Motivo de la reapertura") }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(enabled = reason.isNotBlank(), onClick = {
                    vm.run { cajaUC.reopenCaja(me, id, reason) }
                    reopenTarget = null
                }) { Text("Reabrir") }
            },
            dismissButton = { TextButton(onClick = { reopenTarget = null }) { Text("Cancelar") } },
        )
    }

    if (showAdjustment) {
        AlertDialog(
            onDismissRequest = { showAdjustment = false },
            title = { Text("Ajuste contable") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = adjCurrency == c.code, onClick = { adjCurrency = c.code })
                            Text(c.code)
                        }
                    }
                    OutlinedTextField(adjAmount, { adjAmount = it }, label = { Text("Monto") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = adjDirection == MovementDirection.INGRESO,
                            onClick = { adjDirection = MovementDirection.INGRESO }, label = { Text("Ingreso") })
                        FilterChip(selected = adjDirection == MovementDirection.EGRESO,
                            onClick = { adjDirection = MovementDirection.EGRESO }, label = { Text("Egreso") })
                    }
                    OutlinedTextField(adjReason, { adjReason = it }, label = { Text("Motivo (obligatorio)") })
                }
            },
            confirmButton = {
                TextButton(
                    enabled = Money.parseOrNull(adjCurrency, adjAmount) != null && adjReason.isNotBlank(),
                    onClick = {
                        val m = Money.parseOrNull(adjCurrency, adjAmount) ?: return@TextButton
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
            dismissButton = { TextButton(onClick = { showAdjustment = false }) { Text("Cancelar") } },
        )
    }
}

// ── Incidencias ──────────────────────────────────────────────────────

@Composable
fun IncidencesScreen(vm: AppViewModel) {
    val incidences by vm.incidences.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Incidencias", style = MaterialTheme.typography.headlineSmall) }
        items(incidences, key = { it.id }) { inc ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(inc.type.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        StatusChip(inc.status.name, inc.status.label)
                    }
                    Text(inc.description, style = MaterialTheme.typography.bodySmall)
                    Text("${inc.entityType}:${inc.entityId.take(13)} · ${formatInstant(inc.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    inc.resolution?.let { Text("Resolución: $it", style = MaterialTheme.typography.bodySmall) }
                    if (inc.status == IncidenceStatus.ABIERTA || inc.status == IncidenceStatus.EN_REVISION) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                vm.run { incUC.transition(me, inc.id, IncidenceStatus.EN_REVISION, null) }
                            }) { Text("Revisar") }
                            TextButton(onClick = {
                                vm.run { incUC.transition(me, inc.id, IncidenceStatus.RESUELTA, "Resuelta manualmente") }
                            }) { Text("Resolver") }
                            TextButton(onClick = {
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

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Reportes e historial", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        TabRow(selectedTabIndex = tab) {
            listOf("Operaciones", "Movimientos", "Pagos", "Incidencias", "Cierres", "Arqueo")
                .forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
        }
        OutlinedTextField(query, { query = it },
            label = { Text("Buscar (id, referencia, estado, ordenante…)") },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(currencyFilter, { currencyFilter = it.take(12) },
                label = { Text("Moneda (opcional)") }, modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = { exportCurrent() }) { Text("Exportar CSV") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(fromRaw, { fromRaw = it.filter(Char::isDigit) },
                label = { Text("Desde epoch ms") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(toRaw, { toRaw = it.filter(Char::isDigit) },
                label = { Text("Hasta epoch ms") }, modifier = Modifier.weight(1f), singleLine = true)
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
            Text(totalsText, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary)
        }
        Text("Filas: " + when (tab) {
            0 -> filteredOperations.size
            1 -> filteredMovements.size
            2 -> filteredPayouts.size
            3 -> filteredIncidences.size
            4 -> filteredClosings.size
            else -> filteredUnassociated.size
        }, style = MaterialTheme.typography.labelSmall)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (tab) {
                0 -> items(filteredOperations, key = { "op-${it.id}" }) { op -> OperationRow(op) {} }
                1 -> items(filteredMovements, key = { "mov-${it.id}" }) { m -> MovementRow(m) {} }
                2 -> items(filteredPayouts, key = { "pay-${it.id}" }) { p ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${formatMoneyShort(p.amount)} → ${p.operationId.take(13)}")
                            Text(formatInstant(p.paidAt), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                3 -> items(filteredIncidences, key = { "inc-${it.id}" }) { inc ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text("${inc.type.label} — ${inc.status.label}")
                            Text(inc.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                4 -> items(filteredClosings, key = { "caja-${it.id}" }) { c ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text("${formatInstant(c.closedAt)} — ${c.closedBy}" +
                                (if (c.isReopened) " · REABIERTO" else ""))
                            Text("Saldos: ${c.balancesSnapshot}",
                                style = MaterialTheme.typography.labelSmall)
                            c.totalsSnapshot?.let {
                                Text("Período: $it", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                else -> {
                    item {
                        SectionCard("Saldos confirmados") {
                            balances.forEach { (code, v) ->
                                KvRow(code, v.stripTrailingZeros().toPlainString())
                            }
                            if (balances.isEmpty()) {
                                Text("Sin movimientos confirmados",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    items(filteredUnassociated, key = { "una-${it.id}" }) { m ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${formatMoneyShort(m.amount)} · ${m.direction.label} · ${m.kind.label}",
                                    style = MaterialTheme.typography.bodySmall)
                                Text(m.status.label, style = MaterialTheme.typography.labelSmall)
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

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Evidencias", style = MaterialTheme.typography.headlineSmall) }

        // Imagen compartida pendiente de registrar (G-EVI-02).
        shared?.let { img ->
            item {
                SectionCard("Imagen compartida") {
                    Text(img.displayName, style = MaterialTheme.typography.bodySmall)
                    sharedPreview?.let {
                        Image(it.asImageBitmap(), contentDescription = "Imagen compartida",
                            modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = {
                            scope.launch {
                                val bytes = context.contentResolver.openInputStream(img.uri)
                                    ?.use { it.readBytes() }
                                if (bytes != null) {
                                    registerEvidenceBytes(bytes, img.displayName, img.mimeType)
                                }
                                vm.clearSharedImage()
                            }
                        }) { Text("Registrar") }
                        OutlinedButton(onClick = {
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
                        TextButton(onClick = { vm.clearSharedImage() }) { Text("Descartar") }
                    }
                }
            }
        }

        item {
            SectionCard("Nueva evidencia") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        pickLauncher.launch(arrayOf("image/*", "application/pdf"))
                    }) { Text("Elegir archivo") }
                    OutlinedButton(onClick = {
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
        items(evidences, key = { it.id }) { e ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(e.fileName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        StatusChip(e.reviewStatus.name, e.reviewStatus.label)
                    }
                    Text("${e.kind.label} · ${e.mimeType} · ${e.sizeBytes / 1024} KB",
                        style = MaterialTheme.typography.bodySmall)
                    e.operationId?.let { Text("Op: ${it.take(13)}", style = MaterialTheme.typography.labelSmall) }
                    e.movementId?.let { Text("Mov: ${it.take(13)}", style = MaterialTheme.typography.labelSmall) }
                    e.reviewNote?.let { Text("Nota: $it", style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = {
                        previewEvidenceId = e.id
                        vm.loadEvidenceFile(e)
                    }) { Text("Vista previa") }
                    if (e.mimeType.startsWith("image/")) {
                        TextButton(onClick = {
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
                        OutlinedTextField(
                            value = ocrText,
                            onValueChange = { ocrText = it },
                            label = { Text("Texto OCR — revisar manualmente") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                        )
                        Text("El OCR solo propone texto. No modifica el monto, la fecha ni confirma el movimiento.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // D12/ADR-012: sugerencias estructuradas editables;
                        // nunca se aplican solas al movimiento.
                        val parsed = remember(ocrText) {
                            com.tucambio.app.domain.service.OcrSuggestions.parse(ocrText)
                        }
                        if (!parsed.isEmpty) {
                            Text("Sugerencias detectadas (editables, no aplicadas):",
                                style = MaterialTheme.typography.labelMedium)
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
                            OutlinedTextField(sugAmount, { sugAmount = it },
                                label = { Text("Monto sugerido${parsed.currencyCode?.let { " ($it)" } ?: ""}") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(sugDate, { sugDate = it },
                                label = { Text("Fecha sugerida (AAAA-MM-DD)") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(sugRef, { sugRef = it },
                                label = { Text("Referencia sugerida") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(sugInst, { sugInst = it },
                                label = { Text("Institución sugerida") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true)
                        }
                    }
                    if (previewEvidenceId == e.id) {
                        val bitmap = remember(evidenceFile, e.id) {
                            evidenceFile?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                        }
                        bitmap?.let {
                            Image(it.asImageBitmap(), contentDescription = "Vista previa de evidencia",
                                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp))
                        } ?: Text("Archivo almacenado localmente. La vista previa de este tipo de archivo no está disponible.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (me.can(Capability.VERIFICAR)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (e.reviewStatus == EvidenceReviewStatus.PRESENTADA) {
                                TextButton(onClick = {
                                    vm.run { evUC.review(me, e.id, EvidenceReviewStatus.EN_REVISION, null) }
                                }) { Text("Revisar") }
                            }
                            if (e.reviewStatus == EvidenceReviewStatus.EN_REVISION) {
                                TextButton(onClick = {
                                    vm.run { evUC.review(me, e.id, EvidenceReviewStatus.VALIDA, null) }
                                }) { Text("Válida") }
                                TextButton(onClick = {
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
