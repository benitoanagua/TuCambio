package com.tucambio.app.domain.report

import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.reports.ReportExport
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class ReportExportTest {

    private fun mov(id: String, dir: MovementDirection, status: MovementStatus,
                    code: String = "USD", amount: String = "10.00",
                    at: Long = 1000L, counterparty: String? = null) =
        Movement(id = id, currencyCode = code, amount = Money(code, BigDecimal(amount)),
            direction = dir, effectiveAt = at, institution = null, reference = "REF-$id",
            accountLabel = null, operationId = null, operationRole = null, status = status,
            verifiedAt = if (status == MovementStatus.CONFIRMADO) at else null,
            verifiedBy = null, notes = null, createdBy = "tester", createdAt = at,
            idempotencyKey = "k-$id", kind = MovementKind.EXTERNO, counterpartyName = counterparty)

    private fun op(id: String, status: OperationStatus = OperationStatus.PENDIENTE,
                   at: Long = 500L) =
        Operation(id = id, type = CommercialType.COMPRA, pairId = "P1",
            sourceCurrencyCode = "USD", targetCurrencyCode = "ARS",
            requestedAmount = Money("USD", BigDecimal("100")),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
            sourceMovementId = null, destinationMovementId = null, destinationId = null,
            destinationSnapshot = null, finalTargetAmount = null, status = status,
            ownerId = "u1", createdBy = "u1", createdAt = at, updatedAt = at,
            expiresAt = null, cancelReason = null, rejectReason = null)

    private fun inc(id: String, status: IncidenceStatus = IncidenceStatus.ABIERTA,
                    desc: String = "d") =
        Incidence(id = id, type = IncidenceType.VERIFICACION, entityType = "MOVIMIENTO",
            entityId = "m1", description = desc, status = status, resolution = null,
            createdBy = "u1", createdAt = 10L, resolvedBy = null, resolvedAt = null)

    private fun payout(id: String, code: String, amount: String) =
        PayoutRecord(id = id, operationId = "op1", destinationId = null,
            amount = Money(code, BigDecimal(amount)), paidAt = 200L, reference = "R",
            institution = "Banco", registeredBy = "u1", registeredAt = 200L,
            idempotencyKey = "k-$id", batchId = null)

    @Test
    fun `confirmedNetByCurrency suma solo confirmados con signo por direccion`() {
        val movs = listOf(
            mov("m1", MovementDirection.INGRESO, MovementStatus.CONFIRMADO, amount = "100.00"),
            mov("m2", MovementDirection.EGRESO, MovementStatus.CONFIRMADO, amount = "30.00"),
            mov("m3", MovementDirection.INGRESO, MovementStatus.DECLARADO, amount = "999.00"),
            mov("m4", MovementDirection.EGRESO, MovementStatus.NO_CONFIRMADO, amount = "50.00"),
        )
        val net = ReportExport.confirmedNetByCurrency(movs)
        assertEquals(BigDecimal("70.00").stripTrailingZeros(), net["USD"]!!.stripTrailingZeros())
        assertEquals(1, net.size)
    }

    @Test
    fun `operationsCsv incluye cabecera, campos y conteo de estados`() {
        val csv = ReportExport.operationsCsv(listOf(op("o1"), op("o2", OperationStatus.FINALIZADA)))
        val lines = csv.trimEnd().lines()
        assertEquals(4, lines.size) // cabecera + 2 filas + TOTAL
        assertTrue(lines[0].contains("\"id\",\"tipo\",\"estado\""))
        assertTrue(lines[1].contains("PENDIENTE"))
        assertTrue(lines[2].contains("FINALIZADA"))
    }

    @Test
    fun `movementsCsv escapa comillas y separadores`() {
        val m = mov("m1", MovementDirection.INGRESO, MovementStatus.CONFIRMADO,
            counterparty = "Juan, \"Pepe\"")
        val csv = ReportExport.movementsCsv(listOf(m))
        assertTrue(csv.contains("\"Juan, \"\"Pepe\"\"\""))
        assertTrue(csv.contains("CONFIRMADO"))
    }

    @Test
    fun `payoutsCsv agrupa totales por moneda`() {
        val csv = ReportExport.payoutsCsv(listOf(
            payout("p1", "ARS", "100.00"), payout("p2", "ARS", "50.50"),
            payout("p3", "USD", "10.00")))
        assertTrue(csv.contains("ARS=150.50"))
        assertTrue(csv.contains("USD=10.00"))
    }

    @Test
    fun `closingsCsv incluye saldos y reabiertos`() {
        val c = CajaClosing(id = "c1", closedBy = "admin", closedAt = 999L,
            balancesSnapshot = """{"USD":"1.00"}""", note = null, periodStart = 1L,
            totalsSnapshot = "USD:in=5", forceReason = null,
            reopenedAt = 1000L, reopenedBy = "admin", reopenReason = "error")
        val csv = ReportExport.closingsCsv(listOf(c))
        assertTrue(csv.contains("1000:admin:error"))
        assertTrue(csv.contains("{\"\"USD\"\":\"\"1.00\"\"}"))
    }

    @Test
    fun `arqueoCsv lista saldos por moneda y movimientos no asociados`() {
        val movs = listOf(mov("m9", MovementDirection.EGRESO, MovementStatus.DECLARADO, code = "BOB"))
        val csv = ReportExport.arqueoCsv(
            mapOf("USD" to BigDecimal("12.34"), "BOB" to BigDecimal("-1.00")), movs)
        assertTrue(csv.contains("SALDO_CONFIRMADO"))
        assertTrue(csv.contains("12.34"))
        assertTrue(csv.contains("-1"))
        assertTrue(csv.contains("SIN_OPERACION"))
    }

    @Test
    fun `todas las entidades exportan sin excepcion con listas vacias`() {
        // Con lista vacía cada exportador emite cabecera + fila de totales (excepto arqueo).
        assertEquals(2, ReportExport.operationsCsv(emptyList()).trimEnd().lines().size)
        assertEquals(2, ReportExport.movementsCsv(emptyList()).trimEnd().lines().size)
        assertEquals(2, ReportExport.payoutsCsv(emptyList()).trimEnd().lines().size)
        assertEquals(2, ReportExport.incidencesCsv(emptyList()).trimEnd().lines().size)
        assertEquals(2, ReportExport.closingsCsv(emptyList()).trimEnd().lines().size)
        assertEquals(1, ReportExport.arqueoCsv(emptyMap(), emptyList()).trimEnd().lines().size)
    }
}
