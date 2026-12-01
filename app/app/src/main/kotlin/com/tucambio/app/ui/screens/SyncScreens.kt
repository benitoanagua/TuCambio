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
 * Pantalla "Sincronización" (UI / ADR-018).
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
    var showTechDetail by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item {
            TcSection(title = stringResource(R.string.estado_de_sincronizacion)) {
                TcCard {
                    Text(
                        stringResource(R.string.sync_contadores,
                            counts[OutboxStatus.PENDING] ?: 0,
                            counts[OutboxStatus.SENT] ?: 0,
                            counts[OutboxStatus.FAILED] ?: 0,
                            counts[OutboxStatus.BLOCKED] ?: 0,
                            counts[OutboxStatus.DISCARDED] ?: 0),
                        style = TcType.Body01,
                        color = TcColor.TextPrimary,
                    )
                    val reason = vm.syncUnavailableReason
                    Text(
                        if (reason != null) stringResource(R.string.sync_inactiva, reason)
                        else stringResource(R.string.sync_disponible),
                        style = TcType.Label01,
                        color = if (reason != null) TcColor.TextSecondary else TcColor.Success,
                    )
                    // Detalle técnico colapsado: variables de entorno, códigos
                    // internos y motivo crudo del último despacho.
                    val techDetail = listOfNotNull(
                        vm.syncUnavailableDetail,
                        report?.skippedReason?.takeIf { it.isNotBlank() },
                    ).joinToString("\n").ifBlank { null }
                    if (techDetail != null) {
                        TcTextButton(onClick = { showTechDetail = !showTechDetail }) {
                            Text(if (showTechDetail) stringResource(R.string.cerrar)
                                else stringResource(R.string.sync_detalle_tecnico))
                        }
                        if (showTechDetail) {
                            Text(techDetail, style = TcType.Label01,
                                color = TcColor.TextTertiary)
                        }
                    }
                    if (report != null) {
                        Text(
                            stringResource(R.string.sync_ultimo_intento,
                                formatInstant(report!!.at),
                                report!!.dispatched, report!!.failed,
                                report!!.retried, report!!.blocked),
                            style = TcType.Label01,
                            color = TcColor.TextSecondary,
                        )
                        report!!.skippedReason?.takeIf { it.isNotBlank() }?.let { code ->
                            Text(stringResource(R.string.motivo_label, syncSkipReasonLabel(code)),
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
                            Text(stringResource(R.string.reintentar_fallidos, failed))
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
                            stringResource(R.string.comandos_mostrados, entries.size),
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
                        stringResource(R.string.descartar_comando_aviso, target.commandType),
                        style = TcType.Label01,
                        color = TcColor.TextPrimary,
                    )
                    val cascade = cascadeDescendantsCount(entries, target.idempotencyKey)
                    if (cascade > 0) {
                        Text(
                            stringResource(R.string.descartar_cascada, cascade),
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
                        stringResource(R.string.restaurar_comando_aviso, target.commandType),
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
 * Traduce los códigos internos de [DispatchReport.skippedReason] a texto
 * legible; un código desconocido se muestra tal cual (es diagnóstico,
 * no copy de producto).
 */
@Composable
private fun syncSkipReasonLabel(code: String): String = when (code) {
    "sync_not_configured" -> stringResource(R.string.sync_motivo_no_configurado)
    "no_local_profile" -> stringResource(R.string.sync_motivo_sin_perfil)
    "remote_authorization_unavailable" -> stringResource(R.string.sync_motivo_auth_remota)
    "no_remote_session" -> stringResource(R.string.sync_motivo_sin_sesion)
    "outbox_empty" -> stringResource(R.string.sync_motivo_vacio)
    else -> code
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
                stringResource(R.string.intentos_fecha, entry.attempts, formatInstant(entry.createdAt)),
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
                        Text(if (cascadeCount > 0) stringResource(R.string.descartar_con_cascada, cascadeCount)
                            else stringResource(R.string.descartar))
                    }
                }
            }
            if (canAct && entry.status == OutboxStatus.DISCARDED) {
                TcTextButton(onClick = onRestore) { Text(stringResource(R.string.restaurar)) }
            }
        }
    }
}

