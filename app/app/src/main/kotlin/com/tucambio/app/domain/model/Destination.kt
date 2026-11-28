package com.tucambio.app.domain.model

/**
 * Canal/Destino: datos externos mediante los cuales se realiza un pago o
 * depósito (spec §25). Soporta datos bancarios, billeteras y QR como
 * atributo del canal — nunca como concepto económico separado (spec §26).
 *
 * La configuración es histórica: una operación conserva el snapshot del
 * destino utilizado aunque el canal cambie después.
 */
data class Destination(
    val id: String,
    val label: String,
    val institution: String,
    val currencyCode: String,
    val channelType: ChannelType,
    val accountHolder: String?,
    val accountNumber: String?,
    val walletAddress: String?,
    val qrPayload: String?,
    val verificationMethod: VerificationMethod?,
    val active: Boolean = true,
    val validFrom: Long,
    val validUntil: Long?,
    val createdBy: String,
    val createdAt: Long,
) {
    init {
        require(label.isNotBlank()) { "El destino requiere etiqueta" }
        require(institution.isNotBlank()) { "El destino requiere institución" }
        require(validUntil == null || validUntil > validFrom) { "Vigencia inválida" }
    }

    fun isUsableAt(instant: Long): Boolean =
        active && instant >= validFrom && (validUntil == null || instant < validUntil)

    /** Snapshot inmutable para congelar en la operación (spec §38). */
    fun snapshot(): String =
        "id=$id|label=$label|institution=$institution|currency=$currencyCode" +
            "|type=${channelType.name}|holder=${accountHolder ?: ""}" +
            "|account=${accountNumber ?: ""}|wallet=${walletAddress ?: ""}" +
            "|qr=${qrPayload ?: ""}|verify=${verificationMethod?.name ?: ""}"

    companion object {
        fun parseSnapshot(snapshot: String): Map<String, String> =
            snapshot.split("|").mapNotNull {
                val idx = it.indexOf('=')
                if (idx <= 0) null else it.substring(0, idx) to it.substring(idx + 1)
            }.toMap()
    }
}

enum class ChannelType(val label: String) {
    BANK_TRANSFER("Transferencia bancaria"),
    WALLET("Billetera"),
    CASH("Efectivo"),
    OTHER("Otro"),
}

enum class VerificationMethod(val label: String) {
    MANUAL("Revisión manual"),
    REFERENCE("Por referencia"),
    QR_SCAN("Escaneo QR"),
}
