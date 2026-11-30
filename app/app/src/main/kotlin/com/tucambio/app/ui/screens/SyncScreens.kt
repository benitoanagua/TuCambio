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
    var restoreTarget by remember { mutableStateOf<OutboxEntry?>(null) }
    var restoreReason by remember { mutableStateOf("") }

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
                    OutlinedButton(onClick = { vm.rescanSyncData() }) {
                        Text("Re-escanear datos locales")
                    }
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
                onRestore = { restoreTarget = entry; restoreReason = "" },
                cascadeCount = cascadeDescendantsCount(entries, entry.idempotencyKey),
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
                    val cascade = cascadeDescendantsCount(entries, target.idempotencyKey)
                    if (cascade > 0) {
                        Text(
                            "También se descartarán en cascada $cascade comando(s) dependiente(s).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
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

    restoreTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            title = { Text("Restaurar comando") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "El comando ${target.commandType} volverá a pendiente con " +
                            "intentos reiniciados; si fue descartado en cascada, " +
                            "también se restauran sus dependientes.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = restoreReason,
                        onValueChange = { restoreReason = it },
                        label = { Text("Motivo") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.restoreSyncEntry(target.id, restoreReason)
                        restoreTarget = null
                    },
                    enabled = restoreReason.isNotBlank(),
                ) { Text("Restaurar") }
            },
            dismissButton = {
                TextButton(onClick = { restoreTarget = null }) { Text("Cancelar") }
            },
        )
    }
}

/**
 * Número de comandos que se descartarían en cascada si se descarta la
 * entrada con [rootKey]: descendientes transitivos que no están SENT ni
 * DISCARDED (misma regla que SyncUseCases.discardEntry, ADR-021).
 */
private fun cascadeDescendantsCount(entries: List<OutboxEntry>, rootKey: String): Int {
    val seen = mutableSetOf(rootKey)
    val queue = ArrayDeque(listOf(rootKey))
    var count = 0
    while (queue.isNotEmpty()) {
        val key = queue.removeFirst()
        entries.filter { child ->
            child.idempotencyKey !in seen &&
                child.dependsOnKeys.contains(key) &&
                child.status != OutboxStatus.SENT &&
                child.status != OutboxStatus.DISCARDED
        }.forEach { child ->
            seen += child.idempotencyKey
            count++
            queue += child.idempotencyKey
        }
    }
    return count
}

@Composable
private fun SyncEntryCard(
    entry: OutboxEntry,
    canAct: Boolean,
    cascadeCount: Int,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    onRestore: () -> Unit,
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
                    TextButton(onClick = onDiscard) {
                        Text(if (cascadeCount > 0) "Descartar (+$cascadeCount)" else "Descartar")
                    }
                }
            }
            if (canAct && entry.status == OutboxStatus.DISCARDED) {
                TextButton(onClick = onRestore) { Text("Restaurar") }
            }
        }
    }
}
