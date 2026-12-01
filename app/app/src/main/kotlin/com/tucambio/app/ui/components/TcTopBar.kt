package com.tucambio.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.tucambio.app.R
import com.tucambio.app.ui.theme.*

/**
 * Header Carbon (ADR-034): barra de 48 dp con fondo base, borde inferior
 * sutil, título heading-compact, tag de rol y campana con contador.
 * Sin `TopAppBar` de Material: la anatomía es propia.
 */
@Composable
fun TcTopBar(
    title: String,
    roleLabel: String?,
    unreadNotifications: Int,
    onNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(TcColor.FondoBase)
            .border(
                BorderStroke(
                    TcBorders.BorderThin,
                    TcColor.BorderSubtle,
                ),
            )
            .heightIn(min = TcSpacing.ControlLarge)
            .padding(horizontal = TcSpacing.MD),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TcSpacing.SM),
    ) {
        navigationIcon?.invoke()
        Text(
            title,
            style = TcType.HeadingCompact02,
            color = TcColor.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (roleLabel != null) {
            Box(
                modifier = Modifier
                    .border(
                        BorderStroke(
                            TcBorders.BorderThin,
                            TcColor.BorderSubtle,
                        ),
                        TcShapes.FullScreen,
                    )
                    .padding(
                        horizontal = TcSpacing.SM,
                        vertical = TcSpacing.XS,
                    ),
            ) {
                Text(
                    roleLabel,
                    style = TcTypography.LabelSmall,
                    color = TcColor.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(TcSpacing.TouchTarget)
                .clickable(
                    onClick = onNotifications,
                    role = Role.Button,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                TcIcons.Notification,
                contentDescription = stringResource(R.string.notificaciones),
                tint = TcColor.TextPrimary,
                modifier = Modifier.size(TcIcons.Md),
            )
            if (unreadNotifications > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(TcColor.Error)
                        .padding(horizontal = TcSpacing.XS),
                ) {
                    Text(
                        unreadNotifications.toString(),
                        style = TcTypography.LabelSmall,
                        color = TcColor.TextOnColor,
                    )
                }
            }
        }
    }
}
