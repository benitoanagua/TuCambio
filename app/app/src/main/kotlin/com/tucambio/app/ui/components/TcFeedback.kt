package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tucambio.app.ui.theme.*
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

@Composable
fun TcLoading(
    message: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(TcIcons.XL),
            color = TcColor.PrimaryAction,
            strokeWidth = TcBorders.BorderFocus,
        )
        if (message != null) {
            Text(
                text = message,
                style = TcTypography.BodyLarge,
                color = TcColor.TextSecondary,
                modifier = Modifier.padding(top = TcSpacing.MD),
            )
        }
    }
}

@Composable
fun TcErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(TcSpacing.MD),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.Warning,
            contentDescription = stringResource(R.string.error),
            tint = TcColor.Error,
            modifier = Modifier.size(TcIcons.XxL),
        )
        Text(
            message,
            style = TcTypography.HeadlineMedium,
            color = TcColor.TextPrimary,
            modifier = Modifier.padding(top = TcSpacing.MD),
        )
        if (onRetry != null) {
            Box(modifier = Modifier.padding(top = TcSpacing.LG)) {
                TcPrimaryButton(onClick = onRetry) {
                    Text(stringResource(R.string.reintentar), style = TcTypography.LabelLarge)
                }
            }
        }
    }
}

@Composable
fun TcConfirmationDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = "Confirmar",
    dismissLabel: String = "Cancelar",
    confirmButtonColor: androidx.compose.ui.graphics.Color = TcColor.PrimaryAction,
    confirmTestTag: String? = null,
    dismissTestTag: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TcColor.SuperficiePrimaria,
        tonalElevation = TcElevation.Tonal0,
        shape = TcShapes.Card,
        title = {
            Text(title, style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary)
        },
        text = {
            Text(message, style = TcTypography.BodyLarge, color = TcColor.TextSecondary)
        },
        confirmButton = {
            TcPrimaryButton(
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth().let { m -> confirmTestTag?.let { m.testTag(it) } ?: m },
                containerColor = confirmButtonColor,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TcTextButton(onClick = onDismiss, modifier = Modifier.let { m -> dismissTestTag?.let { m.testTag(it) } ?: m }) {
                Text(dismissLabel)
            }
        },
    )
}

