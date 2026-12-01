package com.tucambio.app.domain.model

/**
 * Contraparte comercial (ADR-007): jerarquía Organización → Sucursal →
 * Contraparte (casa/socio). Las contrapartes son un catálogo local para
 * clasificar movimientos y derivar saldos informativos "a favor/en contra".
 * TuCambio no custodia fondos: los saldos se calculan siempre desde los
 * movimientos y nunca se editan directamente.
 */
data class Counterparty(
    val id: String,
    /** Organización a la que pertenece; null = catálogo global del dispositivo. */
    val organizationId: String?,
    val name: String,
    val kind: CounterpartyKind,
    /** Sucursal/CASA/SOCIO bajo la que se agrupa; null = directamente bajo la organización. */
    val parentId: String?,
    val active: Boolean = true,
    val createdBy: String,
    val createdAt: Long,
) {
    init {
        require(name.isNotBlank()) { "La contraparte requiere nombre" }
    }
}

enum class CounterpartyKind(val label: String) {
    SUCURSAL("Sucursal"),
    CASA("Casa"),
    SOCIO("Socio"),
}

/**
 * Límite de crédito configurable por contraparte y moneda (rescate
 * Tu-Pago-App `limiteCredito`, generalizado): tope de exposición
 * "en contra" (confirmedOut − confirmedIn) antes de generar la
 * incidencia `LIMITE_CREDITO_EXCEDIDO`. null = sin límite configurado.
 */
data class CounterpartyCreditLimit(
    val counterpartyId: String,
    val currencyCode: String,
    val limitAmount: java.math.BigDecimal,
    val updatedBy: String,
    val updatedAt: Long,
)

/**
 * Resumen de movimientos por contraparte y moneda (G-CAJ-04/PR-20).
 * Todo derivado de `Movement`: `confirmedIn − confirmedOut` es el saldo
 * informativo; `pendingIn/pendingOut` cuenta DECLARADO + EN_VERIFICACION.
 */
data class CounterpartySummary(
    val counterparty: Counterparty,
    val currencyCode: String,
    val confirmedIn: java.math.BigDecimal,
    val confirmedOut: java.math.BigDecimal,
    val pendingIn: java.math.BigDecimal,
    val pendingOut: java.math.BigDecimal,
) {
    /** Saldo informativo: positivo = a favor de la casa, negativo = en contra. */
    val balance: java.math.BigDecimal get() = confirmedIn.subtract(confirmedOut)
}
