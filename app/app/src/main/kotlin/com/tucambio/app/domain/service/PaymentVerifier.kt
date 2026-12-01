package com.tucambio.app.domain.service

import com.tucambio.app.domain.model.Destination
import com.tucambio.app.domain.model.Movement
import com.tucambio.app.domain.model.VerificationMethod

/**
 * Contexto mínimo para verificar un movimiento contra el canal declarado.
 * La verificación no modifica ni confirma el movimiento: esa transición
 * continúa bajo control de MovementUseCases y de un actor autorizado.
 */
data class PaymentVerificationRequest(
    /** Destino declarado por la operación; nulo si el movimiento no tiene operación/destino. */
    val destination: Destination?,
    val movement: Movement,
)

/** Resultado conservador del verificador local disponible en esta fase. */
sealed interface PaymentVerificationResult {
    /** Requiere revisión humana; nunca equivale a un pago confirmado. */
    object RequiresManualReview : PaymentVerificationResult
}

/** Puerto para añadir verificadores específicos sin acoplar el dominio a proveedores. */
interface PaymentVerifier {
    val method: VerificationMethod

    fun verify(request: PaymentVerificationRequest): PaymentVerificationResult
}

/** Adaptador offline: no consulta bancos ni servicios externos y no confirma pagos. */
class ManualVerifier : PaymentVerifier {
    override val method: VerificationMethod = VerificationMethod.MANUAL

    override fun verify(request: PaymentVerificationRequest): PaymentVerificationResult =
        PaymentVerificationResult.RequiresManualReview
}

/**
 * Resuelve el método configurado. Mientras no exista un adaptador específico,
 * usa revisión manual como fallback seguro. Nunca produce una confirmación.
 */
class PaymentVerifierFactory(
    verifiers: Collection<PaymentVerifier> = listOf(ManualVerifier()),
) {
    private val verifiersByMethod = verifiers.associateBy { it.method }

    init {
        require(verifiersByMethod.size == verifiers.size) {
            "No se puede registrar más de un PaymentVerifier por método"
        }
    }

    private val manualFallback = verifiersByMethod[VerificationMethod.MANUAL] ?: ManualVerifier()

    fun resolve(method: VerificationMethod?): PaymentVerifier =
        method?.let(verifiersByMethod::get) ?: manualFallback
}
