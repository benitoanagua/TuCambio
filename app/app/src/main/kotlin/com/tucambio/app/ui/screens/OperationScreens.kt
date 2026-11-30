package com.tucambio.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.application.rounding
import com.tucambio.app.ui.*
import kotlinx.coroutines.launch

// ── Lista de operaciones ─────────────────────────────────────────────

@Composable
fun OperationsScreen(vm: AppViewModel, onOpen: (String) -> Unit, onCreate: () -> Unit) {
    val operations by vm.operations.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf<OperationStatus?>(null) }
    val me = profile

    val visible = operations.filter { filter == null || it.status == filter }
        .let { list ->
            if (me?.role == Role.SOCIO) list.filter { it.ownerId == me.id } else list
        }

    Scaffold(
        floatingActionButton = {
            if (me?.can(Capability.OPERAR) == true) {
                FloatingActionButton(onClick = onCreate) { Icon(Icons.Default.Add, "Nueva operación") }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text("Operaciones", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("Todas") })
                OperationStatus.entries.forEach { s ->
                    FilterChip(selected = filter == s, onClick = { filter = if (filter == s) null else s },
                        label = { Text(s.label) })
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible, key = { it.id }) { op ->
                    OperationRow(op, onClick = { onOpen(op.id) })
                }
            }
        }
    }
}

@Composable
fun OperationRow(op: Operation, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(op.id.take(13), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                StatusChip(op.status.name, op.status.label)
            }
            Spacer(Modifier.height(4.dp))
            Text("${op.type.label}: ${formatMoneyShort(op.requestedAmount)} → ${op.targetCurrencyCode}",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            op.finalTargetAmount?.let {
                Text("Final: ${formatMoneyShort(it)}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ── Crear operación ──────────────────────────────────────────────────

@Composable
fun OperationCreateScreen(vm: AppViewModel, onDone: () -> Unit) {
    val pairs by vm.pairs.collectAsStateWithLifecycle()
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return

    var type by remember { mutableStateOf(CommercialType.COMPRA) }
    var pairId by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var estimate by remember { mutableStateOf<Money?>(null) }
    var availabilityIssues by remember {
        mutableStateOf<List<com.tucambio.app.domain.service.AvailabilityEvaluator.Issue>>(emptyList())
    }
    var submitting by remember { mutableStateOf(false) }
    // Una clave por entrada al formulario: los reintentos del mismo envío
    // devuelven la misma operación en lugar de duplicarla (G-OPS-03).
    val creationKey = remember { java.util.UUID.randomUUID().toString() }
    val scope = rememberCoroutineScope()

    val selectedPair = pairs.firstOrNull { it.id == pairId }
    val expectedSource = selectedPair?.let {
        when (type) { CommercialType.COMPRA -> it.baseCurrencyCode; CommercialType.VENTA -> it.quoteCurrencyCode }
    }

    LaunchedEffect(type, pairId, amount) {
        estimate = null
        availabilityIssues = emptyList()
        val p = selectedPair ?: return@LaunchedEffect
        val src = expectedSource ?: return@LaunchedEffect
        val m = Money.parseOrNull(src, amount) ?: return@LaunchedEffect
        estimate = vm.rateUC.estimate(p, m, vm.settings.value.rounding()) { code ->
            currencies.firstOrNull { it.code == code }?.decimalPlaces ?: 2
        }?.first
        availabilityIssues = vm.opUC.checkAvailability(
            type, p.id, src, p.other(src), m, actorId = me.id,
        )
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Nueva operación", style = MaterialTheme.typography.headlineSmall) }
        item {
            SectionCard("Tipo") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CommercialType.entries.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                    }
                }
            }
        }
        item {
            SectionCard("Par de monedas") {
                pairs.filter { it.enabled }.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.baseCurrencyCode} / ${p.quoteCurrencyCode}",
                            style = MaterialTheme.typography.bodyLarge)
                        RadioButton(selected = pairId == p.id, onClick = { pairId = p.id })
                    }
                }
            }
        }
        item {
            SectionCard("Monto") {
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it },
                    label = { Text("Monto en ${expectedSource ?: "moneda origen"}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                estimate?.let {
                    Text("Estimación: ${formatMoneyShort(it)} (sujeta a tasa vigente al verificar)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Disponibilidad por dimensión (G-MON-04): se avisa, no se bloquea
                // (la política de bloqueo sigue pendiente de D05/P19/P20).
                availabilityIssues.forEach { issue ->
                    Text("⚠ ${issue.dimension.label}: ${issue.reason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item {
            Button(
                enabled = pairId != null && !submitting &&
                    Money.parseOrNull(expectedSource ?: "", amount) != null,
                onClick = {
                    val p = selectedPair ?: return@Button
                    val src = expectedSource ?: return@Button
                    val m = Money.parseOrNull(src, amount) ?: return@Button
                    submitting = true
                    vm.run {
                        opUC.createOperation(
                            me, type, p.id, src, p.other(src), m,
                            idempotencyKey = creationKey,
                        )
                    }
                    onDone()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (submitting) "Creando…" else "Crear operación") }
        }
    }
}

// ── Detalle de operación ─────────────────────────────────────────────

@Composable
fun OperationDetailScreen(vm: AppViewModel, operationId: String) {
    val operations by vm.operations.collectAsStateWithLifecycle()
    val movements by vm.movements.collectAsStateWithLifecycle()
    val evidences by vm.evidences.collectAsStateWithLifecycle()
    val incidences by vm.incidences.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    val op = operations.firstOrNull { it.id == operationId } ?: return

    val opMovements = movements.filter { it.operationId == op.id }
    val opEvidences = evidences.filter { it.operationId == op.id || it.movementId in opMovements.map { it.id } }
    val opIncidences = incidences.filter { it.entityId == op.id }
    var destinations by remember { mutableStateOf<List<Destination>>(emptyList()) }
    var auditEvents by remember { mutableStateOf<List<AuditEvent>>(emptyList()) }
    LaunchedEffect(op.id, op.ownerId) {
        destinations = vm.usableDestinations(op.targetCurrencyCode, op.ownerId)
        auditEvents = vm.eventsFor("Operation", op.id)
    }

    var showDestPicker by remember { mutableStateOf(false) }
    var showThirdPartyDeclare by remember { mutableStateOf(false) }
    var thirdPartyReason by remember { mutableStateOf("") }
    var destPickerForOwner by remember { mutableStateOf(false) }
    var showEditDraft by remember { mutableStateOf(false) }
    var draftAmount by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    // Hilo de notas append-only (PR-11)
    val notes by vm.container.operationNoteRepository
        .observeNotesForOperation(op.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var noteBody by remember { mutableStateOf("") }
    var noteKind by remember { mutableStateOf(OperationNoteKind.COMENTARIO) }
    var pendingInfo by remember { mutableStateOf(false) }
    LaunchedEffect(op.id, notes.size) {
        pendingInfo = vm.noteUC.pendingInfoRequest(op.id)
    }
    val noteKinds = if (me.role == Role.SOCIO) {
        listOf(OperationNoteKind.COMENTARIO)
    } else {
        listOf(OperationNoteKind.COMENTARIO, OperationNoteKind.SOLICITUD_INFORMACION,
            OperationNoteKind.OBSERVACION)
    }

    val evidencePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val bytes = vm.container.appContext.contentResolver.openInputStream(it)?.use { s -> s.readBytes() }
                val mime = vm.container.appContext.contentResolver.getType(it) ?: "application/octet-stream"
                val name = it.lastPathSegment ?: "evidencia"
                bytes?.let { b ->
                    vm.run {
                        evUC.registerEvidence(
                            actor = me, kind = EvidenceKind.COMPROBANTE_BANCARIO,
                            fileName = name, mimeType = mime, bytes = b,
                            operationId = op.id,
                        )
                    }
                }
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(op.id, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                StatusChip(op.status.name, op.status.label)
            }
        }
        item {
            SectionCard("Detalle") {
                KvRow("Tipo", op.type.label)
                KvRow("Origen", "${op.sourceCurrencyCode} (${formatMoneyShort(op.requestedAmount)})")
                KvRow("Destino", op.targetCurrencyCode)
                op.estimatedTargetAmount?.let { KvRow("Estimación", formatMoneyShort(it)) }
                op.finalTargetAmount?.let { KvRow("Monto final", formatMoneyShort(it)) }
                op.appliedRateValue?.let { KvRow("Tasa aplicada", it.toPlainString()) }
                op.appliedRateAt?.let { KvRow("Tasa vigente desde", formatInstant(it)) }
                op.destinationSnapshot?.let { snap ->
                    val d = Destination.parseSnapshot(snap)
                    KvRow("Destino liquidación", "${d["label"]} — ${d["institution"]}")
                }
                op.depositDestinationSnapshot?.let { snap ->
                    val d = Destination.parseSnapshot(snap)
                    val detail = d["account"]?.takeIf { it.isNotBlank() }
                        ?: d["wallet"]?.takeIf { it.isNotBlank() }
                        ?: d["qr"]?.takeIf { it.isNotBlank() }
                    KvRow("Depositar en", "${d["label"]} — ${d["institution"]}" +
                        (detail?.let { " · $it" } ?: ""))
                }
                op.thirdPartyDestinationId?.let { destId ->
                    // D08/ADR-009: autorización de cuenta de terceros visible
                    // en la tarjeta de la operación.
                    val dName = destinations.firstOrNull { it.id == destId }?.label
                        ?: Destination.parseSnapshot(op.destinationSnapshot ?: "")["label"]
                    SectionCard("Cuenta de terceros") {
                        KvRow("Destino", dName ?: "${destId.take(13)} (terceros)")
                        op.thirdPartyDeclaredBy?.let {
                            KvRow("Declarada por", it.take(13))
                        }
                        op.thirdPartyDeclaredReason?.let {
                            KvRow("Motivo", it)
                        }
                        op.thirdPartyApprovedBy?.let {
                            KvRow("Aprobada por", it.take(13))
                        }
                        op.thirdPartyRejectionReason?.let {
                            KvRow("Rechazada", it)
                        }
                        when {
                            op.thirdPartyApprovedBy != null ->
                                Text("Autorizada por OPERACIONES", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary)
                            op.thirdPartyRejectionReason != null ->
                                Text("Rechazada: requiere nueva declaración", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error)
                            op.thirdPartyDeclaredBy != null ->
                                Text("Pendiente de revisión por OPERACIONES", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                op.rejectReason?.let { KvRow("Motivo rechazo", it) }
                op.cancelReason?.let { KvRow("Motivo cancelación", it) }
            }
        }

        // Acciones por estado y capacidad
        item {
            SectionCard("Acciones") {
                when (op.status) {
                    OperationStatus.BORRADOR -> {
                        if (me.can(Capability.OPERAR)) {
                            OutlinedButton(onClick = {
                                draftAmount = op.requestedAmount.toPlainString()
                                showEditDraft = true
                            }) { Text("Editar borrador") }
                            Button(onClick = { vm.run { opUC.submit(me, op.id, op.version) } }) { Text("Enviar a pendiente") }
                        }
                    }
                    OperationStatus.PENDIENTE -> {
                        Text("Esperando movimiento de origen y verificación.", style = MaterialTheme.typography.bodySmall)
                    }
                    OperationStatus.EN_VERIFICACION -> {
                        if (me.can(Capability.VERIFICAR)) {
                            Button(onClick = { vm.run { opUC.approveForLiquidation(me, op.id, op.version) } }) { Text("Aprobar para liquidación") }
                            OutlinedTextField(value = reason, onValueChange = { reason = it },
                                label = { Text("Motivo (para rechazar)") }, modifier = Modifier.fillMaxWidth())
                            OutlinedButton(onClick = {
                                vm.run { opUC.reject(me, op.id, reason.ifBlank { "Rechazado en revisión" }, op.version) }
                            }) { Text("Rechazar") }
                        }
                    }
                    OperationStatus.PENDIENTE_LIQUIDACION -> {
                        // Destino de pago confirmado por el titular (G-LIQ-03).
                        op.destinationSnapshot?.let { snap ->
                            val d = Destination.parseSnapshot(snap)
                            Text("Destino de pago: ${d["label"]} — ${d["institution"]}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (me.can(Capability.OPERAR) && op.ownerId == me.id) {
                            OutlinedButton(onClick = {
                                destPickerForOwner = true
                                showDestPicker = true
                            }) {
                                Text(if (op.destinationId == null) "Confirmar destino de pago"
                                    else "Cambiar destino de pago")
                            }
                            // D08: si el destino confirmado es de terceros y no
                            // hay autorización vigente, el titular lo declara.
                            val payoutThirdParty = destinations.firstOrNull {
                                it.id == op.destinationId && it.thirdParty
                            } != null
                            if (payoutThirdParty && op.thirdPartyApprovedBy == null &&
                                op.thirdPartyDeclaredBy == null) {
                                OutlinedButton(onClick = { showThirdPartyDeclare = true }) {
                                    Text("Declarar cuenta de terceros")
                                }
                            }
                        }
                        if (me.can(Capability.VERIFICAR) && op.thirdPartyDeclaredBy != null &&
                            op.thirdPartyApprovedBy == null && op.thirdPartyRejectionReason == null) {
                            // Revisión OPERACIONES de la declaración (D08).
                            OutlinedButton(onClick = {
                                vm.run {
                                    opUC.reviewThirdPartyDestination(me, op.id, approve = true,
                                        expectedVersion = op.version)
                                }
                            }) { Text("Aprobar cuenta de terceros") }
                            OutlinedButton(onClick = {
                                vm.run {
                                    opUC.reviewThirdPartyDestination(me, op.id, approve = false,
                                        rejectionReason = reason.ifBlank { "Declaración no procedente" },
                                        expectedVersion = op.version)
                                }
                            }) { Text("Rechazar cuenta de terceros") }
                        }
                        if (me.can(Capability.LIQUIDAR)) {
                            OutlinedButton(onClick = {
                                destPickerForOwner = false
                                showDestPicker = true
                            }) { Text("Solicitar liquidación") }
                        }
                    }
                    OperationStatus.EN_LIQUIDACION -> {
                        if (me.can(Capability.OPERAR) && op.ownerId == me.id) {
                            Button(onClick = { vm.run { opUC.confirmReceipt(me, op.id, op.version) } }) {
                                Text("Confirmar recepción")
                            }
                        }
                    }
                    else -> {}
                }
                if (op.status !in OperationStatus.TERMINAL && me.can(Capability.OPERAR)) {
                    OutlinedButton(onClick = {
                        vm.run { opUC.cancel(me, op.id, "Cancelada por el usuario", op.version) }
                    }) { Text("Cancelar operación") }
                }
            }
        }

        if (showEditDraft) {
            item {
                AlertDialog(
                    onDismissRequest = { showEditDraft = false },
                    title = { Text("Editar borrador") },
                    text = {
                        OutlinedTextField(
                            value = draftAmount,
                            onValueChange = { draftAmount = it },
                            label = { Text("Monto (${op.sourceCurrencyCode})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val m = Money.parseOrNull(op.sourceCurrencyCode, draftAmount)
                            if (m != null) {
                                vm.run { opUC.updateDraft(me, op.id, m, op.version) }
                            }
                            showEditDraft = false
                        }) { Text("Guardar") }
                    },
                    dismissButton = { TextButton(onClick = { showEditDraft = false }) { Text("Cancelar") } },
                )
            }
        }

        if (showDestPicker) {
            item {
                AlertDialog(
                    onDismissRequest = { showDestPicker = false },
                    title = { Text("Seleccionar destino") },
                    text = {
                        Column {
                            destinations.forEach { d ->
                                TextButton(onClick = {
                                    vm.run {
                                        if (destPickerForOwner) {
                                            opUC.confirmPayoutDestination(me, op.id, d.id, op.version)
                                        } else {
                                            opUC.requestLiquidation(me, op.id, d.id, op.version)
                                        }
                                    }
                                    showDestPicker = false
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Text("${d.label} — ${d.institution} (${d.currencyCode})" +
                                        if (d.thirdParty) " · cuenta de terceros" else "")
                                }
                            }
                            if (destinations.isEmpty()) Text("No hay destinos vigentes para ${op.targetCurrencyCode}")
                        }
                    },
                    confirmButton = {},
                    dismissButton = { TextButton(onClick = { showDestPicker = false }) { Text("Cerrar") } },
                )
            }
        }

        if (showThirdPartyDeclare) {
            item {
                AlertDialog(
                    onDismissRequest = { showThirdPartyDeclare = false },
                    title = { Text("Declarar cuenta de terceros") },
                    text = {
                        Column {
                            Text("El pago se dirige a una cuenta de un tercero. Declara el motivo; OPERACIONES debe aprobarla antes de liquidar.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(
                                value = thirdPartyReason,
                                onValueChange = { thirdPartyReason = it },
                                label = { Text("Motivo de la declaración") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = thirdPartyReason.isNotBlank(),
                            onClick = {
                                vm.run {
                                    opUC.declareThirdPartyDestination(me, op.id,
                                        thirdPartyReason, op.version)
                                }
                                thirdPartyReason = ""
                                showThirdPartyDeclare = false
                            },
                        ) { Text("Declarar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showThirdPartyDeclare = false }) { Text("Cancelar") }
                    },
                )
            }
        }

        item {
            SectionCard("Movimientos (${opMovements.size})") {
                if (opMovements.isEmpty()) Text("Sin movimientos asociados", style = MaterialTheme.typography.bodySmall)
                opMovements.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${m.operationRole?.label ?: ""} ${formatMoneyShort(m.amount)} — ${m.status.label}",
                            style = MaterialTheme.typography.bodySmall)
                        StatusChip(m.status.name, m.status.label)
                    }
                }
            }
        }

        item {
            SectionCard("Evidencias (${opEvidences.size})") {
                opEvidences.forEach { e ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.fileName, style = MaterialTheme.typography.bodySmall)
                            Text(e.reviewStatus.label, style = MaterialTheme.typography.labelSmall)
                        }
                        StatusChip(e.reviewStatus.name, e.reviewStatus.label)
                    }
                }
                if (me.can(Capability.OPERAR)) {
                    OutlinedButton(onClick = {
                        evidencePicker.launch(arrayOf("image/*", "application/pdf"))
                    }) { Text("Adjuntar comprobante") }
                }
            }
        }

        if (opIncidences.isNotEmpty()) {
            item {
                SectionCard("Incidencias") {
                    opIncidences.forEach { inc ->
                        Text("• ${inc.type.label}: ${inc.description} (${inc.status.label})",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            SectionCard("Notas (${notes.size})") {
                if (pendingInfo) {
                    Text("Hay una solicitud de información pendiente.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary)
                }
                notes.takeLast(20).forEach { n ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text("${formatInstant(n.createdAt)} — ${n.kind.label} · ${n.authorRole} ${n.authorId.take(8)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(n.body, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (me.can(Capability.OPERAR)) {
                    noteKinds.forEach { k ->
                        FilterChip(
                            selected = noteKind == k,
                            onClick = { noteKind = k },
                            label = { Text(k.label) },
                        )
                    }
                    OutlinedTextField(noteBody, { noteBody = it },
                        label = { Text("Agregar nota") },
                        modifier = Modifier.fillMaxWidth())
                    OutlinedButton(enabled = noteBody.isNotBlank(), onClick = {
                        scope.launch {
                            vm.noteUC.addNote(me, op.id, noteKind, noteBody)
                            noteBody = ""
                        }
                    }) { Text("Agregar") }
                }
            }
        }

        item {
            SectionCard("Auditoría (${auditEvents.size})") {
                auditEvents.takeLast(15).forEach { ev ->
                    Text("${formatInstant(ev.at)} — ${ev.action} (${ev.actorId})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
