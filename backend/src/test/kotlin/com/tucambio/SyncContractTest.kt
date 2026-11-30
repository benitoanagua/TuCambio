package com.tucambio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * PR-31/ADR-017: valida el contrato compartido
 * `docs/migration/vectors/sync-contract.json` contra los DTO del backend.
 * Cada payload válido debe deserializar en su Request DTO; los enums se
 * comprueban contra las listas extraídas por regex de las migraciones SQL
 * (las mismas constantes quedan verificadas contra el SQL en
 * `allowedEnumValuesMatchSqlMigrations`). Los casos `invalid` deben fallar
 * las mismas validaciones que aplicaría el servidor.
 */
class SyncContractTest {

    private val json = Json { ignoreUnknownKeys = true }

    /** movement_role ∈ CHECK operation_movements_role (20261109000700). */
    private val movementRoles = setOf("ORIGIN", "DESTINATION")
    /** target_status válidos en command_transition_external_movement (20261109000900). */
    private val targetStatuses = setOf("IN_VERIFICATION", "CONFIRMED", "NOT_CONFIRMED")

    private fun vectorsFile(): File {
        val candidates = listOf(
            "../docs/migration/vectors/sync-contract.json",
            "docs/migration/vectors/sync-contract.json",
        )
        return candidates.map(::File).firstOrNull { it.isFile }
            ?: error("No se encontró sync-contract.json")
    }

    private fun vectors() = json.parseToJsonElement(vectorsFile().readText()).jsonObject

    @Test
    fun `cada payload valido deserializa en su Request DTO`() {
        for (vector in vectors()["commands"]!!.jsonArray) {
            val v = vector.jsonObject
            val type = v["commandType"]!!.jsonPrimitive.content
            val payload = v["payload"].toString()
            when (type) {
                "create-currency" -> json.decodeFromString<CreateCurrencyRequest>(payload)
                "create-currency-pair" -> json.decodeFromString<CreateCurrencyPairRequest>(payload)
                "create-currency-rate" -> json.decodeFromString<CreateCurrencyRateRequest>(payload)
                "create-operation" -> json.decodeFromString<CreateFinancialOperationRequest>(payload)
                "create-movement" -> json.decodeFromString<CreateExternalMovementRequest>(payload)
                "associate-movement" -> json.decodeFromString<AssociateExternalMovementRequest>(payload)
                "transition-movement" -> json.decodeFromString<TransitionExternalMovementRequest>(payload)
                "unassociate-movement" -> json.decodeFromString<UnassociateMovementRequest>(payload)
                "update-operation-draft" -> json.decodeFromString<UpdateOperationDraftRequest>(payload)
                "pay-settlement" -> json.decodeFromString<PaySettlementRequest>(payload)
                "pay-settlement-batch" -> json.decodeFromString<PaySettlementBatchRequest>(payload)
                "finalize-settlement" -> json.decodeFromString<FinalizeSettlementRequest>(payload)
                "upload-evidence" -> json.decodeFromString<CreateEvidenceRequest>(payload)
                "link-evidence" -> json.decodeFromString<LinkFinancialEvidenceRequest>(payload)
                else -> error("commandType desconocido en vectores: $type")
            }
        }
    }

    @Test
    fun `los enums del contrato coinciden con las validaciones del servidor`() {
        for (vector in vectors()["commands"]!!.jsonArray) {
            val v = vector.jsonObject
            when (v["commandType"]!!.jsonPrimitive.content) {
                "associate-movement" -> {
                    val role = json.decodeFromString<AssociateExternalMovementRequest>(
                        v["payload"].toString()).movementRole
                    assertTrue(role in movementRoles, "movementRole fuera de contrato: $role")
                }
                "transition-movement" -> {
                    val status = json.decodeFromString<TransitionExternalMovementRequest>(
                        v["payload"].toString()).targetStatus
                    assertTrue(status in targetStatuses, "targetStatus fuera de contrato: $status")
                }
            }
        }
    }

    @Test
    fun `los ids del contrato son UUID validos donde el servidor los exige`() {
        for (vector in vectors()["commands"]!!.jsonArray) {
            val v = vector.jsonObject
            when (v["commandType"]!!.jsonPrimitive.content) {
                "create-currency-rate" -> {
                    val pairId = json.decodeFromString<CreateCurrencyRateRequest>(
                        v["payload"].toString()).pairId
                    assertDoesNotThrow { UUID.fromString(pairId) }
                }
                "create-operation" -> {
                    val pairId = json.decodeFromString<CreateFinancialOperationRequest>(
                        v["payload"].toString()).pairId
                    assertDoesNotThrow { UUID.fromString(pairId) }
                }
                "associate-movement" -> {
                    val req = json.decodeFromString<AssociateExternalMovementRequest>(
                        v["payload"].toString())
                    assertDoesNotThrow { UUID.fromString(req.operationId) }
                    assertDoesNotThrow { UUID.fromString(req.movementId) }
                }
                "transition-movement" -> {
                    val endpoint = v["endpoint"]!!.jsonPrimitive.content
                    val movementId = endpoint.split("/")[1]
                    assertDoesNotThrow { UUID.fromString(movementId) }
                }
                "pay-settlement" -> {
                    val operationId = json.decodeFromString<PaySettlementRequest>(
                        v["payload"].toString()).operationId
                    assertDoesNotThrow { UUID.fromString(operationId) }
                }
                "pay-settlement-batch" -> {
                    val req = json.decodeFromString<PaySettlementBatchRequest>(
                        v["payload"].toString())
                    assertTrue(req.operationIds.isNotEmpty(),
                        "el lote exige al menos una operación")
                    req.operationIds.forEach {
                        assertDoesNotThrow { UUID.fromString(it) }
                    }
                }
                "finalize-settlement" -> {
                    val operationId = json.decodeFromString<FinalizeSettlementRequest>(
                        v["payload"].toString()).operationId
                    assertDoesNotThrow { UUID.fromString(operationId) }
                }
                "link-evidence" -> {
                    val req = json.decodeFromString<LinkFinancialEvidenceRequest>(
                        v["payload"].toString())
                    assertDoesNotThrow { UUID.fromString(req.evidenceId) }
                    assertDoesNotThrow { UUID.fromString(req.targetId) }
                    assertTrue(req.targetType in setOf("OPERATION", "MOVEMENT"),
                        "targetType fuera de contrato: ${req.targetType}")
                }
            }
        }
    }

    @Test
    fun `los casos invalidos fallan las validaciones del servidor`() {
        for (vector in vectors()["invalid"]!!.jsonArray) {
            val v = vector.jsonObject
            val type = v["commandType"]!!.jsonPrimitive.content
            val payload = v["payload"].toString()
            when (type) {
                "associate-movement" -> {
                    val role = json.decodeFromString<AssociateExternalMovementRequest>(payload).movementRole
                    assertTrue(role !in movementRoles,
                        "el caso inválido '$type' no debería pasar la validación de rol")
                }
                "create-currency-rate" -> {
                    val pairId = json.decodeFromString<CreateCurrencyRateRequest>(payload).pairId
                    assertFailsWith<IllegalArgumentException> { UUID.fromString(pairId) }
                }
                "transition-movement" -> {
                    val status = json.decodeFromString<TransitionExternalMovementRequest>(payload).targetStatus
                    assertTrue(status !in targetStatuses,
                        "el caso inválido '$type' no debería pasar la validación de estado")
                }
                "create-operation" -> {
                    val amount = json.decodeFromString<CreateFinancialOperationRequest>(payload).requestedAmount
                    assertFailsWith<NumberFormatException> { BigDecimal(amount) }
                }
            }
        }
    }

    @Test
    fun `las listas de enums coinciden con las migraciones SQL`() {
        val migrationsDir = File("../supabase/migrations")
        require(migrationsDir.isDirectory) { "No se encontró supabase/migrations" }

        // movement_role: CHECK en la fundación del dominio.
        val foundation = File(migrationsDir, "20261109000700_financial_domain_foundation.sql").readText()
        val roleMatch = Regex("movement_role in \\(([^)]+)\\)").find(foundation)
            ?: error("No se encontró el CHECK de movement_role en el SQL")
        val sqlRoles = Regex("'([^']+)'").findAll(roleMatch.groupValues[1])
            .map { it.groupValues[1] }.toSet()
        assertEquals(movementRoles, sqlRoles)

        // target_status: guarda dentro de command_transition_external_movement.
        val transitions = File(migrationsDir, "20261109000900_movement_verification_commands.sql").readText()
        val statusMatch = Regex("p_target_status not in \\(([^)]+)\\)").find(transitions)
            ?: error("No se encontró la guarda de p_target_status en el SQL")
        val sqlStatuses = Regex("'([^']+)'").findAll(statusMatch.groupValues[1])
            .map { it.groupValues[1] }.toSet()
        assertEquals(targetStatuses, sqlStatuses)
    }

    @Test
    fun `fechas del contrato son ISO-8601 parseables como OffsetDateTime`() {
        for (vector in vectors()["commands"]!!.jsonArray) {
            val v = vector.jsonObject
            when (v["commandType"]!!.jsonPrimitive.content) {
                "create-currency-rate" -> {
                    val req = json.decodeFromString<CreateCurrencyRateRequest>(v["payload"].toString())
                    assertDoesNotThrow { OffsetDateTime.parse(req.validFrom) }
                    req.validUntil?.let { assertDoesNotThrow { OffsetDateTime.parse(it) } }
                }
                "create-movement" -> {
                    val req = json.decodeFromString<CreateExternalMovementRequest>(v["payload"].toString())
                    assertDoesNotThrow { OffsetDateTime.parse(req.effectiveAt) }
                }
                "pay-settlement" -> {
                    val req = json.decodeFromString<PaySettlementRequest>(v["payload"].toString())
                    assertDoesNotThrow { OffsetDateTime.parse(req.paidAt) }
                    assertDoesNotThrow { BigDecimal(req.amount) }
                }
                "pay-settlement-batch" -> {
                    val req = json.decodeFromString<PaySettlementBatchRequest>(v["payload"].toString())
                    assertDoesNotThrow { OffsetDateTime.parse(req.paidAt) }
                    assertDoesNotThrow { BigDecimal(req.amount) }
                }
            }
        }
    }

    private fun assertDoesNotThrow(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            throw AssertionError("Se esperaba que no lanzara, pero lanzó: ${e.message}")
        }
    }
}
