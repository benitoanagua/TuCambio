package com.tucambio.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
object TcElevation {
    val Tonal0 = 0.dp
    val E0 = 0.dp
    val E1 = 1.dp
    val E2 = 1.dp
    val E3 = 2.dp
    val E4 = 4.dp
}

object TcShadow {
    data class ShadowInfo(val elevation: Dp, val color: Color)

    val E1 = ShadowInfo(1.dp, Color(0xFF000000).copy(alpha = 0.08f))
    val E2 = ShadowInfo(2.dp, Color(0xFF000000).copy(alpha = 0.12f))
    val E3 = ShadowInfo(4.dp, Color(0xFF000000).copy(alpha = 0.16f))
    val E4 = ShadowInfo(8.dp, Color(0xFF000000).copy(alpha = 0.20f))
}
