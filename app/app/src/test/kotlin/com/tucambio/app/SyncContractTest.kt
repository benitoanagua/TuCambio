package com.tucambio.app

import com.tucambio.app.application.SyncPayloads
import com.tucambio.app.domain.model.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigDecimal

/**
 * PR-31/ADR-017: los payloads que genera `SyncPayloads` deben coincidir
 * con el contrato compartido `docs/migration/vectors/sync-contract.json`,
 * que el backend también valida (SyncContractTest). Los fixtures usan ids
 * con formato UUID porque el contrato define el payload que viaja por el
 * cable tras la resolución de `remote_id_map`; la traducción de enums es
 * explícita (ORIGEN→ORIGIN, CONFIRMADO→CONFIRMED, etc.).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncContractTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val pairId = "aaaaaaaa-0000-4000-8000-000000000001"
    private val opId = "bbbbbbbb-0000-4000-8000-000000000002"
    private val movId = "cccccccc-0000-4000-8000-000000000003"
    private val rateId = "dddddddd-0000-4000-8000-000000000004"

    private fun vectors(): JsonObject {
        val candidates = listOf(
            "../../docs/migration/vectors/sync-contract.json",
            "docs/migration/vectors/sync-contract.json",
            "../docs/migration/vectors/sync-contract.json",
        )
        val file = candidates.map(::File).firstOrNull { it.isFile }
            ?: error("No se encontró sync-contract.json en el repo")
        return json.parseToJsonElement(file.readText()).jsonObject
    }

    private fun commandFor(commandType: String) = when (commandType) {
        "create-currency" -> SyncPayloads.createCurrency(
            Currency("USD", "Dólar estadounidense", "$", 2))
        "create-currency-pair" -> SyncPayloads.createCurrencyPair(
            CurrencyPair.directed(pairId, "USD", "BOB"))
        "create-currency-rate" -> SyncPayloads.createCurrencyRate(
            ExchangeRate(rateId, pairId, BigDecimal("6.91"), BigDecimal("6.96"),
                1796040000000L, 1798675200000L, 1L, "u-1"))
        "create-operation" -> SyncPayloads.createOperation(
            Operation(
                id = opId, type = CommercialType.COMPRA, pairId = pairId,
                sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
                requestedAmount = Money.of("USD", "100.00"),
                estimatedTargetAmount = null, estimateRateId = null,
                appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
                sourceMovementId = null, destinationMovementId = null,
                destinationId = null, destinationSnapshot = null,
                finalTargetAmount = null, status = OperationStatus.PENDIENTE,
                ownerId = "u-1", createdBy = "u-1",
                createdAt = 1L, updatedAt = 1L,
                expiresAt = null, cancelReason = null, rejectReason = null,
            ))
        "create-movement", "associate-movement", "transition-movement",
        "unassociate-movement",
        "pay-settlement", "pay-settlement-batch", "finalize-settlement" -> {
            val movement = Movement(
                id = movId, currencyCode = "USD",
                amount = Money.of("USD", "50.00"), direction = MovementDirection.INGRESO,
                effectiveAt = 1796032800000L, institution = null,
                reference = "REF-100", accountLabel = null,
                operationId = opId, operationRole = MovementOperationRole.ORIGEN,
                status = MovementStatus.DECLARADO, verifiedAt = null, verifiedBy = null,
                notes = "Depósito ventanilla", createdBy = "u-1", createdAt = 1L,
                idempotencyKey = null,
            )
            when (commandType) {
                "create-movement" -> SyncPayloads.createMovement(movement)
                "associate-movement" -> SyncPayloads.associateMovement(movement, MovementOperationRole.ORIGEN)
                "transition-movement" -> SyncPayloads.transitionMovement(movement, MovementStatus.CONFIRMADO)!!
                "unassociate-movement" -> SyncPayloads.unassociateMovement(movement)!!
                "pay-settlement" -> SyncPayloads.paySettlement(settlementPayout(), payoutMovement())
                "pay-settlement-batch" -> SyncPayloads.paySettlementBatch(
                    settlementBatch(), settlementBatchPayouts(), settlementBatchOps())!!
                else -> SyncPayloads.finalizeSettlement(
                    settlementOperation(), settlementPayout(), payoutMovement())
            }
        }
        "update-operation-draft" -> SyncPayloads.updateOperationDraft(
            draftOperation(), seq = 1, expectedVersion = 1, previousKey = null)
        "upload-evidence" -> SyncPayloads.uploadEvidence(contractEvidence())
        "link-evidence" -> SyncPayloads.linkEvidence(
            contractEvidence(), "OPERATION", opId)
        else -> error("commandType sin fixture: $commandType")
    }

    private val evidenceId = "12121212-0000-4000-8000-00000000000c"

    private fun contractEvidence() = Evidence(
        id = evidenceId, kind = EvidenceKind.COMPROBANTE_BANCARIO,
        fileName = "comprobante.jpg", mimeType = "image/jpeg",
        sizeBytes = 48213, sha256 = "a".repeat(64),
        storagePath = "ev/$evidenceId.jpg",
        reviewStatus = EvidenceReviewStatus.PRESENTADA,
        operationId = opId, movementId = null, notes = null,
        uploadedBy = "u-1", uploadedAt = 1L,
        reviewedBy = null, reviewedAt = null, reviewNote = null,
    )

    private fun draftOperation() = Operation(
        id = opId, type = CommercialType.COMPRA, pairId = pairId,
        sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
        requestedAmount = Money.of("USD", "150.00"),
        estimatedTargetAmount = null, estimateRateId = null,
        appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
        sourceMovementId = null, destinationMovementId = null,
        destinationId = null, destinationSnapshot = null,
        finalTargetAmount = null, status = OperationStatus.BORRADOR,
        ownerId = "u-1", createdBy = "u-1",
        createdAt = 1L, updatedAt = 1L,
        expiresAt = null, cancelReason = null, rejectReason = null,
    )

    private fun settlementOperation() = Operation(
        id = opId, type = CommercialType.COMPRA, pairId = pairId,
        sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
        requestedAmount = Money.of("USD", "100.00"),
        estimatedTargetAmount = null, estimateRateId = null,
        appliedRateId = rateId, appliedRateValue = BigDecimal("6.96"), appliedRateAt = 1L,
        sourceMovementId = movId, destinationMovementId = "ffffffff-0000-4000-8000-000000000006",
        destinationId = null, destinationSnapshot = null,
        finalTargetAmount = Money.of("BOB", "696.00"), status = OperationStatus.FINALIZADA,
        ownerId = "u-1", createdBy = "u-1",
        createdAt = 1L, updatedAt = 1L,
        expiresAt = null, cancelReason = null, rejectReason = null,
    )

    private fun settlementPayout() = PayoutRecord(
        id = "eeeeeeee-0000-4000-8000-000000000005", operationId = opId,
        destinationId = null, amount = Money.of("BOB", "696.00"),
        paidAt = 1781524800000L, reference = "PAY-1", institution = "Banco Nacional",
        registeredBy = "u-1", registeredAt = 1L,
        idempotencyKey = "pay-key", batchId = null,
    )

    private fun settlementBatch() = SettlementBatch(
        id = "99999999-0000-4000-8000-000000000007",
        operationIds = listOf(opId, "bbbbbbbb-0000-4000-8000-000000000008"),
        status = SettlementBatchStatus.CREADO, createdBy = "u-1",
        createdAt = 1L, processedAt = null, note = null,
    )

    private fun settlementBatchPayouts() = listOf(
        PayoutRecord(
            id = "eeeeeeee-0000-4000-8000-00000000000a", operationId = opId,
            destinationId = null, amount = Money.of("BOB", "696.00"),
            paidAt = 1781524800000L, reference = "PAY-B1", institution = "Banco Nacional",
            registeredBy = "u-1", registeredAt = 1L,
            idempotencyKey = "pay-b-key:op-1", batchId = settlementBatch().id,
        ),
        PayoutRecord(
            id = "eeeeeeee-0000-4000-8000-00000000000b",
            operationId = "bbbbbbbb-0000-4000-8000-000000000008",
            destinationId = null, amount = Money.of("BOB", "348.00"),
            paidAt = 1781524800000L, reference = "PAY-B1", institution = "Banco Nacional",
            registeredBy = "u-1", registeredAt = 1L,
            idempotencyKey = "pay-b-key:op-2", batchId = settlementBatch().id,
        ),
    )

    private fun settlementBatchOps() = listOf(
        settlementOperation(),
        settlementOperation().copy(
            id = "bbbbbbbb-0000-4000-8000-000000000008",
            destinationMovementId = "ffffffff-0000-4000-8000-000000000009",
            finalTargetAmount = Money.of("BOB", "348.00"),
        ),
    )

    private fun payoutMovement() = Movement(
        id = "ffffffff-0000-4000-8000-000000000006", currencyCode = "BOB",
        amount = Money.of("BOB", "696.00"), direction = MovementDirection.EGRESO,
        effectiveAt = 1781524800000L, institution = "Banco Nacional",
        reference = "PAY-1", accountLabel = null,
        operationId = opId, operationRole = MovementOperationRole.DESTINO,
        status = MovementStatus.CONFIRMADO, verifiedAt = 1L, verifiedBy = "u-2",
        notes = "Pago de liquidación", createdBy = "u-1", createdAt = 1L,
        idempotencyKey = "payout-pay-key",
    )

    @Test
    fun `los 14 comandos coinciden con los vectores de contrato`() {
        val commands = vectors()["commands"]!!.jsonArray
        assertEquals(14, commands.size)
        for (vector in commands) {
            val v = vector.jsonObject
            val type = v["commandType"]!!.jsonPrimitive.content
            val generated = commandFor(type)
            assertEquals(type, generated.commandType)
            assertEquals(v["endpoint"]!!.jsonPrimitive.content, generated.endpoint)
            assertEquals(v["idempotencyKey"]!!.jsonPrimitive.content, generated.idempotencyKey)
            assertEquals(
                "payload distinto para $type",
                json.parseToJsonElement(v["payload"].toString()),
                json.parseToJsonElement(generated.payloadJson),
            )
        }
    }

    @Test
    fun `los enums se traducen explicitamente y nunca usan enum name local`() {
        assertEquals("ORIGIN", SyncPayloads.remoteMovementRole(MovementOperationRole.ORIGEN))
        assertEquals("DESTINATION", SyncPayloads.remoteMovementRole(MovementOperationRole.DESTINO))
        assertEquals("IN_VERIFICATION", SyncPayloads.remoteTargetStatus(MovementStatus.EN_VERIFICACION))
        assertEquals("CONFIRMED", SyncPayloads.remoteTargetStatus(MovementStatus.CONFIRMADO))
        assertEquals("NOT_CONFIRMED", SyncPayloads.remoteTargetStatus(MovementStatus.NO_CONFIRMADO))
        // DECLARADO no tiene transición remota: no se genera comando.
        assertNull(SyncPayloads.remoteTargetStatus(MovementStatus.DECLARADO))
        val movement = Movement(
            id = movId, currencyCode = "USD", amount = Money.of("USD", "1.00"),
            direction = MovementDirection.INGRESO, effectiveAt = 1L, institution = null,
            reference = null, accountLabel = null, operationId = null,
            operationRole = null, status = MovementStatus.DECLARADO,
            verifiedAt = null, verifiedBy = null, notes = null,
            createdBy = "u", createdAt = 1L, idempotencyKey = null,
        )
        assertNull(SyncPayloads.transitionMovement(movement, MovementStatus.DECLARADO))
    }
}
