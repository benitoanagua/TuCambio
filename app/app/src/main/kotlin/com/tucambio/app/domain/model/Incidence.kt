package com.tucambio.app.domain.model

/**
 * Incidencia: mecanismo transversal que registra un problema sin borrar ni
 * reemplazar el hecho económico original (spec §33, INV11).
 */
data class Incidence(
    val id: String,
    val type: IncidenceType,
    val entityType: String,
    val entityId: String,
    val description: String,
    val status: IncidenceStatus,
    val resolution: String?,
    val createdBy: String,
    val createdAt: Long,
    val resolvedBy: String?,
    val resolvedAt: Long?,
) {
    init {
        require(description.isNotBlank()) { "La incidencia requiere descripción" }
    }

    fun canTransitionTo(target: IncidenceStatus): Boolean = when (status) {
        IncidenceStatus.ABIERTA -> target in setOf(IncidenceStatus.EN_REVISION, IncidenceStatus.RESUELTA, IncidenceStatus.DESCARTADA)
        IncidenceStatus.EN_REVISION -> target in setOf(IncidenceStatus.RESUELTA, IncidenceStatus.DESCARTADA, IncidenceStatus.ABIERTA)
        IncidenceStatus.RESUELTA, IncidenceStatus.DESCARTADA -> false
    }
}

enum class IncidenceType(val label: String) {
    DIFERENCIA_MONTO_MENOR("Diferencia de monto (menor)"),
    DIFERENCIA_MONTO_MAYOR("Diferencia de monto (mayor)"),
    COMPROBANTE_DUPLICADO("Comprobante duplicado"),
    COMPROBANTE_INCORRECTO("Comprobante incorrecto"),
    MOVIMIENTO_NO_ASOCIADO("Movimiento no asociado"),
    PAGO_INSUFICIENTE("Pago de destino insuficiente"),
    PAGO_EXCESIVO("Pago de destino excesivo"),
    CANAL_NO_DISPONIBLE("Canal no disponible"),
    FUERA_VENTANA_DEPOSITO("Depósito fuera de ventana configurada"),
    SIN_TASA_APLICABLE("Sin tasa aplicable"),
    VERIFICACION("Problema de verificación"),
    LIMITE_CREDITO_EXCEDIDO("Límite de crédito excedido"),
    LIMITE_MENSUAL_CANAL("Límite mensual de canal excedido"),
    POST_FINALIZACION("Problema posterior a finalización"),
    OTRO("Otro"),
}

enum class IncidenceStatus(val label: String) {
    ABIERTA("Abierta"),
    EN_REVISION("En revisión"),
    RESUELTA("Resuelta"),
    DESCARTADA("Descartada"),
}
