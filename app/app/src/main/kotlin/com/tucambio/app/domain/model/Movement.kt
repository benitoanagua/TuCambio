package com.tucambio.app.domain.model

import java.math.BigDecimal

/**
 * Movimiento: hecho económico ocurrido fuera de TuCambio (spec §5–7).
 *
 * Puede existir sin operación asociada; la asociación es un vínculo
 * histórico y puede retirarse mientras el movimiento no esté CONFIRMADO.
 * Un movimiento CONFIRMADO es inmutable (INV05, INV08).
 */
data class Movement(
    val id: String,
    val currencyCode: String,
    val amount: Money,
    val direction: MovementDirection,
    /** Instante efectivo del hecho externo (no el de registro). */
    val effectiveAt: Long,
    /** Zona IANA en la que se interpretó el instante efectivo, si se conoce. */
    val effectiveZone: String? = null,
    val institution: String?,
    val reference: String?,
    val accountLabel: String?,
    /** Asociación con operación: rol ORIGEN (usuario entrega) o DESTINO (usuario recibe). */
    val operationId: String?,
    val operationRole: MovementOperationRole?,
    val status: MovementStatus,
    val verifiedAt: Long?,
    val verifiedBy: String?,
    val notes: String?,
    val createdBy: String,
    val createdAt: Long,
    /** Clave de idempotencia del comando que lo creó. */
    val idempotencyKey: String?,
    /** EXTERNO = hecho real fuera del sistema; AJUSTE = regularización contable registrada. */
    val kind: MovementKind = MovementKind.EXTERNO,
    /** Ordenante declarado del movimiento (G-MOV-03); opcional. */
    val counterpartyName: String? = null,
    /** Contraparte del catálogo (ADR-007); null = sin clasificar. */
    val counterpartyId: String? = null,
) {
    init {
        require(amount.currencyCode == currencyCode) { "Moneda inconsistente" }
        require(amount.isPositive()) { "El monto del movimiento debe ser positivo" }
        require(operationId == null || operationRole != null) { "Movimiento asociado requiere rol" }
        require(operationRole == null || operationId != null) { "Rol sin operación" }
    }

    val isConfirmed: Boolean get() = status == MovementStatus.CONFIRMADO

    val canBeModified: Boolean get() = status != MovementStatus.CONFIRMADO

    fun canAssociate(): Boolean = operationId == null && status != MovementStatus.CONFIRMADO

    fun canTransitionTo(target: MovementStatus): Boolean = when (status) {
        MovementStatus.DECLARADO -> target in setOf(
            MovementStatus.EN_VERIFICACION, MovementStatus.CONFIRMADO, MovementStatus.NO_CONFIRMADO
        )
        MovementStatus.EN_VERIFICACION -> target in setOf(
            MovementStatus.CONFIRMADO, MovementStatus.NO_CONFIRMADO, MovementStatus.DECLARADO
        )
        MovementStatus.CONFIRMADO, MovementStatus.NO_CONFIRMADO -> false
    }
}

enum class MovementDirection(val label: String) {
    INGRESO("Ingreso"),
    EGRESO("Egreso"),
}

enum class MovementOperationRole(val label: String) {
    ORIGEN("Origen"),
    DESTINO("Destino"),
}

enum class MovementStatus(val label: String) {
    DECLARADO("Declarado"),
    EN_VERIFICACION("En verificación"),
    CONFIRMADO("Confirmado"),
    NO_CONFIRMADO("No confirmado"),
}

enum class MovementKind(val label: String) {
    EXTERNO("Movimiento externo"),
    AJUSTE("Ajuste contable"),
}
