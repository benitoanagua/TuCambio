package com.tucambio.app

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.service.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentVerifierTest {

    private val factory = PaymentVerifierFactory()

    @Test
    fun `fabrica resuelve metodo manual`() {
        assertTrue(factory.resolve(VerificationMethod.MANUAL) is ManualVerifier)
    }

    @Test
    fun `metodo no implementado usa fallback manual sin confirmar`() {
        val verifier = factory.resolve(VerificationMethod.QR_SCAN)
        assertTrue(verifier is ManualVerifier)

        val result = verifier.verify(
            PaymentVerificationRequest(destination(), movement()),
        )
        assertSame(PaymentVerificationResult.RequiresManualReview, result)
    }

    @Test
    fun `metodo nulo usa fallback manual`() {
        assertTrue(factory.resolve(null) is ManualVerifier)
    }

    @Test
    fun `fabrica prioriza verificador registrado para el metodo`() {
        val reference = ReferenceVerifier()
        val customFactory = PaymentVerifierFactory(listOf(ManualVerifier(), reference))

        assertSame(reference, customFactory.resolve(VerificationMethod.REFERENCE))
    }

    @Test
    fun `fabrica rechaza verificadores duplicados para el mismo metodo`() {
        try {
            PaymentVerifierFactory(listOf(ManualVerifier(), ManualVerifier()))
            throw AssertionError("Se esperaba rechazo de métodos duplicados")
        } catch (expected: IllegalArgumentException) {
            assertEquals(
                "No se puede registrar más de un PaymentVerifier por método",
                expected.message,
            )
        }
    }

    private class ReferenceVerifier : PaymentVerifier {
        override val method = VerificationMethod.REFERENCE
        override fun verify(request: PaymentVerificationRequest) =
            PaymentVerificationResult.RequiresManualReview
    }

    private fun destination() = Destination(
        id = "destination-1",
        label = "Cuenta de prueba",
        institution = "Banco de prueba",
        currencyCode = "USD",
        channelType = ChannelType.BANK_TRANSFER,
        accountHolder = null,
        accountNumber = "123",
        walletAddress = null,
        qrPayload = null,
        verificationMethod = VerificationMethod.QR_SCAN,
        validFrom = 1L,
        validUntil = null,
        createdBy = "admin",
        createdAt = 1L,
    )

    private fun movement() = Movement(
        id = "movement-1",
        currencyCode = "USD",
        amount = Money.of("USD", "10"),
        direction = MovementDirection.INGRESO,
        effectiveAt = 1L,
        effectiveZone = "UTC",
        institution = "Banco de prueba",
        reference = "REF-1",
        accountLabel = null,
        operationId = null,
        operationRole = null,
        status = MovementStatus.DECLARADO,
        verifiedAt = null,
        verifiedBy = null,
        notes = null,
        createdBy = "socio",
        createdAt = 1L,
        idempotencyKey = null,
        kind = MovementKind.EXTERNO,
        counterpartyName = null,
    )
}
