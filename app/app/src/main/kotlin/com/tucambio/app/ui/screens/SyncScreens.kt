package com.tucambio.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.Capability
import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.model.OutboxStatus
import com.tucambio.app.ui.*
import com.tucambio.app.ui.components.*
import com.tucambio.app.ui.layout.*
import com.tucambio.app.ui.theme.*
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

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
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item { TcPageHeader(stringResource(R.string.sincronizacion)) }
        item {
            TcSection(title = stringResource(R.string.estado_de_sincronizacion)) {
                TcCard {
                    Text(
                        "Pendientes ${counts[OutboxStatus.PENDING] ?: 0} · " +
                            "Enviados ${counts[OutboxStatus.SENT] ?: 0} · " +
                            "Fallidos ${counts[OutboxStatus.FAILED] ?: 0} · " +
                            "Bloqueados ${counts[OutboxStatus.BLOCKED] ?: 0} · " +
                            "Descartados ${counts[OutboxStatus.DISCARDED] ?: 0}",
                        style = TcType.Body01,
                        color = TcColor.TextPrimary,
                    )
                    val reason = vm.syncUnavailableReason
                    if (reason != null) {
                        Text("Inactiva: $reason", style = TcType.Label01,
                            color = TcColor.TextSecondary)
                    }
                    if (report != null) {
                        Text(
                            "Último intento ${formatInstant(report!!.at)}: " +
                                "${report!!.dispatched} enviados, ${report!!.failed} fallidos, " +
                                "${report!!.retried} reintentos, ${report!!.blocked} bloqueados",
                            style = TcType.Label01,
                            color = TcColor.TextSecondary,
                        )
                        if (!report!!.skippedReason.isNullOrBlank()) {
                            Text("Motivo: ${report!!.skippedReason}",
                                style = TcType.Label01,
                                color = TcColor.TextSecondary)
                        }
                    }
                }
            }
        }

        if (canAct) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcPrimaryButton(onClick = { vm.syncNow() }) { Text(stringResource(R.string.sincronizar_ahora)) }
                    TcSecondaryButton(onClick = { vm.rescanSyncData() }) {
                        Text(stringResource(R.string.re_escanear_datos_locales))
                    }
                    val failed = counts[OutboxStatus.FAILED] ?: 0
                    if (failed > 0) {
                        TcSecondaryButton(onClick = { vm.retryAllSyncFailed() }) {
                            Text("Reintentar fallidos ($failed)")
                        }
                    }
                }
            }
        }

        item {
            TcSection(title = stringResource(R.string.comandos)) {
                TcCard {
                    if (entries.isEmpty()) {
                        Text(stringResource(R.string.no_hay_comandos_registrados), style = TcType.Body01,
                            color = TcColor.TextPrimary)
                    } else {
                        Text(
                            "Se muestran los ${entries.size} comandos. Los bloqueados esperan a sus dependencias.",
                            style = TcType.Label01,
                            color = TcColor.TextSecondary,
                        )
                    }
                }
            }
        }

        items(entries.sortedByDescending { it.createdAt }, key = { it.idempotencyKey }) { entry ->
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
        TcAlertDialog(
            onDismissRequest = { discardTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.descartar_comando), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text(
                        "El comando ${target.commandType} quedará como descartado. " +
                            "El cambio local no se borra; el motivo queda auditado.",
                        style = TcType.Label01,
                        color = TcColor.TextPrimary,
                    )
                    val cascade = cascadeDescendantsCount(entries, target.idempotencyKey)
                    if (cascade > 0) {
                        Text(
                            "También se descartarán en cascada $cascade comando(s) dependiente(s).",
                            style = TcType.Label01,
                            color = TcColor.Error,
                        )
                    }
                    TcTextField(
                        value = discardReason,
                        onValueChange = { discardReason = it },
                        label = stringResource(R.string.motivo),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                    )
                }
            },
            confirmButton = {
                TcDangerButton(
                    onClick = {
                        vm.discardSyncEntry(target.id, discardReason)
                        discardTarget = null
                    },
                    enabled = discardReason.isNotBlank(),
                ) { Text(stringResource(R.string.descartar)) }
            },
            dismissButton = {
                TcTextButton(onClick = { discardTarget = null }) { Text(stringResource(R.string.cancelar)) }
            },
        )
    }

    restoreTarget?.let { target ->
        TcAlertDialog(
            onDismissRequest = { restoreTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.restaurar_comando), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text(
                        "El comando ${target.commandType} volverá a pendiente con " +
                            "intentos reiniciados; si fue descartado en cascada, " +
                            "también se restauran sus dependientes.",
                        style = TcType.Label01,
                        color = TcColor.TextPrimary,
                    )
                    TcTextField(
                        value = restoreReason,
                        onValueChange = { restoreReason = it },
                        label = stringResource(R.string.motivo),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                    )
                }
            },
            confirmButton = {
                TcPrimaryButton(
                    onClick = {
                        vm.restoreSyncEntry(target.id, restoreReason)
                        restoreTarget = null
                    },
                    enabled = restoreReason.isNotBlank(),
                ) { Text(stringResource(R.string.restaurar)) }
            },
            dismissButton = {
                TcTextButton(onClick = { restoreTarget = null }) { Text(stringResource(R.string.cancelar)) }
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
    TcCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(entry.commandType, style = TcType.Heading01, color = TcColor.TextPrimary)
                TcSyncChip(status = entry.status)
            }
            Text(
                entry.resourceLocalId ?: entry.idempotencyKey,
                style = TcType.Label01,
                color = TcColor.TextSecondary,
            )
            Text(
                "Intentos: ${entry.attempts} · ${formatInstant(entry.createdAt)}",
                style = TcType.Label01,
                color = TcColor.TextSecondary,
            )
            if (!entry.lastError.isNullOrBlank()) {
                Text(entry.lastError!!, style = TcType.Label01,
                    color = TcColor.Error)
            }
            if (canAct && (entry.status == OutboxStatus.FAILED || entry.status == OutboxStatus.BLOCKED)) {
                Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextButton(onClick = onRetry) { Text(stringResource(R.string.reintentar)) }
                    TcDangerButton(onClick = onDiscard) {
                        Text(if (cascadeCount > 0) "Descartar (+$cascadeCount)" else stringResource(R.string.descartar))
                    }
                }
            }
            if (canAct && entry.status == OutboxStatus.DISCARDED) {
                TcTextButton(onClick = onRestore) { Text(stringResource(R.string.restaurar)) }
            }
        }
    }
}

