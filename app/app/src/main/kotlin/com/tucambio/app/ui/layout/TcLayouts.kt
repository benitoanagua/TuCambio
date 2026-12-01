package com.tucambio.app.ui.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import com.tucambio.app.ui.theme.TcBorders
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcGrid
import com.tucambio.app.ui.theme.TcScreenMargin
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType

/** Common page shell: responsive margins, max content width and predictable rhythm. */
@Composable
fun TcPage(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TcScreenMargin())
            .widthIn(max = TcGrid.MaxContentWidth),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space07),
        content = content,
    )
}

@Composable
fun TcPageHeader(
    title: String? = null,
    modifier: Modifier = Modifier,
    description: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val compact = maxWidth < TcGrid.Medium
        Column(Modifier.fillMaxWidth()) {
            if (compact) {
                Column(Modifier.fillMaxWidth()) {
                    if (title != null) {
                        Text(title, style = TcType.Heading04, color = TcColor.TextPrimary)
                    }
                    description?.let {
                        Text(it, Modifier.padding(top = TcSpacing.Space02), style = TcType.Body01, color = TcColor.TextSecondary)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = TcSpacing.Space05),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
                ) {
                    Column(Modifier.weight(1f)) {
                        if (title != null) {
                            Text(title, style = TcType.Heading04, color = TcColor.TextPrimary)
                        }
                        description?.let {
                            Text(it, Modifier.padding(top = TcSpacing.Space02), style = TcType.Body01, color = TcColor.TextSecondary)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03), content = actions)
                }
            }
            Box(
                modifier = Modifier
                    .padding(top = TcSpacing.Space05)
                    .fillMaxWidth()
                    .height(TcBorders.BorderThin)
                    .background(TcColor.BorderSubtle),
            )
        }
    }
}

@Composable
fun TcSection(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05)) {
        if (title != null) Text(title, style = TcType.HeadingCompact02, color = TcColor.TextPrimary)
        content()
    }
}

@Composable
fun TcStack(
    modifier: Modifier = Modifier,
    spacing: androidx.compose.ui.unit.Dp = TcSpacing.Space05,
    content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing), content = content)

@Composable
fun TcInline(
    modifier: Modifier = Modifier,
    spacing: androidx.compose.ui.unit.Dp = TcSpacing.Space03,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(spacing),
    content: @Composable RowScope.() -> Unit,
) = Row(modifier.fillMaxWidth(), horizontalArrangement = horizontalArrangement, verticalAlignment = verticalAlignment, content = content)

@Composable
fun TcContentRegion(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart, content = { content() })

/** Use for icon-only actions whose visible icon is not enough to describe intent. */
fun Modifier.tcIconActionSemantics(label: String): Modifier = semantics {
    role = Role.Button
    contentDescription = label
}
