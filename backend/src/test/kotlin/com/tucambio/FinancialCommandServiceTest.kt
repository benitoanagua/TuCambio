package com.tucambio

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class FinancialCommandServiceTest {
    private val actor = UUID.fromString("10000000-0000-0000-0000-000000000001")
    private val tenant = UUID.fromString("20000000-0000-0000-0000-000000000001")
    private val repository = CapturingRepository()
    private val service = FinancialCommandService(repository)

    @Test
    fun sameTypedRequestProducesStableSha256AndPreservesIdempotencyKey() {
        val request = CreateCurrencyRequest("BOB", "Boliviano", 2)

        service.createCurrency(actor, tenant, request, "request-1")
        val firstHash = repository.lastHash!!.copyOf()
        service.createCurrency(actor, tenant, request, "request-1")

        assertContentEquals(firstHash, repository.lastHash)
        assertEquals("request-1", repository.lastKey)
        assertEquals(32, repository.lastHash!!.size)
    }

    @Test
    fun changedRequestProducesDifferentSha256() {
        service.createCurrency(actor, tenant, CreateCurrencyRequest("BOB", "Boliviano", 2), "request-1")
        val firstHash = repository.lastHash!!.copyOf()

        service.createCurrency(actor, tenant, CreateCurrencyRequest("USD", "US Dollar", 2), "request-1")

        assertNotEquals(firstHash.toList(), repository.lastHash!!.toList())
    }

    @Test
    fun settlementCommandsForwardKeyAndHash() {
        val opId = "30000000-0000-0000-0000-0000000000aa"
        service.paySettlement(actor, tenant, PaySettlementRequest(
            operationId = opId, amount = "696.00",
            paidAt = "2026-06-15T12:00:00Z", reference = "PAY-1",
            institution = "Banco X",
        ), "pay-1")
        assertEquals("pay-1", repository.lastKey)
        assertEquals(32, repository.lastHash!!.size)

        service.finalizeSettlement(actor, tenant,
            FinalizeSettlementRequest(operationId = opId), "fin-1")
        assertEquals("fin-1", repository.lastKey)
        assertEquals(32, repository.lastHash!!.size)

        service.paySettlementBatch(actor, tenant, PaySettlementBatchRequest(
            operationIds = listOf(opId, "30000000-0000-0000-0000-0000000000bb"),
            amount = "1392.00", currencyCode = "BOB",
            paidAt = "2026-06-15T12:00:00Z", reference = "PAY-B1",
            institution = "Banco X",
        ), "batch-1")
        assertEquals("batch-1", repository.lastKey)
        assertEquals(32, repository.lastHash!!.size)
    }

    @Test
    fun missingSyncCommandsForwardKeyAndHash() {
        val opId = "30000000-0000-0000-0000-0000000000aa"
        val movId = "30000000-0000-0000-0000-0000000000cc"

        service.unassociateMovement(actor, tenant,
            UnassociateMovementRequest(movementId = movId), "unassoc-1")
        assertEquals("unassoc-1", repository.lastKey)
        assertEquals(32, repository.lastHash!!.size)

        service.updateOperationDraft(actor, tenant, UpdateOperationDraftRequest(
            operationId = opId, requestedAmount = "150.00", expectedVersion = 1,
        ), "draft-1")
        assertEquals("draft-1", repository.lastKey)
        assertEquals(32, repository.lastHash!!.size)
    }

    private class CapturingRepository : FinancialCommandRepository {
        var lastHash: ByteArray? = null
        var lastKey: String? = null

        private fun capture(key: String, hash: ByteArray): JsonObject {
            lastKey = key
            lastHash = hash.copyOf()
            return buildJsonObject {
                put("resourceId", "30000000-0000-0000-0000-000000000001")
                put("replayed", false)
            }
        }

        override fun createCurrency(actorId: UUID, tenantId: UUID, request: CreateCurrencyRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun createCurrencyPair(actorId: UUID, tenantId: UUID, request: CreateCurrencyPairRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun createCurrencyRate(actorId: UUID, tenantId: UUID, request: CreateCurrencyRateRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun createOperation(actorId: UUID, tenantId: UUID, request: CreateFinancialOperationRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun createMovement(actorId: UUID, tenantId: UUID, request: CreateExternalMovementRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun associateMovement(actorId: UUID, tenantId: UUID, request: AssociateExternalMovementRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun transitionMovement(actorId: UUID, tenantId: UUID, movementId: String, request: TransitionExternalMovementRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun unassociateMovement(actorId: UUID, tenantId: UUID, request: UnassociateMovementRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun updateOperationDraft(actorId: UUID, tenantId: UUID, request: UpdateOperationDraftRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun paySettlement(actorId: UUID, tenantId: UUID, request: PaySettlementRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun paySettlementBatch(actorId: UUID, tenantId: UUID, request: PaySettlementBatchRequest, key: String, hash: ByteArray) = capture(key, hash)
        override fun finalizeSettlement(actorId: UUID, tenantId: UUID, request: FinalizeSettlementRequest, key: String, hash: ByteArray) = capture(key, hash)
    }
}
