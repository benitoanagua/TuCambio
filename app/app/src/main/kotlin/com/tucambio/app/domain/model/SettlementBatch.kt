package com.tucambio.app.domain.model

import java.math.BigDecimal

/**
 * Lote de liquidación: agrupación de operaciones para procesar pagos de
 * destino de forma conjunta. Cada operación conserva su propio estado; un
 * error en un ítem no afecta a los demás (errores parciales registrados
 * por ítem). Los reintentos son idempotentes por `idempotencyKey`.
 */
data class SettlementBatch(
    val id: String,
    val operationIds: List<String>,
    val status: SettlementBatchStatus,
    val createdBy: String,
    val createdAt: Long,
    val processedAt: Long?,
    val note: String?,
) {
    init {
        require(operationIds.isNotEmpty()) { "El lote requiere al menos una operación" }
        require(operationIds.distinct().size == operationIds.size) { "Operación duplicada en el lote" }
    }
}

enum class SettlementBatchStatus(val label: String) {
    CREADO("Creado"),
    PROCESANDO("Procesando"),
    COMPLETADO("Completado"),
    COMPLETADO_CON_ERRORES("Completado con errores"),
    CANCELADO("Cancelado"),
}

/** Resultado por ítem dentro del lote. */
data class SettlementBatchItem(
    val batchId: String,
    val operationId: String,
    val status: SettlementBatchItemStatus,
    val error: String?,
    val processedAt: Long?,
    val idempotencyKey: String,
) {
    init {
        require(idempotencyKey.isNotBlank()) { "Ítem requiere clave de idempotencia" }
    }
}

enum class SettlementBatchItemStatus(val label: String) {
    PENDIENTE("Pendiente"),
    LIQUIDADA("Liquidada"),
    ERROR("Error"),
    OMITIDA("Omitida"),
}

/** Registro de un pago de destino (hecho externo) dentro del flujo de liquidación. */
data class PayoutRecord(
    val id: String,
    val operationId: String,
    val destinationId: String?,
    val amount: Money,
    val paidAt: Long,
    val reference: String?,
    val institution: String?,
    val registeredBy: String,
    val registeredAt: Long,
    val idempotencyKey: String,
    val batchId: String?,
)

/**
 * Pago externo único que cubre un lote completo (PR-08): un solo hecho
 * bancario cuyo importe debe igualar exactamente la suma de los montos
 * finales de las operaciones del lote. El reparto por operación se hace
 * con claves de idempotencia derivadas, nunca con pagos sintéticos.
 */
data class BatchPayment(
    val amount: Money,
    val paidAt: Long,
    val reference: String,
    val institution: String,
    val idempotencyKey: String,
) {
    init {
        require(amount.isPositive()) { "El pago del lote debe ser positivo" }
        require(reference.isNotBlank()) { "El pago del lote requiere referencia" }
        require(institution.isNotBlank()) { "El pago del lote requiere institución" }
        require(idempotencyKey.isNotBlank()) { "El pago del lote requiere clave de idempotencia" }
    }
}
