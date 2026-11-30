package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType

/** Shared state vocabulary for loading/empty/error/recoverable product states. */
enum class TcContentState { Loading, Empty, Error, Success, Recoverable }

@Composable
fun TcStatePanel(
    state: TcContentState,
    title: String? = null,
    message: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(TcSpacing.Space07),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03),
    ) {
        if (state == TcContentState.Loading) CircularProgressIndicator(color = TcColor.PrimaryAction)
        if (title != null) Text(title, style = TcType.HeadingCompact02, color = TcColor.TextPrimary)
        if (message != null) Text(message, style = TcType.Body01, color = TcColor.TextSecondary)
        action?.invoke()
    }
}
