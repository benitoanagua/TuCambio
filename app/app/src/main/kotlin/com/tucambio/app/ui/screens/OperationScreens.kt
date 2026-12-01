package com.tucambio.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.application.rounding
import com.tucambio.app.ui.*
import com.tucambio.app.ui.components.*
import com.tucambio.app.ui.layout.*
import com.tucambio.app.ui.theme.*
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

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

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        // ADR-046: Carbon no tiene FAB; la acción primaria va en el
        // encabezado de la lista. El título ya lo muestra la barra
        // superior: aquí solo van las acciones y el divisor.
        if (me?.can(Capability.OPERAR) == true) {
            item {
                TcPageHeader {
                    TcPrimaryButton(onClick = onCreate) {
                        Icon(TcIcons.Add, contentDescription = null, modifier = Modifier.size(TcIcons.Md))
                        Spacer(Modifier.width(TcSpacing.Space02))
                        Text(stringResource(R.string.nueva_operacion))
                    }
                }
            }
        }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                    item {
                        TcFilterChip(selected = filter == null, onClick = { filter = null }, label = stringResource(R.string.todas))
                    }
                    items(OperationStatus.entries) { s ->
                        TcFilterChip(
                            selected = filter == s,
                            onClick = { filter = if (filter == s) null else s },
                            label = s.label,
                        )
                    }
                }
            }
            if (visible.isEmpty()) {
                item {
                    TcStatePanel(
                        state = TcContentState.Empty,
                        title = stringResource(R.string.sin_operaciones),
                        message = if (filter != null) stringResource(R.string.sin_operaciones_en_estado, filter!!.label) else stringResource(R.string.sin_operaciones_todavia),
                    )
                }
            }
            items(visible, key = { it.id }) { op ->
                TcOperationCard(op, onClick = { onOpen(op.id) })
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
    // devuelven la misma operación en lugar de duplicarla.
    val creationKey = remember { java.util.UUID.randomUUID().toString() }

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

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item {
            TcSection(title = stringResource(R.string.tipo)) {
                // ADR-046: Compra/Venta es una selección exclusiva corta →
                // Content Switcher de Carbon, no chips.
                TcContentSwitcher(
                    options = CommercialType.entries.map {
                        TcSwitcherOption(it, it.label)
                    },
                    selected = type,
                    onSelect = { type = it },
                )
            }
        }
        item {
            TcSection(title = stringResource(R.string.par_de_monedas)) {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                    pairs.filter { it.enabled }.forEach { p ->
                        // Dirección según tipo: COMPRA entregas base y recibes
                        // quote; VENTA al revés.
                        val (give, get) = when (type) {
                            CommercialType.COMPRA -> p.baseCurrencyCode to p.quoteCurrencyCode
                            CommercialType.VENTA -> p.quoteCurrencyCode to p.baseCurrencyCode
                        }
                        TcSelectableTile(
                            label = "${p.baseCurrencyCode} / ${p.quoteCurrencyCode}",
                            subtitle = stringResource(R.string.entregas_recibes, give, get),
                            selected = pairId == p.id,
                            onClick = { pairId = p.id },
                        )
                    }
                }
            }
        }
        item {
            TcSection(title = stringResource(R.string.monto)) {
                TcCard {
                    TcTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = stringResource(R.string.monto_en_moneda,
                            expectedSource ?: stringResource(R.string.moneda_origen)),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    estimate?.let {
                        Text(
                            stringResource(R.string.estimacion_sujeta_tasa, formatMoneyShort(it)),
                            style = TcType.Body01,
                            color = TcColor.TextSecondary,
                        )
                    }
                    // Disponibilidad por dimensión: se avisa, no se bloquea
                    // (la política de bloqueo sigue pendiente de D05/P19/P20).
                    availabilityIssues.forEach { issue ->
                        Text(
                            stringResource(R.string.aviso_dimension, issue.dimension.label, issue.reason),
                            style = TcType.Body01,
                            color = TcColor.Error,
                        )
                    }
                }
            }
        }
        item {
            TcPrimaryButton(
                enabled = pairId != null && !submitting &&
                    Money.parseOrNull(expectedSource ?: "", amount) != null,
                loading = submitting,
                onClick = {
                    val p = selectedPair ?: return@TcPrimaryButton
                    val src = expectedSource ?: return@TcPrimaryButton
                    val m = Money.parseOrNull(src, amount) ?: return@TcPrimaryButton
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
            ) { Text(stringResource(R.string.crear_operacion)) }
        }
    }
}

// ── Detalle de operación ─────────────────────────────────────────────

@Composable
fun OperationDetailScreen(vm: AppViewModel, operationId: String, onNavigate: (String) -> Unit = {}) {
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
    // Motivos por defecto auditables: se resuelven en composición porque
    // los onClick no son contexto composable.
    val defaultRejectReason = stringResource(R.string.rechazado_en_revision)
    val defaultThirdPartyRejection = stringResource(R.string.declaracion_no_procedente)
    val defaultCancelReason = stringResource(R.string.cancelada_por_usuario)

    // Hilo de notas append-only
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

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
            contentPadding = PaddingValues(vertical = TcSpacing.Space06),
            verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${op.type.label} · ${op.sourceCurrencyCode}→${op.targetCurrencyCode} · ${formatMoneyShort(op.requestedAmount)}",
                            style = TcType.Heading03,
                            color = TcColor.TextPrimary,
                            maxLines = 2,
                        )
                        Text("op-${op.id.removePrefix("op-").take(8)}", style = TcType.Label01, color = TcColor.TextSecondary)
                    }
                    TcStatusChip(label = op.status.label, color = tcStatusTone(op.status.name))
                }
            }
            item {
                TcSection(title = stringResource(R.string.detalle)) {
                    TcCard {
                        TcKvRow(stringResource(R.string.tipo), op.type.label)
                        TcKvRow(stringResource(R.string.origen), "${op.sourceCurrencyCode} (${formatMoneyShort(op.requestedAmount)})")
                        TcKvRow(stringResource(R.string.destino), op.targetCurrencyCode)
                        op.estimatedTargetAmount?.let { TcKvRow(stringResource(R.string.estimacion), formatMoneyShort(it)) }
                        op.finalTargetAmount?.let { TcKvRow(stringResource(R.string.monto_final), formatMoneyShort(it)) }
                        op.appliedRateValue?.let { TcKvRow(stringResource(R.string.tasa_aplicada), it.toPlainString()) }
                        op.appliedRateAt?.let { TcKvRow(stringResource(R.string.tasa_vigente_desde), formatInstant(it)) }
                        op.destinationSnapshot?.let { snap ->
                            val d = Destination.parseSnapshot(snap)
                            TcKvRow(stringResource(R.string.destino_liquidacion), "${d["label"]} — ${d["institution"]}")
                        }
                        op.depositDestinationSnapshot?.let { snap ->
                            val d = Destination.parseSnapshot(snap)
                            val detail = d["account"]?.takeIf { it.isNotBlank() }
                                ?: d["wallet"]?.takeIf { it.isNotBlank() }
                                ?: d["qr"]?.takeIf { it.isNotBlank() }
                            TcKvRow(stringResource(R.string.depositar_en), "${d["label"]} — ${d["institution"]}" +
                                (detail?.let { " · $it" } ?: ""))
                        }
                        op.thirdPartyDestinationId?.let { destId ->
                            // D08/ADR-009: autorización de cuenta de terceros visible
                            // en la tarjeta de la operación.
                            val dName = destinations.firstOrNull { it.id == destId }?.label
                                ?: Destination.parseSnapshot(op.destinationSnapshot ?: "")["label"]
                            TcSection(title = stringResource(R.string.cuenta_de_terceros)) {
                                TcCard {
                                    TcKvRow(stringResource(R.string.destino), dName ?: "${destId.take(13)} (${stringResource(R.string.cuenta_terceros_corta)})")
                                    op.thirdPartyDeclaredBy?.let { TcKvRow(stringResource(R.string.declarada_por), it.take(13)) }
                                    op.thirdPartyDeclaredReason?.let { TcKvRow(stringResource(R.string.motivo), it) }
                                    op.thirdPartyApprovedBy?.let { TcKvRow(stringResource(R.string.aprobada_por), it.take(13)) }
                                    op.thirdPartyRejectionReason?.let { TcKvRow(stringResource(R.string.rechazada), it) }
                                    when {
                                        op.thirdPartyApprovedBy != null ->
                                            Text(stringResource(R.string.autorizada_por_operaciones), style = TcType.Body01, color = TcColor.PrimaryAction)
                                        op.thirdPartyRejectionReason != null ->
                                            Text(stringResource(R.string.rechazada_requiere_nueva_declaracion), style = TcType.Body01, color = TcColor.Error)
                                        op.thirdPartyDeclaredBy != null ->
                                            Text(stringResource(R.string.pendiente_de_revision_por_operaciones), style = TcType.Body01, color = TcColor.TextSecondary)
                                    }
                                }
                            }
                        }
                        op.rejectReason?.let { TcKvRow(stringResource(R.string.motivo_rechazo), it) }
                        op.cancelReason?.let { TcKvRow(stringResource(R.string.motivo_cancelacion), it) }
                    }
                }
            }

            // Acciones por estado y capacidad. Las transiciones se ofrecen solo
            // si la FSM las permite (OperationStatus.allowedTransitions) — la UI
            // no duplica la lógica, solo consulta canTransitionTo.
            // En estados terminales sin acciones la sección muestra un aviso
            // en lugar de una tarjeta vacía.
            item {
                val canOperate = me.can(Capability.OPERAR)
                val hasCancel = !op.isTerminal &&
                    op.canTransitionTo(OperationStatus.CANCELADA) && canOperate
                val hasAction = when (op.status) {
                    OperationStatus.BORRADOR -> canOperate
                    OperationStatus.PENDIENTE -> true
                    OperationStatus.EN_VERIFICACION ->
                        me.can(Capability.VERIFICAR) || hasCancel
                    OperationStatus.PENDIENTE_LIQUIDACION ->
                        op.destinationSnapshot != null || hasCancel ||
                            (canOperate && op.ownerId == me.id) ||
                            (me.can(Capability.VERIFICAR) && op.thirdPartyDeclaredBy != null &&
                                op.thirdPartyApprovedBy == null &&
                                op.thirdPartyRejectionReason == null) ||
                            (me.can(Capability.LIQUIDAR) &&
                                op.canTransitionTo(OperationStatus.EN_LIQUIDACION))
                    OperationStatus.EN_LIQUIDACION ->
                        (canOperate && op.ownerId == me.id &&
                            op.canTransitionTo(OperationStatus.FINALIZADA)) || hasCancel
                    else -> hasCancel
                }
                TcSection(title = stringResource(R.string.acciones)) {
                    if (!hasAction) {
                        TcCard {
                            Text(stringResource(R.string.sin_acciones_disponibles),
                                style = TcType.Body01, color = TcColor.TextSecondary)
                        }
                    } else TcCard {
                        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                            when {
                                op.status == OperationStatus.BORRADOR && me.can(Capability.OPERAR) -> {
                                    TcSecondaryButton(onClick = {
                                        draftAmount = op.requestedAmount.toPlainString()
                                        showEditDraft = true
                                    }) { Text(stringResource(R.string.editar_borrador)) }
                                    if (op.canTransitionTo(OperationStatus.PENDIENTE)) {
                                        TcPrimaryButton(onClick = { vm.run { opUC.submit(me, op.id, op.version) } }) {
                                            Text(stringResource(R.string.enviar_a_pendiente))
                                        }
                                    }
                                }
                                op.status == OperationStatus.PENDIENTE -> {
                                    Text(stringResource(R.string.esperando_movimiento_de_origen_y_verificacion), style = TcType.Body01, color = TcColor.TextSecondary)
                                }
                                op.status == OperationStatus.EN_VERIFICACION && me.can(Capability.VERIFICAR) -> {
                                    if (op.canTransitionTo(OperationStatus.PENDIENTE_LIQUIDACION)) {
                                        TcPrimaryButton(onClick = { vm.run { opUC.approveForLiquidation(me, op.id, op.version) } }) {
                                            Text(stringResource(R.string.aprobar_para_liquidacion))
                                        }
                                    }
                                    TcTextField(
                                        value = reason,
                                        onValueChange = { reason = it },
                                        label = stringResource(R.string.motivo_para_rechazar),
                                        singleLine = true,
                                    )
                                    if (op.canTransitionTo(OperationStatus.RECHAZADA)) {
                                        TcDangerButton(onClick = {
                                            vm.run { opUC.reject(me, op.id, reason.ifBlank { defaultRejectReason }, op.version) }
                                        }) { Text(stringResource(R.string.rechazar)) }
                                    }
                                }
                                op.status == OperationStatus.PENDIENTE_LIQUIDACION -> {
                                    // Destino de pago confirmado por el titular.
                                    op.destinationSnapshot?.let { snap ->
                                        val d = Destination.parseSnapshot(snap)
                                        Text(stringResource(R.string.destino_de_pago_detalle,
                                            "${d["label"]} — ${d["institution"]}"),
                                            style = TcType.Body01, color = TcColor.TextSecondary)
                                    }
                                    if (me.can(Capability.OPERAR) && op.ownerId == me.id) {
                                        TcSecondaryButton(onClick = {
                                            destPickerForOwner = true
                                            showDestPicker = true
                                        }) {
                                            Text(if (op.destinationId == null) stringResource(R.string.confirmar_destino_de_pago)
                                                else stringResource(R.string.cambiar_destino_de_pago))
                                        }
                                        // D08: si el destino confirmado es de terceros y no
                                        // hay autorización vigente, el titular lo declara.
                                        val payoutThirdParty = destinations.firstOrNull {
                                            it.id == op.destinationId && it.thirdParty
                                        } != null
                                        if (payoutThirdParty && op.thirdPartyApprovedBy == null &&
                                            op.thirdPartyDeclaredBy == null) {
                                            TcSecondaryButton(onClick = { showThirdPartyDeclare = true }) {
                                                Text(stringResource(R.string.declarar_cuenta_de_terceros))
                                            }
                                        }
                                    }
                                    if (me.can(Capability.VERIFICAR) && op.thirdPartyDeclaredBy != null &&
                                        op.thirdPartyApprovedBy == null && op.thirdPartyRejectionReason == null) {
                                        // Revisión OPERACIONES de la declaración (D08).
                                        TcSecondaryButton(onClick = {
                                            vm.run {
                                                opUC.reviewThirdPartyDestination(me, op.id, approve = true,
                                                    expectedVersion = op.version)
                                            }
                                        }) { Text(stringResource(R.string.aprobar_cuenta_de_terceros)) }
                                        TcSecondaryButton(onClick = {
                                            vm.run {
                                                opUC.reviewThirdPartyDestination(me, op.id, approve = false,
                                                    rejectionReason = reason.ifBlank { defaultThirdPartyRejection },
                                                    expectedVersion = op.version)
                                            }
                                        }) { Text(stringResource(R.string.rechazar_cuenta_de_terceros)) }
                                    }
                                    if (me.can(Capability.LIQUIDAR) &&
                                        op.canTransitionTo(OperationStatus.EN_LIQUIDACION)) {
                                        TcSecondaryButton(onClick = {
                                            destPickerForOwner = false
                                            showDestPicker = true
                                        }) { Text(stringResource(R.string.solicitar_liquidacion)) }
                                    }
                                }
                                op.status == OperationStatus.EN_LIQUIDACION -> {
                                    if (me.can(Capability.OPERAR) && op.ownerId == me.id &&
                                        op.canTransitionTo(OperationStatus.FINALIZADA)) {
                                        TcPrimaryButton(onClick = { vm.run { opUC.confirmReceipt(me, op.id, op.version) } }) {
                                            Text(stringResource(R.string.confirmar_recepcion))
                                        }
                                    }
                                }
                            }
                            if (!op.isTerminal && op.canTransitionTo(OperationStatus.CANCELADA) && me.can(Capability.OPERAR)) {
                                TcDangerButton(onClick = {
                                    vm.run { opUC.cancel(me, op.id, defaultCancelReason, op.version) }
                                }) { Text(stringResource(R.string.cancelar_operacion)) }
                            }
                        }
                    }
                }
            }


            item {
                TcSection(title = stringResource(R.string.seccion_con_total,
                    stringResource(R.string.movimientos), opMovements.size)) {
                    TcCard {
                        if (opMovements.isEmpty()) {
                            Text(stringResource(R.string.sin_movimientos_asociados), style = TcType.Body01, color = TcColor.TextSecondary)
                        }
                        opMovements.forEach { m ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space02 / 2),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${m.operationRole?.label ?: ""} ${formatMoneyShort(m.amount)} — ${m.status.label}",
                                    style = TcType.Body01,
                                    color = TcColor.TextPrimary,
                                )
                                TcStatusChip(label = m.status.label, color = tcStatusTone(m.status.name))
                            }
                        }
                    }
                }
            }

            item {
                TcSection(title = stringResource(R.string.seccion_con_total,
                    stringResource(R.string.evidencias), opEvidences.size)) {
                    TcCard {
                        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                            opEvidences.forEach { e ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space02 / 2),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(e.fileName, style = TcType.Body01, color = TcColor.TextPrimary)
                                        Text(e.reviewStatus.label, style = TcType.Label01, color = TcColor.TextSecondary)
                                    }
                                    TcStatusChip(label = e.reviewStatus.label, color = tcStatusTone(e.reviewStatus.name))
                                }
                            }
                            if (me.can(Capability.OPERAR)) {
                                TcSecondaryButton(onClick = {
                                    evidencePicker.launch(arrayOf("image/*", "application/pdf"))
                                }) { Text(stringResource(R.string.adjuntar_comprobante)) }
                            }
                        }
                    }
                }
            }

            if (opIncidences.isNotEmpty()) {
                item {
                    TcSection(title = stringResource(R.string.incidencias)) {
                        TcCard {
                            opIncidences.forEach { inc ->
                                Text("• ${inc.type.label}: ${inc.description} (${inc.status.label})",
                                    style = TcType.Body01, color = TcColor.TextPrimary)
                            }
                        }
                    }
                }
            }

            item {
                TcSection(title = stringResource(R.string.seccion_con_total,
                    stringResource(R.string.notas), notes.size)) {
                    TcCard {
                        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                            if (pendingInfo) {
                                Text(stringResource(R.string.hay_una_solicitud_de_informacion_pendiente),
                                    style = TcType.Label01,
                                    color = TcColor.Info)
                            }
                            notes.takeLast(20).forEach { n ->
                                Column(Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space02 / 2)) {
                                    Text("${formatInstant(n.createdAt)} — ${n.kind.label} · ${n.authorRole} ${n.authorId.take(8)}",
                                        style = TcType.Label01,
                                        color = TcColor.TextSecondary)
                                    Text(n.body, style = TcType.Body01, color = TcColor.TextPrimary)
                                }
                            }
                            if (me.can(Capability.OPERAR)) {
                                TcContentSwitcher(
                                    options = noteKinds.map { k ->
                                        TcSwitcherOption(value = k, label = k.label)
                                    },
                                    selected = noteKind,
                                    onSelect = { noteKind = it },
                                )
                                TcTextField(noteBody, { noteBody = it },
                                    label = stringResource(R.string.agregar_nota))
                                TcSecondaryButton(enabled = noteBody.isNotBlank(), onClick = {
                                    scope.launch {
                                        vm.noteUC.addNote(me, op.id, noteKind, noteBody)
                                        noteBody = ""
                                    }
                                }) { Text(stringResource(R.string.agregar)) }
                            }
                        }
                    }
                }
            }

            // ADR-045: Tasas/Liquidaciones salieron de la barra; acceso
            // rápido directo desde la operación cuando el perfil puede verlos.
            if (NavGraph.isAccessible("rates", me) || NavGraph.isAccessible("liquidations", me)) {
                item {
                    TcSection(title = stringResource(R.string.gestion)) {
                        TcCard {
                            Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                                if (NavGraph.isAccessible("rates", me)) {
                                    TcSecondaryButton(onClick = { onNavigate("rates") }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.tasas))
                                    }
                                }
                                if (NavGraph.isAccessible("liquidations", me)) {
                                    TcSecondaryButton(onClick = { onNavigate("liquidations") }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.liquidaciones))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                TcSection(title = stringResource(R.string.seccion_con_total,
                    stringResource(R.string.auditoria), auditEvents.size)) {
                    TcCard {
                        auditEvents.takeLast(15).forEach { ev ->
                            Text("${formatInstant(ev.at)} — ${ev.action} (${ev.actorId})",
                                style = TcType.Label01,
                                color = TcColor.TextSecondary)
                        }
                    }
                }
            }
        }
        if (showEditDraft) {
            // Diálogo con campo de texto: se usa AlertDialog con
            // campos y botones Tc* directamente.
            TcAlertDialog(
                onDismissRequest = { showEditDraft = false },
                containerColor = TcColor.SuperficiePrimaria,
                title = { Text(stringResource(R.string.editar_borrador), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
                text = {
                    TcTextField(
                        value = draftAmount,
                        onValueChange = { draftAmount = it },
                        label = stringResource(R.string.monto_en_moneda, op.sourceCurrencyCode),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                },
                confirmButton = {
                    TcPrimaryButton(onClick = {
                        val m = Money.parseOrNull(op.sourceCurrencyCode, draftAmount)
                        if (m != null) {
                            vm.run { opUC.updateDraft(me, op.id, m, op.version) }
                        }
                        showEditDraft = false
                    }) { Text(stringResource(R.string.guardar)) }
                },
                dismissButton = { TcTextButton(onClick = { showEditDraft = false }) { Text(stringResource(R.string.cancelar)) } },
            )
        }

        if (showDestPicker) {
            TcAlertDialog(
                onDismissRequest = { showDestPicker = false },
                containerColor = TcColor.SuperficiePrimaria,
                title = { Text(stringResource(R.string.seleccionar_destino), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                        destinations.forEach { d ->
                            TcSelectableTile(
                                label = "${d.label} — ${d.institution}",
                                subtitle = "${d.currencyCode}" +
                                    if (d.thirdParty) " · ${stringResource(R.string.cuenta_terceros_corta)}" else "",
                                selected = false,
                                onClick = {
                                    vm.run {
                                        if (destPickerForOwner) {
                                            opUC.confirmPayoutDestination(me, op.id, d.id, op.version)
                                        } else {
                                            opUC.requestLiquidation(me, op.id, d.id, op.version)
                                        }
                                    }
                                    showDestPicker = false
                                },
                            )
                        }
                        if (destinations.isEmpty()) {
                            Text(stringResource(R.string.no_destinos_vigentes, op.targetCurrencyCode),
                                style = TcType.Body01, color = TcColor.TextSecondary)
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TcTextButton(onClick = { showDestPicker = false }) { Text(stringResource(R.string.cerrar)) } },
            )
        }

        if (showThirdPartyDeclare) {
            TcAlertDialog(
                onDismissRequest = { showThirdPartyDeclare = false },
                containerColor = TcColor.SuperficiePrimaria,
                title = { Text(stringResource(R.string.declarar_cuenta_de_terceros), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        Text(
                            stringResource(R.string.el_pago_se_dirige_a_una_cuenta_de_un_tercero_dec),
                            style = TcType.Body01,
                            color = TcColor.TextSecondary,
                        )
                        TcTextField(
                            value = thirdPartyReason,
                            onValueChange = { thirdPartyReason = it },
                            label = stringResource(R.string.motivo_de_la_declaracion),
                        )
                    }
                },
                confirmButton = {
                    TcPrimaryButton(
                        enabled = thirdPartyReason.isNotBlank(),
                        onClick = {
                            vm.run {
                                opUC.declareThirdPartyDestination(me, op.id,
                                    thirdPartyReason, op.version)
                            }
                            thirdPartyReason = ""
                            showThirdPartyDeclare = false
                        },
                    ) { Text(stringResource(R.string.declarar)) }
                },
                dismissButton = { TcTextButton(onClick = { showThirdPartyDeclare = false }) { Text(stringResource(R.string.cancelar)) } },
            )
        }
    }
}
