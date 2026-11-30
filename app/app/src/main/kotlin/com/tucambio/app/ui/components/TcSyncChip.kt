package com.tucambio.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tucambio.app.domain.model.OutboxStatus
import com.tucambio.app.ui.theme.TcColor

/**
 * Chip de estado de sincronización (COMPONENTS.md §2, Fase 6) sobre
 * [OutboxStatus]: usa el `label` de dominio (nunca el código) y un tono
 * semántico. Sigue siendo informativo para TalkBack (G-AUX-03).
 */
@Composable
fun TcSyncChip(
    status: OutboxStatus,
    modifier: Modifier = Modifier,
) {
    val tone = when (status) {
        OutboxStatus.SENT -> TcColor.Success
        OutboxStatus.FAILED, OutboxStatus.DISCARDED -> TcColor.Error
        OutboxStatus.BLOCKED -> TcColor.Warning
        OutboxStatus.PENDING -> TcColor.Info
    }
    TcStatusChip(label = status.label, color = tone, modifier = modifier)
}
