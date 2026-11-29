package com.tucambio.app.ui.reports

import com.tucambio.app.domain.model.*
import java.math.BigDecimal

/**
 * Constructores CSV de reportes (G-REP-01/PR-24). Funciones puras y
 * testeables: los totales se derivan de los mismos datos del dominio,
 * nunca recalculan saldos por otra vía.
 */
object ReportExport {

    private fun esc(value: String?): String =
        "\"" + (value ?: "").replace("\"", "\"\"") + "\""

    private fun row(vararg cells: Any?): String =
        cells.joinToString(",") { esc(it?.toString()) }

    private fun totalsRow(label: String, sums: Map<String, BigDecimal>): String =
        row(label, sums.entries.joinToString(";") { "${it.key}=${it.value.toPlainString()}" })

    /** Suma con signo de movimientos confirmados por moneda. */
    fun confirmedNetByCurrency(movements: List<Movement>): Map<String, BigDecimal> {
        val result = mutableMapOf<String, BigDecimal>()
        for (m in movements.filter { it.status == MovementStatus.CONFIRMADO }) {
            val signed = if (m.direction == MovementDirection.INGRESO) {
                m.amount.amount
            } else {
                m.amount.amount.negate()
            }
            result[m.currencyCode] = (result[m.currencyCode] ?: BigDecimal.ZERO).add(signed)
        }
        return result
    }

    fun operationsCsv(operations: List<Operation>): String = buildString {
        appendLine(row("id", "tipo", "estado", "moneda_origen", "moneda_destino",
            "monto_solicitado", "monto_final", "creada"))
        operations.forEach { op ->
            appendLine(row(op.id, op.type.name, op.status.name, op.sourceCurrencyCode,
                op.targetCurrencyCode, op.requestedAmount.toPlainString(),
                op.finalTargetAmount?.toPlainString().orEmpty(), op.createdAt.toString()))
        }
        val byStatus = operations.groupingBy { it.status.name }.eachCount()
            .entries.joinToString(";") { "${it.key}=${it.value}" }
        appendLine(row("TOTAL", "", "", "", "", operations.size.toString(), "", byStatus))
    }

    fun movementsCsv(movements: List<Movement>): String = buildString {
        appendLine(row("id", "direccion", "estado", "moneda", "monto", "fecha_efectiva",
            "operacion", "referencia", "ordenante"))
        movements.forEach { m ->
            appendLine(row(m.id, m.direction.name, m.status.name, m.currencyCode,
                m.amount.toPlainString(), m.effectiveAt.toString(),
                m.operationId.orEmpty(), m.reference.orEmpty(), m.counterpartyName.orEmpty()))
        }
        appendLine(totalsRow("NETO_CONFIRMADO", confirmedNetByCurrency(movements)))
    }

    fun payoutsCsv(payouts: List<PayoutRecord>): String = buildString {
        appendLine(row("id", "operacion", "moneda", "monto", "fecha_pago",
            "referencia", "lote"))
        payouts.forEach { p ->
            appendLine(row(p.id, p.operationId, p.amount.currencyCode,
                p.amount.toPlainString(), p.paidAt.toString(),
                p.reference.orEmpty(), p.batchId.orEmpty()))
        }
        val sums = payouts.groupBy { it.amount.currencyCode }
            .mapValues { (_, l) -> l.fold(BigDecimal.ZERO) { a, p -> a + p.amount.amount } }
        appendLine(totalsRow("TOTAL", sums))
    }

    fun incidencesCsv(incidences: List<Incidence>): String = buildString {
        appendLine(row("id", "tipo", "estado", "entidad", "entidad_id",
            "descripcion", "creada"))
        incidences.forEach { i ->
            appendLine(row(i.id, i.type.name, i.status.name, i.entityType, i.entityId,
                i.description, i.createdAt.toString()))
        }
        val byStatus = incidences.groupingBy { it.status.name }.eachCount()
            .entries.joinToString(";") { "${it.key}=${it.value}" }
        appendLine(row("TOTAL", "", "", "", "", incidences.size.toString(), byStatus))
    }

    fun closingsCsv(closings: List<CajaClosing>): String = buildString {
        appendLine(row("id", "cerrado_por", "cerrado_en", "saldos", "nota",
            "inicio_periodo", "totales", "forzado", "reabierto"))
        closings.forEach { c ->
            appendLine(row(c.id, c.closedBy, c.closedAt, c.balancesSnapshot, c.note,
                c.periodStart, c.totalsSnapshot, c.forceReason,
                if (c.isReopened) "${c.reopenedAt}:${c.reopenedBy}:${c.reopenReason}" else ""))
        }
        appendLine(row("TOTAL", "", "", closings.size.toString(), "", "", "", "", ""))
    }

    fun arqueoCsv(balances: Map<String, BigDecimal>, unassociated: List<Movement>): String =
        buildString {
            appendLine(row("tipo", "moneda", "monto_o_detalle"))
            balances.forEach { (code, v) ->
                appendLine(row("SALDO_CONFIRMADO", code, v.toPlainString()))
            }
            unassociated.forEach { m ->
                appendLine(row("SIN_OPERACION", m.currencyCode,
                    "${m.id};${m.direction.name};${m.status.name};${m.amount.toPlainString()};${m.effectiveAt}"))
            }
        }
}
