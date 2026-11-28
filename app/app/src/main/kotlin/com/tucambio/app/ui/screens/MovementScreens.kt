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
import com.tucambio.app.ui.*
import java.text.SimpleDateFormat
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

// ── Registrar movimiento ─────────────────────────────────────────────

@Composable
fun RegisterMovementScreen(vm: AppViewModel, onDone: () -> Unit) {
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return

    var currency by remember { mutableStateOf("USD") }
    var amount by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf(MovementDirection.INGRESO) }
    var institution by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var effectiveAt by remember { mutableStateOf(System.currentTimeMillis()) }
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
                Text("Fecha/hora efectiva: ${formatInstant(effectiveAt)}",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { effectiveAt -= 3_600_000L }) { Text("-1h") }
                    TextButton(onClick = { effectiveAt = System.currentTimeMillis() }) { Text("Ahora") }
                }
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
                            institution = institution, reference = reference,
                            accountLabel = null, notes = notes,
                        )
                    }
                    onDone()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Registrar") }
        }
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
    var editEffectiveAt by remember(m.id) { mutableStateOf(m.effectiveAt.toString()) }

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
                KvRow("Fecha efectiva", formatInstant(m.effectiveAt))
                m.institution?.let { KvRow("Institución", it) }
                m.reference?.let { KvRow("Referencia", it) }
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
                                label = { Text("Monto en \${m.currencyCode}") }, singleLine = true)
                            OutlinedTextField(editEffectiveAt, { editEffectiveAt = it.filter(Char::isDigit) },
                                label = { Text("Fecha efectiva (epoch ms)") }, singleLine = true)
                            Text("Solo se permite antes de confirmar el movimiento.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = Money.parseOrNull(m.currencyCode, editAmount) != null &&
                                editEffectiveAt.toLongOrNull() != null,
                            onClick = {
                                val amount = Money.parseOrNull(m.currencyCode, editAmount) ?: return@TextButton
                                val effectiveAt = editEffectiveAt.toLongOrNull() ?: return@TextButton
                                vm.run { movUC.editDeclaredMovement(me, m.id, amount, effectiveAt) }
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
