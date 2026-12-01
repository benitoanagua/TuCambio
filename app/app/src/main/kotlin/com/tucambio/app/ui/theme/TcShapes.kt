package com.tucambio.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.RectangleShape

/**
 * Formas Carbon (ADR-034): rectas en todo el sistema. La única forma
 * con radio es [Tag], la píldora de los tags.
 */
object TcShapes {
    val Input = RectangleShape
    val Button = RectangleShape
    val ButtonSecondary = RectangleShape
    val ButtonPill = RoundedCornerShape(TcRadii.TagPill)
    val CardCompact = RectangleShape
    val Card = RectangleShape
    val CardLarge = RectangleShape
    val Tag = RoundedCornerShape(TcRadii.TagPill)
    val TagPill = RoundedCornerShape(TcRadii.TagPill)
    val Badge = RectangleShape
    val Avatar = RectangleShape
    val Circle = RectangleShape
    val ProgressBar = RectangleShape

    val Sheet = RectangleShape
    val SheetTop = RectangleShape
    val BottomNav = RectangleShape
    val TopAppBar = RectangleShape
    val FullScreen = RectangleShape
}

// M3 Shapes exige CornerBasedShape; RoundedCornerShape(0) es el
// equivalente recto de RectangleShape.
private val square = RoundedCornerShape(TcRadii.None)

val tcShapes = Shapes(
    extraSmall = square,
    small = square,
    medium = square,
    large = square,
    extraLarge = square,
)
