package com.tucambio.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * Component-level tokens derived from the foundation and semantic layers.
 *
 * Product components consume these values instead of defining their own
 * geometry. This keeps component anatomy consistent without introducing a
 * second design-system namespace.
 */
object TcComponentTokens {
    object Button {
        val MinHeight = TcSpacing.ControlLarge
        val HorizontalPadding = TcSpacing.MD
        val LoadingIndicator = TcIcons.Sm
    }

    object Card {
        val Padding = TcSpacing.MD
        val BorderWidth = TcBorders.BorderThin
        val Shape = TcShapes.CardCompact
    }

    object StatusChip {
        val MinHeight = TcSpacing.XL
        val HorizontalPadding = TcSpacing.SM
        val VerticalPadding = TcSpacing.XXS
        val IconSize = TcIcons.Sm
    }

    object Field {
        val MinHeight = TcSpacing.ControlLarge
        val HorizontalPadding = TcSpacing.MD
        val BorderWidth = TcBorders.BorderThin
        val FocusWidth = TcBorders.BorderFocus
    }

    object Divider {
        val Hairline = TcBorders.BorderHairline
    }

    /** Tile de métrica del panel (ADR-046): neutro + franja de soporte. */
    object MetricTile {
        val AccentStrip = 4.dp
    }

    /** Barra inferior de navegación (ADR-045: máx. 5 destinos). */
    object BottomNav {
        /** Ancho mínimo por destino: 5 destinos legibles en 320 dp. */
        val MinItemWidth = 56.dp
        val IndicatorHeight = 3.dp
        val BadgeSize = TcSpacing.Space03
    }

    object Modal {
        val MaxWidth = TcGrid.ModalMaxWidth
        val HorizontalMargin = TcSpacing.Screen.Compact
        val Padding = TcSpacing.XL
    }

    object TileGrid {
        val Gap = TcSpacing.MD
    }

    /** Geometría del editor de recorte de evidencias (canvas). */
    object CropEditor {
        val HandleSize = 22.dp
        val HandleVisualSize = 8.dp
        val SelectionStrokeWidth = 3.dp
        val SelectionBorderWidth = 1.dp
    }

    /** Switch Carbon: píldora con círculo deslizante. */
    object Switch {
        val TrackWidth = 44.dp
        val TrackHeight = 20.dp
        val ThumbSize = 16.dp
        val Padding = TcSpacing.Space01
    }

    /** RadioButton Carbon: círculo con borde y punto central al marcar. */
    object RadioButton {
        val Size = TcIcons.Lg
    }
}
