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
    /** Sentido del canal: DEPOSITO = el cliente deposita aquí; PAGO = se le paga al cliente. */
    val direction: DestinationDirection = DestinationDirection.PAGO,
    /** Propietario del destino; null = canal de la casa (G-LIQ-03). */
    val ownerId: String? = null,
    /** Predeterminado del propietario para esa moneda/dirección (G-LIQ-03). */
    val isDefault: Boolean = false,
    val active: Boolean = true,
    val validFrom: Long,
    val validUntil: Long?,
    val createdBy: String,
    val createdAt: Long,
    /** Cuenta de un tercero (D08/ADR-009): exige autorización por operación. */
    val thirdParty: Boolean = false,
    /**
     * Capacidad mensual opcional del canal en su moneda (rescate de la app
     * origen, ADR-044): null = sin límite. Al superarse el acumulado del mes
     * se genera una incidencia informativa; nunca bloquea el hecho.
     */
    val monthlyLimit: Money? = null,
) {
    init {
        require(label.isNotBlank()) { "El destino requiere etiqueta" }
        require(institution.isNotBlank()) { "El destino requiere institución" }
        require(validUntil == null || validUntil > validFrom) { "Vigencia inválida" }
        require(monthlyLimit == null || monthlyLimit.currencyCode == currencyCode) {
            "El límite mensual debe estar en la moneda del destino"
        }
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

enum class DestinationDirection(val label: String) {
    DEPOSITO("Depósito del cliente"),
    PAGO("Pago al cliente"),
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
