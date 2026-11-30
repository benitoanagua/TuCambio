package com.tucambio.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object TcShapes {
    val Input = RoundedCornerShape(TcRadii.Input)
    val Button = RoundedCornerShape(TcRadii.Button)
    val ButtonSecondary = RoundedCornerShape(TcRadii.ButtonSecondary)
    val ButtonPill = RoundedCornerShape(TcRadii.ButtonPill)
    val CardCompact = RoundedCornerShape(TcRadii.CardCompact)
    val Card = RoundedCornerShape(TcRadii.Card)
    val CardLarge = RoundedCornerShape(TcRadii.CardLg)
    val Tag = RoundedCornerShape(TcRadii.Tag)
    val TagPill = RoundedCornerShape(TcRadii.TagPill)
    val Badge = RoundedCornerShape(TcRadii.Fino)
    val Avatar = CircleShape
    val Circle = CircleShape
    val ProgressBar = RoundedCornerShape(TcRadii.Fino)

    val Sheet = RoundedCornerShape(0.dp)
    val SheetTop = RoundedCornerShape(topStart = 0.dp, topEnd = 0.dp)
    val BottomNav = RoundedCornerShape(0.dp)
    val TopAppBar = RoundedCornerShape(0.dp)
    val FullScreen = RoundedCornerShape(0.dp)
}

val tcShapes = Shapes(
    extraSmall = RoundedCornerShape(TcRadii.Fino),
    small = RoundedCornerShape(TcRadii.Input),
    medium = RoundedCornerShape(TcRadii.Card),
    large = RoundedCornerShape(TcRadii.CardLg),
    extraLarge = RoundedCornerShape(TcRadii.Button),
)
