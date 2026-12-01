package com.tucambio.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignSystemTokensTest {
    @Test fun spacingUsesTheBaseRhythm() {
        assertEquals(2, TcSpacing.Space01.value.toInt())
        assertEquals(4, TcSpacing.Space02.value.toInt())
        assertEquals(8, TcSpacing.Space03.value.toInt())
        assertEquals(12, TcSpacing.Space04.value.toInt())
        assertEquals(16, TcSpacing.Space05.value.toInt())
        assertEquals(24, TcSpacing.Space06.value.toInt())
        assertEquals(32, TcSpacing.Space07.value.toInt())
        assertEquals(48, TcSpacing.Space09.value.toInt())
        assertEquals(64, TcSpacing.Space10.value.toInt())
    }

    @Test fun controlsExposeOperationalSizes() {
        assertEquals(32, TcSpacing.ControlSmall.value.toInt())
        assertEquals(40, TcSpacing.ControlMedium.value.toInt())
        assertEquals(48, TcSpacing.ControlLarge.value.toInt())
        assertEquals(48, TcSpacing.TouchTarget.value.toInt())
    }

    @Test fun motionDoesNotUseOvershoot() {
        assertEquals(TcMotion.Expressive, TcMotion.Emphasis)
        assertTrue(TcMotion.PRESS_SCALE in 0.95f..1.0f)
    }

    @Test fun componentTokensDeriveFromFoundationTokens() {
        assertEquals(TcSpacing.ControlLarge.value, TcComponentTokens.Button.MinHeight.value)
        assertEquals(TcSpacing.MD.value, TcComponentTokens.Card.Padding.value)
        assertEquals(TcSpacing.XL.value, TcComponentTokens.StatusChip.MinHeight.value)
        assertEquals(TcBorders.BorderFocus.value, TcComponentTokens.Field.FocusWidth.value)
        assertEquals(TcGrid.ModalMaxWidth.value, TcComponentTokens.Modal.MaxWidth.value)
        assertEquals(TcSpacing.MD.value, TcComponentTokens.TileGrid.Gap.value)
    }

    @Test fun operationTokensStaySeparateFromStatusTokens() {
        // Color.value empaqueta el ARGB en los 32 bits altos del ULong:
        // comparar Colors directamente, nunca value.toInt() (devuelve el
        // id de espacio de color, no el ARGB).
        assertEquals(Color(0xFFD0E2FF), LightTcPalette.compraContainer)
        assertEquals(Color(0xFFA7F0BA), LightTcPalette.ventaContainer)
        assertEquals(Color(0xFF001D6C), DarkTcPalette.compraContainer)
        assertEquals(Color(0xFF022D0D), DarkTcPalette.ventaContainer)
        assertTrue(LightTcPalette.compraContainer != LightTcPalette.successContainer)
        assertTrue(LightTcPalette.ventaContainer != LightTcPalette.successContainer)
        assertTrue(LightTcPalette.compraAccent != LightTcPalette.ventaAccent)
    }

    @Test fun carbonShapesAreSquareExceptTagPill() {
        // ADR-034: Carbon es un sistema de esquinas rectas; la única
        // excepción permitida es la píldora de tags.
        assertEquals(0, TcRadii.None.value.toInt())
        assertTrue(TcRadii.TagPill.value.toInt() > 100)
        assertEquals(androidx.compose.ui.graphics.RectangleShape, TcShapes.Button)
        assertEquals(androidx.compose.ui.graphics.RectangleShape, TcShapes.Input)
        assertEquals(androidx.compose.ui.graphics.RectangleShape, TcShapes.Card)
        assertEquals(androidx.compose.ui.graphics.RectangleShape, TcShapes.CardCompact)
        assertEquals(androidx.compose.ui.graphics.RectangleShape, TcShapes.FullScreen)
        assertTrue(TcShapes.Tag is androidx.compose.foundation.shape.CornerBasedShape)
    }
}
