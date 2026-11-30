package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcShapes
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType
import com.tucambio.app.ui.theme.TcTypography

/**
 * Barra superior global (paridad `RoleAwareTopBar`/`TpBrandTopBar` de
 * Tu-Pago-App): título de la ruta actual, badge del rol activo y campana
 * de notificaciones con contador de no leídas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TcTopBar(
    title: String,
    roleLabel: String?,
    unreadNotifications: Int,
    onNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
) {
    TopAppBar(
        title = {
            Text(title, style = TcType.HeadingCompact02, color = TcColor.TextPrimary)
        },
        navigationIcon = { navigationIcon?.invoke() },
        actions = {
            if (roleLabel != null) {
                Surface(
                    shape = TcShapes.Badge,
                    color = TcColor.SuperficieSecundaria,
                    contentColor = TcColor.TextPrimary,
                ) {
                    Text(
                        roleLabel,
                        style = TcTypography.LabelSmall,
                        modifier = Modifier
                            .padding(horizontal = TcSpacing.SM)
                            .padding(vertical = TcSpacing.XS),
                    )
                }
            }
            IconButton(onClick = onNotifications) {
                BadgedBox(
                    badge = {
                        if (unreadNotifications > 0) {
                            Badge { Text(unreadNotifications.toString()) }
                        }
                    },
                ) {
                    Icon(
                        Icons.Filled.Notifications,
                        contentDescription = stringResource(R.string.notificaciones),
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = TcColor.FondoBase,
            titleContentColor = TcColor.TextPrimary,
            actionIconContentColor = TcColor.TextPrimary,
        ),
        modifier = modifier,
    )
}
