package com.tucambio.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * Radios de esquina Carbon (ADR-034): el sistema es recto — 0 dp en
 * botones, inputs, tiles, modales, dropdowns, cards y navegación.
 * La única excepción es la píldora de los tags.
 */
object TcRadii {
    val None = 0.dp
    val TagPill = 9999.dp
}
