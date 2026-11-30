package com.tucambio.app.domain.model

import java.math.BigDecimal

/**
 * Operación: intención de conversión monedaOrigen → monedaDestino (spec O01).
 *
 * - `type` es terminología de usuario: COMPRA = el usuario entrega la moneda
 *   base del par y recibe la quote (multiplica por `rate.buy`);
 *   VENTA = entrega la quote y recibe la base (divide por `rate.sell`).
 *   Los códigos de moneda se guardan explícitos e inmutables.
 * - La tasa NO se fija al crear: se aplica cuando el movimiento de origen
 *   queda CONFIRMADO, usando el instante efectivo de ese movimiento (spec §17).
 * - El destino de liquidación se congela como snapshot al solicitarla (spec §38).
 */
data class Operation(
    val id: String,
    val type: CommercialType,
    val pairId: String,
    val sourceCurrencyCode: String,
    val targetCurrencyCode: String,
    val requestedAmount: Money,
    /** Estimación previa; no es vinculante (spec §20–21). */
    val estimatedTargetAmount: Money?,
    val estimateRateId: String?,
    /** Snapshot de la tasa aplicada tras verificar el origen. */
    val appliedRateId: String?,
    val appliedRateValue: BigDecimal?,
    val appliedRateAt: Long?,
    /** Verificado origen. */
    val sourceMovementId: String?,
    /** Verificado destino. */
    val destinationMovementId: String?,
    /** Snapshot del canal/destino utilizado para liquidar. */
    val destinationId: String?,
    val destinationSnapshot: String?,
    val finalTargetAmount: Money?,
    val status: OperationStatus,
    val ownerId: String,
    val createdBy: String,
    val createdAt: Long,
    val updatedAt: Long,
    val expiresAt: Long?,
    val cancelReason: String?,
    val rejectReason: String?,
    /** Hecho externo confirmado al finalizar: instante y importe del destino. */
    val destinationConfirmedAt: Long? = null,
    val destinationConfirmedAmount: Money? = null,
    /** Versión optimista persistida: detecta contexto obsoleto (expected_version). */
    val version: Int = 1,
    /** Clave de idempotencia de la creación; única cuando no es nula. */
    val idempotencyKey: String? = null,
    /** Canal de depósito mostrado al cliente al crear la operación (G-CTA-02). */
    val depositDestinationId: String? = null,
    val depositDestinationSnapshot: String? = null,
    /**
     * Autorización de cuenta de terceros (D08/ADR-009): destino, declaración
     * del titular y aprobación/rechazo de OPERACIONES. Por operación y por
     * destino; cambiar de destino invalida la autorización.
     */
    val thirdPartyDestinationId: String? = null,
    val thirdPartyDeclaredBy: String? = null,
    val thirdPartyDeclaredAt: Long? = null,
    val thirdPartyDeclaredReason: String? = null,
    val thirdPartyApprovedBy: String? = null,
    val thirdPartyApprovedAt: Long? = null,
    val thirdPartyRejectionReason: String? = null,
) {
    init {
        require(sourceCurrencyCode != targetCurrencyCode) { "Origen y destino deben ser distintos" }
        require(requestedAmount.currencyCode == sourceCurrencyCode) {
            "El monto solicitado debe estar en la moneda origen"
        }
    }

    val isTerminal: Boolean get() = status.isTerminal()

    fun canTransitionTo(target: OperationStatus): Boolean =
        target in status.allowedTransitions()
}

enum class OperationStatus(val label: String) {
    BORRADOR("Borrador"),
    PENDIENTE("Pendiente"),
    EN_VERIFICACION("En verificación"),
    PENDIENTE_LIQUIDACION("Pendiente de liquidación"),
    EN_LIQUIDACION("En liquidación"),
    FINALIZADA("Finalizada"),
    CANCELADA("Cancelada"),
    EXPIRADA("Expirada"),
    RECHAZADA("Rechazada"),
    ;

    fun isTerminal(): Boolean = this in TERMINAL

    fun canTransitionTo(target: OperationStatus): Boolean = target in allowedTransitions()

    /** Transiciones explícitas y validadas (spec §29–32). */
    fun allowedTransitions(): Set<OperationStatus> = when (this) {
        BORRADOR -> setOf(PENDIENTE, CANCELADA)
        PENDIENTE -> setOf(EN_VERIFICACION, CANCELADA, EXPIRADA)
        EN_VERIFICACION -> setOf(PENDIENTE_LIQUIDACION, RECHAZADA, CANCELADA)
        PENDIENTE_LIQUIDACION -> setOf(EN_LIQUIDACION, CANCELADA, EXPIRADA)
        EN_LIQUIDACION -> setOf(FINALIZADA, CANCELADA)
        FINALIZADA, CANCELADA, EXPIRADA, RECHAZADA -> emptySet()
    }

    companion object {
        val TERMINAL = setOf(FINALIZADA, CANCELADA, EXPIRADA, RECHAZADA)
    }
}
