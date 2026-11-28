package com.tucambio.app.domain.model

/** Terminología de usuario (spec §4): COMPRA = entrega moneda base, recibe quote;
 *  VENTA = entrega quote, recibe base. */
enum class CommercialType(val label: String) {
    COMPRA("Compra"),
    VENTA("Venta"),
}
