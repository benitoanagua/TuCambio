package com.tucambio.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.service.EffectiveInstant
import com.tucambio.app.ui.*
import com.tucambio.app.ui.components.*
import com.tucambio.app.ui.layout.*
import com.tucambio.app.ui.theme.*
import java.time.*
import java.util.*
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

// ── Lista de movimientos ─────────────────────────────────────────────

@Composable
fun MovementsScreen(vm: AppViewModel, onOpen: (String) -> Unit, onCreate: () -> Unit) {
    val movements by vm.movements.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    var showUnassociated by remember { mutableStateOf(false) }
    val me = profile

    val visible = movements.filter { m ->
        if (showUnassociated) m.operationId == null else true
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
                            Text(stringResource(R.string.registrar_movimiento))
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                    TcFilterChip(selected = !showUnassociated, onClick = { showUnassociated = false }, label = stringResource(R.string.todos))
                    TcFilterChip(selected = showUnassociated, onClick = { showUnassociated = true }, label = stringResource(R.string.sin_asociar))
                }
            }
            if (visible.isEmpty()) {
                item {
                    TcStatePanel(
                        state = TcContentState.Empty,
                        title = stringResource(R.string.sin_movimientos),
                        message = if (showUnassociated) stringResource(R.string.sin_movimientos_sin_asociar) else stringResource(R.string.sin_movimientos_todavia),
                    )
                }
            }
            items(visible, key = { it.id }) { m ->
                TcMovementCard(m, onClick = { onOpen(m.id) })
            }
    }
}

// ── Fecha/hora efectiva con zona IANA ─────────────────────

/**
 * Selector de fecha/hora local + zona horaria IANA que resuelve el instante
 * efectivo real. Nunca acepta epoch crudo: el usuario expresa una hora local
 * en una zona explícita y [EffectiveInstant] valida huecos y ambigüedades DST.
 */
@Composable
fun EffectiveDateTimeField(
    epochMillis: Long,
    zoneId: String,
    onResolved: (epochMillis: Long, zoneId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var zone by remember(zoneId) { mutableStateOf(zoneId) }
    var error by remember { mutableStateOf<String?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    // Zona vacía = zona del dispositivo; cualquier otro valor debe ser IANA válido.
    val zoneCandidate = zone.ifBlank { ZoneId.systemDefault().id }
    val zoneValid = EffectiveInstant.isValidZone(zoneCandidate)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
        Text(
            stringResource(R.string.fecha_hora_efectiva_es,
                EffectiveInstant.format(epochMillis, zoneId)),
            style = TcType.Body01,
            color = TcColor.TextPrimary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
            TcTextButton(
                enabled = zoneValid,
                onClick = { onResolved(System.currentTimeMillis(), zoneCandidate) },
            ) { Text(stringResource(R.string.ahora)) }
            TcTextButton(enabled = zoneValid, onClick = { showPicker = true }) { Text(stringResource(R.string.elegir_fecha_hora)) }
        }
        TcTextField(
            value = zone,
            onValueChange = { zone = it.trim(); error = null },
            label = stringResource(R.string.zona_horaria_iana_2),
            singleLine = true,
            isError = zone.isNotBlank() && !zoneValid,
        )
        if (zone.isNotBlank() && !zoneValid) {
            Text(stringResource(R.string.zona_desconocida_ej_america_la_paz_europe_madrid),
                style = TcType.Label01, color = TcColor.Error)
        } else if (zone.isBlank()) {
            Text(stringResource(R.string.vacio_zona_dispositivo, ZoneId.systemDefault().id),
                style = TcType.Label01, color = TcColor.TextSecondary)
        }
        error?.let {
            Text(it, style = TcType.HelperText01, color = TcColor.Error)
        }
    }

    if (showPicker) {
        EffectiveDateTimePickerDialog(
            epochMillis = epochMillis,
            zoneId = zoneCandidate,
            onDismiss = { showPicker = false },
            onConfirm = { resolvedEpoch, resolvedZone ->
                onResolved(resolvedEpoch, resolvedZone)
                showPicker = false
            },
            onError = { message ->
                error = message
                showPicker = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EffectiveDateTimePickerDialog(
    epochMillis: Long,
    zoneId: String,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val zone = EffectiveInstant.zoneOrNull(zoneId) ?: ZoneId.systemDefault()
    val zonedNow = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), zone)
    // Carbon prefiere entrada textual para fechas (ADR-034): campos
    // AAAA-MM-DD / HH:MM en lugar del date picker de Material.
    var dateText by remember {
        mutableStateOf(zonedNow.toLocalDate().toString())
    }
    var timeText by remember {
        mutableStateOf(zonedNow.toLocalTime().withSecond(0).withNano(0).toString().take(5))
    }

    TcAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TcColor.SuperficiePrimaria,
        title = { Text(stringResource(R.string.fecha_hora_efectiva), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
        text = {
            Column {
                TcTextField(
                    value = dateText,
                    onValueChange = { dateText = it.take(10) },
                    label = stringResource(R.string.fecha_aaaa_mm_dd),
                    singleLine = true,
                )
                Spacer(Modifier.height(TcSpacing.Space03))
                TcTextField(
                    value = timeText,
                    onValueChange = { timeText = it.take(5) },
                    label = stringResource(R.string.hora_hh_mm),
                    singleLine = true,
                )
                Spacer(Modifier.height(TcSpacing.Space03))
                Text(
                    stringResource(R.string.zona_label, zone.id),
                    style = TcType.Body01,
                    color = TcColor.TextSecondary,
                )
            }
        },
        confirmButton = {
            TcPrimaryButton(
                onClick = {
                    val local = try {
                        LocalDateTime.of(
                            LocalDate.parse(dateText.trim()),
                            LocalTime.parse(timeText.trim().padStart(5, '0')),
                        )
                    } catch (e: java.time.format.DateTimeParseException) {
                        return@TcPrimaryButton onError(context.getString(R.string.fecha_formato_invalido))
                    }
                    when (val r = EffectiveInstant.resolve(local, zone)) {
                        is EffectiveInstant.Resolution.Resolved ->
                            onConfirm(r.epochMillis, r.zoneId)
                        EffectiveInstant.Resolution.NonExistent ->
                            onError(context.getString(R.string.hora_inexistente_cambio, zone.id))
                        is EffectiveInstant.Resolution.Ambiguous ->
                            onError(context.getString(R.string.hora_ambigua_cambio, zone.id))
                    }
                },
            ) { Text(stringResource(R.string.aceptar)) }
        },
        dismissButton = { TcTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancelar)) } },
    )
}

// ── Registrar movimiento ─────────────────────────────────────────────

@Composable
fun RegisterMovementScreen(vm: AppViewModel, onDone: () -> Unit) {
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val counterparties by vm.counterpartiesFlow.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return

    var currency by remember { mutableStateOf("USD") }
    var amount by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf(MovementDirection.INGRESO) }
    var institution by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var effectiveAt by remember { mutableStateOf(System.currentTimeMillis()) }
    var effectiveZone by remember { mutableStateOf(ZoneId.systemDefault().id) }
    var counterparty by remember { mutableStateOf("") }
    var selectedCounterparty by remember { mutableStateOf<com.tucambio.app.domain.model.Counterparty?>(null) }
    var showCpPicker by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item {
            TcSection(title = stringResource(R.string.moneda_y_monto)) {
                TcCard {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        currencies.filter { it.enabled }.forEach { c ->
                            TcSelectableTile(
                                label = "${c.code} — ${c.name}",
                                selected = currency == c.code,
                                onClick = { currency = c.code },
                            )
                        }
                        TcTextField(amount, { amount = it }, label = stringResource(R.string.monto), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        // ADR-046: dirección es selección exclusiva corta →
                        // Content Switcher, no chips.
                        TcContentSwitcher(
                            options = MovementDirection.entries.map {
                                TcSwitcherOption(it, it.label)
                            },
                            selected = direction,
                            onSelect = { direction = it },
                        )
                    }
                }
            }
        }
        item {
            TcSection(title = stringResource(R.string.datos_del_hecho_externo)) {
                TcCard {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        TcTextField(institution, { institution = it }, label = stringResource(R.string.institucion), singleLine = true)
                        TcTextField(reference, { reference = it }, label = stringResource(R.string.referencia), singleLine = true)
                        EffectiveDateTimeField(
                            epochMillis = effectiveAt,
                            zoneId = effectiveZone,
                            onResolved = { epoch, zone -> effectiveAt = epoch; effectiveZone = zone },
                        )
                        // ADR-007: la contraparte del catálogo clasifica el
                        // movimiento para los saldos informativos; el texto libre
                        // queda como ordenante textual cuando no hay selección.
                        TcSecondaryButton(onClick = { showCpPicker = true },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.contraparte_valor,
                                selectedCounterparty?.name ?: stringResource(R.string.ninguna)))
                        }
                        TcTextField(counterparty, { counterparty = it },
                            label = stringResource(R.string.ordenante_opcional), singleLine = true)
                        TcTextField(notes, { notes = it }, label = stringResource(R.string.observaciones))
                    }
                }
            }
        }
        item {
            TcPrimaryButton(
                enabled = Money.parseOrNull(currency, amount) != null,
                onClick = {
                    val m = Money.parseOrNull(currency, amount) ?: return@TcPrimaryButton
                    vm.run {
                        movUC.registerMovement(
                            actor = me, currencyCode = currency, amount = m,
                            direction = direction, effectiveAt = effectiveAt,
                            effectiveZoneId = effectiveZone,
                            institution = institution, reference = reference,
                            accountLabel = null, notes = notes,
                            counterpartyName = selectedCounterparty?.name ?: counterparty,
                            counterpartyId = selectedCounterparty?.id,
                        )
                    }
                    onDone()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.registrar)) }
        }
    }

    if (showCpPicker) {
        TcAlertDialog(
            onDismissRequest = { showCpPicker = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.seleccionar_contraparte), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                    TcSelectableTile(
                        label = stringResource(R.string.ninguna),
                        selected = selectedCounterparty == null,
                        onClick = {
                            selectedCounterparty = null
                            showCpPicker = false
                        },
                    )
                    counterparties.filter { it.active }.forEach { cp ->
                        TcSelectableTile(
                            label = "${cp.name} — ${cp.kind.label}",
                            selected = selectedCounterparty?.id == cp.id,
                            onClick = {
                                selectedCounterparty = cp
                                showCpPicker = false
                            },
                        )
                    }
                    if (counterparties.none { it.active }) {
                        Text(stringResource(R.string.no_hay_contrapartes_activas), style = TcType.Body01, color = TcColor.TextSecondary)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TcTextButton(onClick = { showCpPicker = false }) { Text(stringResource(R.string.cerrar)) } },
        )
    }
}

// ── Detalle de movimiento ────────────────────────────────────────────

@Composable
fun MovementDetailScreen(vm: AppViewModel, movementId: String, onOpenOperation: (String) -> Unit) {
    val movements by vm.movements.collectAsStateWithLifecycle()
    val operations by vm.operations.collectAsStateWithLifecycle()
    val evidences by vm.evidences.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    val m = movements.firstOrNull { it.id == movementId } ?: return

    val mEvidences = evidences.filter { it.movementId == m.id }
    var showAssociate by remember { mutableStateOf(false) }
    var selectedOp by remember { mutableStateOf<String?>(null) }
    var selectedRole by remember { mutableStateOf(MovementOperationRole.ORIGEN) }
    var showEditDeclared by remember { mutableStateOf(false) }
    var editAmount by remember(m.id) { mutableStateOf(m.amount.toPlainString()) }
    var editEffectiveAt by remember(m.id) { mutableStateOf(m.effectiveAt) }
    var editEffectiveZone by remember(m.id) { mutableStateOf(m.effectiveZone ?: ZoneId.systemDefault().id) }

    val candidates = operations.filter { op ->
        !op.isTerminal && when (selectedRole) {
            MovementOperationRole.ORIGEN -> op.sourceCurrencyCode == m.currencyCode
            MovementOperationRole.DESTINO -> op.targetCurrencyCode == m.currencyCode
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
                    MoneyDisplay(formatMoneyShort(m.amount), size = MoneySize.Large)
                    TcStatusChip(label = m.status.label, color = tcStatusTone(m.status.name))
                }
            }
            item {
                TcSection(title = stringResource(R.string.detalle)) {
                    TcCard {
                        TcKvRow(stringResource(R.string.direccion), m.direction.label)
                        TcKvRow(stringResource(R.string.tipo), m.kind.label)
                        TcKvRow(stringResource(R.string.fecha_efectiva), EffectiveInstant.format(m.effectiveAt, m.effectiveZone))
                        m.institution?.let { TcKvRow(stringResource(R.string.institucion), it) }
                        m.reference?.let { TcKvRow(stringResource(R.string.referencia), it) }
                        m.counterpartyName?.let { TcKvRow(stringResource(R.string.ordenante), it) }
                        m.accountLabel?.let { TcKvRow(stringResource(R.string.cuenta), it) }
                        m.notes?.let { TcKvRow(stringResource(R.string.notas), it) }
                        m.operationId?.let {
                            TcKvRow(stringResource(R.string.operacion), it.take(13))
                            TcKvRow(stringResource(R.string.rol), m.operationRole?.label ?: "-")
                        } ?: TcKvRow(stringResource(R.string.asociacion), stringResource(R.string.sin_operacion))
                        m.verifiedBy?.let { TcKvRow(stringResource(R.string.verificado_por), it) }
                        m.verifiedAt?.let { TcKvRow(stringResource(R.string.verificado_en), formatInstant(it)) }
                    }
                }
            }

            item {
                // La sección no queda vacía: si ninguna acción aplica al
                // estado/capacidad se muestra un aviso.
                val hasAction =
                    (me.can(Capability.OPERAR) && m.status == MovementStatus.DECLARADO && m.verifiedAt == null) ||
                    (me.can(Capability.OPERAR) && m.operationId == null && m.status != MovementStatus.CONFIRMADO) ||
                    (me.can(Capability.OPERAR) && m.operationId != null && m.canBeModified) ||
                    (me.can(Capability.VERIFICAR) && m.status != MovementStatus.CONFIRMADO &&
                        m.status != MovementStatus.NO_CONFIRMADO &&
                        (m.canTransitionTo(MovementStatus.EN_VERIFICACION) ||
                            m.canTransitionTo(MovementStatus.CONFIRMADO) ||
                            m.canTransitionTo(MovementStatus.NO_CONFIRMADO))) ||
                    m.operationId != null
                TcSection(title = stringResource(R.string.acciones)) {
                    TcCard {
                        if (!hasAction) {
                            Text(stringResource(R.string.sin_acciones_disponibles),
                                style = TcType.Body01, color = TcColor.TextSecondary)
                        } else Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                            if (me.can(Capability.OPERAR) && m.status == MovementStatus.DECLARADO && m.verifiedAt == null) {
                                TcSecondaryButton(onClick = { showEditDeclared = true }) { Text(stringResource(R.string.editar_monto_fecha)) }
                            }
                            if (me.can(Capability.OPERAR)) {
                                if (m.operationId == null && m.status != MovementStatus.CONFIRMADO) {
                                    TcPrimaryButton(onClick = { showAssociate = true }) { Text(stringResource(R.string.asociar_a_operacion)) }
                                } else if (m.operationId != null && m.canBeModified) {
                                    TcSecondaryButton(onClick = { vm.run { movUC.unassociate(me, m.id) } }) {
                                        Text(stringResource(R.string.desasociar))
                                    }
                                }
                            }
                            if (me.can(Capability.VERIFICAR) && m.status != MovementStatus.CONFIRMADO && m.status != MovementStatus.NO_CONFIRMADO) {
                                if (m.canTransitionTo(MovementStatus.EN_VERIFICACION)) {
                                    TcSecondaryButton(onClick = { vm.run { movUC.setVerification(me, m.id, MovementStatus.EN_VERIFICACION) } }) {
                                        Text(stringResource(R.string.marcar_en_verificacion))
                                    }
                                }
                                if (m.canTransitionTo(MovementStatus.CONFIRMADO)) {
                                    TcPrimaryButton(onClick = { vm.run { movUC.setVerification(me, m.id, MovementStatus.CONFIRMADO) } }) {
                                        Text(stringResource(R.string.confirmar_movimiento))
                                    }
                                }
                                if (m.canTransitionTo(MovementStatus.NO_CONFIRMADO)) {
                                    TcSecondaryButton(onClick = { vm.run { movUC.setVerification(me, m.id, MovementStatus.NO_CONFIRMADO) } }) {
                                        Text(stringResource(R.string.no_confirmado))
                                    }
                                }
                            }
                            m.operationId?.let {
                                TcTextButton(onClick = { onOpenOperation(it) }) { Text(stringResource(R.string.ver_operacion)) }
                            }
                        }
                    }
                }
            }


            item {
                TcSection(title = stringResource(R.string.seccion_con_total,
                    stringResource(R.string.evidencias), mEvidences.size)) {
                    TcCard {
                        if (mEvidences.isEmpty()) {
                            Text(stringResource(R.string.sin_evidencias), style = TcType.Body01, color = TcColor.TextSecondary)
                        }
                        mEvidences.forEach { e ->
                            Text("• ${e.fileName} — ${e.reviewStatus.label}", style = TcType.Body01, color = TcColor.TextPrimary)
                        }
                    }
                }
            }
        }
        if (showEditDeclared) {
            TcAlertDialog(
                onDismissRequest = { showEditDeclared = false },
                containerColor = TcColor.SuperficiePrimaria,
                title = { Text(stringResource(R.string.editar_declaracion), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        TcTextField(editAmount, { editAmount = it },
                            label = stringResource(R.string.monto_en_moneda, m.currencyCode), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        EffectiveDateTimeField(
                            epochMillis = editEffectiveAt,
                            zoneId = editEffectiveZone,
                            onResolved = { epoch, zone -> editEffectiveAt = epoch; editEffectiveZone = zone },
                        )
                        Text(stringResource(R.string.solo_se_permite_antes_de_confirmar_el_movimiento),
                            style = TcType.Body01, color = TcColor.TextSecondary)
                    }
                },
                confirmButton = {
                    TcPrimaryButton(
                        enabled = Money.parseOrNull(m.currencyCode, editAmount) != null,
                        onClick = {
                            val amount = Money.parseOrNull(m.currencyCode, editAmount) ?: return@TcPrimaryButton
                            vm.run {
                                movUC.editDeclaredMovement(
                                    me, m.id, amount, editEffectiveAt, editEffectiveZone,
                                )
                            }
                            showEditDeclared = false
                        },
                    ) { Text(stringResource(R.string.guardar)) }
                },
                dismissButton = { TcTextButton(onClick = { showEditDeclared = false }) { Text(stringResource(R.string.cancelar)) } },
            )
        }

        if (showAssociate) {
            TcAlertDialog(
                onDismissRequest = { showAssociate = false },
                containerColor = TcColor.SuperficiePrimaria,
                title = { Text(stringResource(R.string.asociar_movimiento), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        TcContentSwitcher(
                            options = MovementOperationRole.entries.map {
                                TcSwitcherOption(it, it.label)
                            },
                            selected = selectedRole,
                            onSelect = { selectedRole = it },
                        )
                        candidates.forEach { op ->
                            TcTextButton(onClick = { selectedOp = op.id }, modifier = Modifier.fillMaxWidth()) {
                                Text("${op.id.take(13)} — ${op.status.label} (${formatMoneyShort(op.requestedAmount)})")
                            }
                        }
                        if (candidates.isEmpty()) {
                            Text(stringResource(R.string.no_candidatas_operaciones,
                                m.currencyCode, selectedRole.label.lowercase()),
                                style = TcType.Body01, color = TcColor.TextSecondary)
                        }
                    }
                },
                confirmButton = {
                    TcPrimaryButton(
                        enabled = selectedOp != null,
                        onClick = {
                            val opId = selectedOp
                            if (opId != null) {
                                vm.run { movUC.associate(me, m.id, opId, selectedRole) }
                            }
                            showAssociate = false
                        },
                    ) { Text(stringResource(R.string.asociar)) }
                },
                dismissButton = { TcTextButton(onClick = { showAssociate = false }) { Text(stringResource(R.string.cancelar)) } },
            )
        }
    }
}
