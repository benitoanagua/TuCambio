package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcIcons
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcTypography
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

object TcOfflineBannerTestTags {
    const val BANNER = "tp_offline_banner"
}

@Composable
fun TcOfflineBanner(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!visible) return

    TcCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TcOfflineBannerTestTags.BANNER),
        containerColor = TcColor.WarningBannerBg,
        contentPadding = PaddingValues(horizontal = TcSpacing.LG, vertical = TcSpacing.SM),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TcSpacing.SM),
        ) {
            Icon(
                imageVector = Icons.Filled.WifiOff,
                contentDescription = null,
                tint = TcColor.Warning,
                modifier = Modifier.size(TcIcons.Md),
            )
            Column {
                Text(
                    text = stringResource(R.string.sin_conexion),
                    style = TcTypography.LabelLarge,
                    color = TcColor.TextPrimary,
                )
                Text(
                    text = "Las acciones se reanudarán cuando vuelva la conexión.",
                    style = TcTypography.BodySmall,
                    color = TcColor.TextSecondary,
                )
            }
        }
    }
}

