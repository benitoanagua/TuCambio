package com.tucambio.app.ui.screens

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
import com.tucambio.app.domain.service.EffectiveInstant
import com.tucambio.app.ui.*
import java.text.SimpleDateFormat
import java.time.*
import java.util.*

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

    Scaffold(
        floatingActionButton = {
            if (me?.can(Capability.OPERAR) == true) {
                FloatingActionButton(onClick = onCreate) { Icon(Icons.Default.Add, "Registrar movimiento") }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text("Movimientos", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showUnassociated, onClick = { showUnassociated = false }, label = { Text("Todos") })
                FilterChip(selected = showUnassociated, onClick = { showUnassociated = true }, label = { Text("Sin asociar") })
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible, key = { it.id }) { m ->
                    MovementRow(m, onClick = { onOpen(m.id) })
                }
            }
        }
    }
}

@Composable
fun MovementRow(m: Movement, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatMoneyShort(m.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                StatusChip(m.status.name, m.status.label)
            }
            Text(
                "${m.direction.label} · ${m.kind.label} · ${formatInstant(m.effectiveAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            m.operationId?.let {
                Text("Op: ${it.take(13)} · ${m.operationRole?.label ?: ""}",
                    style = MaterialTheme.typography.labelSmall)
            } ?: Text("Sin operación asociada", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary)
        }
    }
}

// ── Fecha/hora efectiva con zona IANA (G-MON-01) ─────────────────────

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

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "Fecha/hora efectiva: ${EffectiveInstant.format(epochMillis, zoneId)}",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                enabled = zoneValid,
                onClick = { onResolved(System.currentTimeMillis(), zoneCandidate) },
            ) { Text("Ahora") }
            TextButton(enabled = zoneValid, onClick = { showPicker = true }) { Text("Elegir fecha/hora") }
        }
        OutlinedTextField(
            value = zone,
            onValueChange = { zone = it.trim(); error = null },
            label = { Text("Zona horaria (IANA)") },
            singleLine = true,
            isError = zone.isNotBlank() && !zoneValid,
            supportingText = {
                if (zone.isNotBlank() && !zoneValid) {
                    Text("Zona desconocida. Ej.: America/La_Paz, Europe/Madrid")
                } else if (zone.isBlank()) {
                    Text("Vacío = zona del dispositivo (${ZoneId.systemDefault().id})")
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorText(error)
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
    val zone = EffectiveInstant.zoneOrNull(zoneId) ?: ZoneId.systemDefault()
    val zonedNow = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), zone)
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = zonedNow.toLocalDate()
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    val timeState = rememberTimePickerState(
        initialHour = zonedNow.hour,
        initialMinute = zonedNow.minute,
        is24Hour = true,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fecha/hora efectiva") },
        text = {
            Column {
                DatePicker(state = dateState, modifier = Modifier.height(340.dp))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TimePicker(state = timeState)
                }
                Text(
                    "Zona: ${zone.id}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val dateMillis = dateState.selectedDateMillis
                        ?: return@TextButton onError("Selecciona una fecha")
                    val date = Instant.ofEpochMilli(dateMillis)
                        .atZone(ZoneOffset.UTC).toLocalDate()
                    val local = LocalDateTime.of(date, LocalTime.of(timeState.hour, timeState.minute))
                    when (val r = EffectiveInstant.resolve(local, zone)) {
                        is EffectiveInstant.Resolution.Resolved ->
                            onConfirm(r.epochMillis, r.zoneId)
                        EffectiveInstant.Resolution.NonExistent ->
                            onError("Esa hora no existe en ${zone.id} por el cambio de hora; ajusta la hora")
                        is EffectiveInstant.Resolution.Ambiguous ->
                            onError("Esa hora es ambigua en ${zone.id} por el cambio de hora; ajusta la hora")
                    }
                },
            ) { Text("Aceptar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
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

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Registrar movimiento", style = MaterialTheme.typography.headlineSmall) }
        item {
            SectionCard("Moneda y monto") {
                currencies.filter { it.enabled }.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${c.code} — ${c.name}", style = MaterialTheme.typography.bodyLarge)
                        RadioButton(selected = currency == c.code, onClick = { currency = c.code })
                    }
                }
                OutlinedTextField(amount, { amount = it }, label = { Text("Monto") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = direction == MovementDirection.INGRESO, onClick = { direction = MovementDirection.INGRESO }, label = { Text("Ingreso") })
                    FilterChip(selected = direction == MovementDirection.EGRESO, onClick = { direction = MovementDirection.EGRESO }, label = { Text("Egreso") })
                }
            }
        }
        item {
            SectionCard("Datos del hecho externo") {
                OutlinedTextField(institution, { institution = it }, label = { Text("Institución") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(reference, { reference = it }, label = { Text("Referencia") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                EffectiveDateTimeField(
                    epochMillis = effectiveAt,
                    zoneId = effectiveZone,
                    onResolved = { epoch, zone -> effectiveAt = epoch; effectiveZone = zone },
                )
                // ADR-007: la contraparte del catálogo clasifica el
                // movimiento para los saldos informativos; el texto libre
                // queda como ordenante textual cuando no hay selección.
                OutlinedButton(onClick = { showCpPicker = true },
                    modifier = Modifier.fillMaxWidth()) {
                    Text("Contraparte: ${selectedCounterparty?.name ?: "Ninguna"}")
                }
                OutlinedTextField(counterparty, { counterparty = it },
                    label = { Text("Ordenante (opcional)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Observaciones") },
                    modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Button(
                enabled = Money.parseOrNull(currency, amount) != null,
                onClick = {
                    val m = Money.parseOrNull(currency, amount) ?: return@Button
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
            ) { Text("Registrar") }
        }
    }

    if (showCpPicker) {
        AlertDialog(
            onDismissRequest = { showCpPicker = false },
            title = { Text("Seleccionar contraparte") },
            text = {
                Column {
                    TextButton(onClick = {
                        selectedCounterparty = null
                        showCpPicker = false
                    }, modifier = Modifier.fillMaxWidth()) { Text("Ninguna") }
                    counterparties.filter { it.active }.forEach { cp ->
                        TextButton(onClick = {
                            selectedCounterparty = cp
                            showCpPicker = false
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text("${cp.name} — ${cp.kind.label}")
                        }
                    }
                    if (counterparties.none { it.active }) {
                        Text("No hay contrapartes activas",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showCpPicker = false }) { Text("Cerrar") } },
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

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatMoneyShort(m.amount), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                StatusChip(m.status.name, m.status.label)
            }
        }
        item {
            SectionCard("Detalle") {
                KvRow("Dirección", m.direction.label)
                KvRow("Tipo", m.kind.label)
                KvRow("Fecha efectiva", EffectiveInstant.format(m.effectiveAt, m.effectiveZone))
                m.institution?.let { KvRow("Institución", it) }
                m.reference?.let { KvRow("Referencia", it) }
                m.counterpartyName?.let { KvRow("Ordenante", it) }
                m.accountLabel?.let { KvRow("Cuenta", it) }
                m.notes?.let { KvRow("Notas", it) }
                m.operationId?.let {
                    KvRow("Operación", it.take(13))
                    KvRow("Rol", m.operationRole?.label ?: "-")
                } ?: KvRow("Asociación", "Sin operación")
                m.verifiedBy?.let { KvRow("Verificado por", it) }
                m.verifiedAt?.let { KvRow("Verificado en", formatInstant(it)) }
            }
        }

        item {
            SectionCard("Acciones") {
                if (me.can(Capability.OPERAR) && m.status == MovementStatus.DECLARADO && m.verifiedAt == null) {
                    OutlinedButton(onClick = { showEditDeclared = true }) { Text("Editar monto/fecha") }
                }
                if (me.can(Capability.OPERAR)) {
                    if (m.operationId == null && m.status != MovementStatus.CONFIRMADO) {
                        Button(onClick = { showAssociate = true }) { Text("Asociar a operación") }
                    } else if (m.operationId != null && m.canBeModified) {
                        OutlinedButton(onClick = { vm.run { movUC.unassociate(me, m.id) } }) {
                            Text("Desasociar")
                        }
                    }
                }
                if (me.can(Capability.VERIFICAR) && m.status != MovementStatus.CONFIRMADO && m.status != MovementStatus.NO_CONFIRMADO) {
                    Button(onClick = { vm.run { movUC.setVerification(me, m.id, MovementStatus.EN_VERIFICACION) } }) {
                        Text("Marcar en verificación")
                    }
                    Button(onClick = { vm.run { movUC.setVerification(me, m.id, MovementStatus.CONFIRMADO) } }) {
                        Text("Confirmar movimiento")
                    }
                    OutlinedButton(onClick = { vm.run { movUC.setVerification(me, m.id, MovementStatus.NO_CONFIRMADO) } }) {
                        Text("No confirmado")
                    }
                }
                m.operationId?.let {
                    TextButton(onClick = { onOpenOperation(it) }) { Text("Ver operación") }
                }
            }
        }


        if (showEditDeclared) {
            item {
                AlertDialog(
                    onDismissRequest = { showEditDeclared = false },
                    title = { Text("Editar declaración") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(editAmount, { editAmount = it },
                                label = { Text("Monto en ${m.currencyCode}") }, singleLine = true)
                            EffectiveDateTimeField(
                                epochMillis = editEffectiveAt,
                                zoneId = editEffectiveZone,
                                onResolved = { epoch, zone -> editEffectiveAt = epoch; editEffectiveZone = zone },
                            )
                            Text("Solo se permite antes de confirmar el movimiento.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = Money.parseOrNull(m.currencyCode, editAmount) != null,
                            onClick = {
                                val amount = Money.parseOrNull(m.currencyCode, editAmount) ?: return@TextButton
                                vm.run {
                                    movUC.editDeclaredMovement(
                                        me, m.id, amount, editEffectiveAt, editEffectiveZone,
                                    )
                                }
                                showEditDeclared = false
                            },
                        ) { Text("Guardar") }
                    },
                    dismissButton = { TextButton(onClick = { showEditDeclared = false }) { Text("Cancelar") } },
                )
            }
        }

        if (showAssociate) {
            item {
                AlertDialog(
                    onDismissRequest = { showAssociate = false },
                    title = { Text("Asociar movimiento") },
                    text = {
                        Column {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = selectedRole == MovementOperationRole.ORIGEN,
                                    onClick = { selectedRole = MovementOperationRole.ORIGEN }, label = { Text("Origen") })
                                FilterChip(selected = selectedRole == MovementOperationRole.DESTINO,
                                    onClick = { selectedRole = MovementOperationRole.DESTINO }, label = { Text("Destino") })
                            }
                            candidates.forEach { op ->
                                TextButton(onClick = { selectedOp = op.id }, modifier = Modifier.fillMaxWidth()) {
                                    Text("${op.id.take(13)} — ${op.status.label} (${formatMoneyShort(op.requestedAmount)})")
                                }
                            }
                            if (candidates.isEmpty()) Text("No hay operaciones candidatas para ${m.currencyCode} como ${selectedRole.label.lowercase()}")
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = selectedOp != null,
                            onClick = {
                                val opId = selectedOp
                                if (opId != null) {
                                    vm.run { movUC.associate(me, m.id, opId, selectedRole) }
                                }
                                showAssociate = false
                            },
                        ) { Text("Asociar") }
                    },
                    dismissButton = { TextButton(onClick = { showAssociate = false }) { Text("Cancelar") } },
                )
            }
        }

        item {
            SectionCard("Evidencias (${mEvidences.size})") {
                mEvidences.forEach { e ->
                    Text("• ${e.fileName} — ${e.reviewStatus.label}", style = MaterialTheme.typography.bodySmall)
                }
                if (mEvidences.isEmpty()) Text("Sin evidencias", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
