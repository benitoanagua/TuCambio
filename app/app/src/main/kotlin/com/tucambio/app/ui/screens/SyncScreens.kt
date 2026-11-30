package com.tucambio.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.Capability
import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.model.OutboxStatus
import com.tucambio.app.ui.*

/**
 * Pantalla "Sincronización" (PR-31 UI / ADR-018).
 * Lectura para ADMIN y OPERACIONES; acciones solo ADMIN con auditoría.
 * La app sigue operando sin red ni configuración: la pantalla solo
 * muestra el motivo de inactividad.
 */
@Composable
fun SyncStatusScreen(vm: AppViewModel) {
    val entries by vm.syncEntriesFlow.collectAsStateWithLifecycle()
    val report by vm.syncLastReportFlow.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    val canAct = me.can(Capability.ADMINISTRAR)
    val counts = vm.syncUC.summarize(entries)
    var discardTarget by remember { mutableStateOf<OutboxEntry?>(null) }
    var discardReason by remember { mutableStateOf("") }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard("Estado de sincronización") {
                Text(
                    "Pendientes ${counts[OutboxStatus.PENDING] ?: 0} · " +
                        "Enviados ${counts[OutboxStatus.SENT] ?: 0} · " +
                        "Fallidos ${counts[OutboxStatus.FAILED] ?: 0} · " +
                        "Bloqueados ${counts[OutboxStatus.BLOCKED] ?: 0} · " +
                        "Descartados ${counts[OutboxStatus.DISCARDED] ?: 0}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val reason = vm.syncUnavailableReason
                if (reason != null) {
                    Text("Inactiva: $reason", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (report != null) {
                    Text(
                        "Último intento ${formatInstant(report!!.at)}: " +
                            "${report!!.dispatched} enviados, ${report!!.failed} fallidos, " +
                            "${report!!.retried} reintentos, ${report!!.blocked} bloqueados",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!report!!.skippedReason.isNullOrBlank()) {
                        Text("Motivo: ${report!!.skippedReason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (canAct) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.syncNow() }) { Text("Sincronizar ahora") }
                    val failed = counts[OutboxStatus.FAILED] ?: 0
                    if (failed > 0) {
                        OutlinedButton(onClick = { vm.retryAllSyncFailed() }) {
                            Text("Reintentar fallidos ($failed)")
                        }
                    }
                }
            }
        }

        item { SectionCard("Comandos") {
            if (entries.isEmpty()) {
                Text("No hay comandos registrados.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    "Se muestran los ${entries.size} comandos. Los bloqueados esperan a sus dependencias.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } }

        items(entries.sortedByDescending { it.createdAt }) { entry ->
            SyncEntryCard(
                entry = entry,
                canAct = canAct,
                onRetry = { vm.retrySyncEntry(entry.id) },
                onDiscard = { discardTarget = entry; discardReason = "" },
            )
        }
    }

    discardTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { discardTarget = null },
            title = { Text("Descartar comando") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "El comando ${target.commandType} quedará como descartado. " +
                            "El cambio local no se borra; el motivo queda auditado.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = discardReason,
                        onValueChange = { discardReason = it },
                        label = { Text("Motivo") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.discardSyncEntry(target.id, discardReason)
                        discardTarget = null
                    },
                    enabled = discardReason.isNotBlank(),
                ) { Text("Descartar") }
            },
            dismissButton = {
                TextButton(onClick = { discardTarget = null }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun SyncEntryCard(
    entry: OutboxEntry,
    canAct: Boolean,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(entry.commandType, style = MaterialTheme.typography.titleSmall)
                StatusChip(
                    when (entry.status) {
                        OutboxStatus.SENT -> "VALIDA"
                        OutboxStatus.FAILED -> "ERROR"
                        OutboxStatus.DISCARDED -> "DESCARTADA"
                        OutboxStatus.BLOCKED -> "EXPIRADA"
                        OutboxStatus.PENDING -> "PENDIENTE"
                    },
                    entry.status.label,
                )
            }
            Text(
                entry.resourceLocalId ?: entry.idempotencyKey,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Intentos: ${entry.attempts} · ${formatInstant(entry.createdAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!entry.lastError.isNullOrBlank()) {
                Text(entry.lastError!!, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
            }
            if (canAct && (entry.status == OutboxStatus.FAILED || entry.status == OutboxStatus.BLOCKED)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onRetry) { Text("Reintentar") }
                    if (entry.status == OutboxStatus.FAILED) {
                        TextButton(onClick = onDiscard) { Text("Descartar") }
                    }
                }
            }
        }
    }
}
