package com.tucambio.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcTypography

enum class MoneySize { Display, Large, Medium, Small, Caption }

@Composable
fun MoneyDisplay(
    text: String,
    size: MoneySize = MoneySize.Display,
    color: Color = TcColor.TextPrimary,
    modifier: Modifier = Modifier,
) {
    val style = when (size) {
        MoneySize.Display -> TcTypography.MoneyDisplay
        MoneySize.Large -> TcTypography.MoneyLarge
        MoneySize.Medium -> TcTypography.MoneyMedium
        MoneySize.Small -> TcTypography.MoneySmall
        MoneySize.Caption -> TcTypography.MoneyCaption
    }
    Text(text = text, style = style, color = color, modifier = modifier)
}
