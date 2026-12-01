package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Caja: saldos derivados del libro de movimientos CONFIRMADOS (nunca un
 * número editable), ajustes contables trazables y cierres de caja.
 *
 * Regla: no se puede modificar un saldo sin registrar el movimiento
 * correspondiente — los ajustes crean un Movement kind=AJUSTE CONFIRMADO.
 */
class CajaUseCases(
    private val movements: MovementRepository,
    private val caja: CajaRepository,
    private val catalog: CatalogRepository,
    private val audit: AuditRepository,
    private val notifications: NotificationRepository,
    private val operations: OperationRepository,
    private val counterparties: CounterpartyRepository,
) {

    fun observeClosings(): Flow<List<CajaClosing>> = caja.observeClosings()
    suspend fun closings() = caja.closings()
    suspend fun balances() = movements.balancesByCurrency()
    suspend fun movements() = movements.movements()

    /**
     * Saldos por contraparte (G-CAJ-01/G-CAJ-04, ADR-007): entradas,
     * salidas, pendiente y saldo informativo "a favor/en contra" por
     * contraparte y moneda. Todo derivado de los movimientos — nunca
     * editable. Los ajustes (kind=AJUSTE) cuentan como movimientos.
     */
    suspend fun counterpartySummary(): List<CounterpartySummary> {
        val catalog = counterparties.counterparties().associateBy { it.id }
        data class Acc(
            var inAmt: java.math.BigDecimal = java.math.BigDecimal.ZERO,
            var outAmt: java.math.BigDecimal = java.math.BigDecimal.ZERO,
            var pin: java.math.BigDecimal = java.math.BigDecimal.ZERO,
            var pout: java.math.BigDecimal = java.math.BigDecimal.ZERO,
        )
        val acc = mutableMapOf<Pair<String, String>, Acc>()
        for (m in movements.movements()) {
            val cpId = m.counterpartyId ?: continue
            if (catalog[cpId]?.active != true) continue
            val key = cpId to m.currencyCode
            val a = acc.getOrPut(key) { Acc() }
            val signed = if (m.direction == MovementDirection.INGRESO) m.amount.amount
                else m.amount.amount.negate()
            when (m.status) {
                MovementStatus.CONFIRMADO ->
                    if (signed.signum() >= 0) a.inAmt = a.inAmt.add(signed)
                    else a.outAmt = a.outAmt.add(signed.negate())
                MovementStatus.DECLARADO, MovementStatus.EN_VERIFICACION ->
                    if (signed.signum() >= 0) a.pin = a.pin.add(signed)
                    else a.pout = a.pout.add(signed.negate())
                MovementStatus.NO_CONFIRMADO -> Unit
            }
        }
        return acc.map { (key, a) ->
            CounterpartySummary(
                counterparty = catalog.getValue(key.first),
                currencyCode = key.second,
                confirmedIn = a.inAmt,
                confirmedOut = a.outAmt,
                pendingIn = a.pin,
                pendingOut = a.pout,
            )
        }.sortedWith(compareBy({ it.counterparty.name }, { it.currencyCode }))
    }

    /**
     * Ajuste contable: registra un movimiento AJUSTE ya CONFIRMADO con
     * motivo obligatorio. INGRESO aumenta el saldo, EGRESO lo disminuye.
     */
    suspend fun registerAdjustment(
        actor: UserProfile,
        currencyCode: String,
        amount: Money,
        direction: MovementDirection,
        reason: String,
        idempotencyKey: String? = null,
    ): Movement {
        actor.require(Capability.ADMINISTRAR)
        require(reason.isNotBlank()) { "El ajuste requiere motivo" }
        require(amount.isPositive()) { "El monto debe ser positivo" }
        require(amount.currencyCode == Currency.codeOf(currencyCode)) { "Moneda inconsistente" }

        idempotencyKey?.let { movements.findByIdempotencyKey(it)?.let { m -> return m } }

        val movement = Movement(
            id = Ids.newId("mov"),
            currencyCode = amount.currencyCode,
            amount = amount,
            direction = direction,
            effectiveAt = System.currentTimeMillis(),
            institution = "Ajuste contable",
            reference = null,
            accountLabel = null,
            operationId = null,
            operationRole = null,
            status = MovementStatus.CONFIRMADO,
            verifiedAt = System.currentTimeMillis(),
            verifiedBy = actor.id,
            notes = "AJUSTE: $reason",
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
            idempotencyKey = idempotencyKey,
            kind = MovementKind.AJUSTE,
        )
        movements.upsertMovement(movement)
        audit.audit("Movement", movement.id, "BALANCE_ADJUSTMENT", actor,
            "${direction.label} ${amount.toPlainString()} ${amount.currencyCode} — $reason")
        notifications.notify("Ajuste registrado",
            "${direction.label} ${amount.toPlainString()} ${amount.currencyCode}: $reason")
        return movement
    }

    /**
     * Cierre de caja del día (G-CAJ-02/PR-17):
     * - Idempotente por día: un cierre vigente del mismo día bloquea uno nuevo.
     * - Congela saldos + totales del período (desde el cierre anterior no
     *   reabierto): ingresos/egresos y conteo por moneda.
     * - Operaciones no terminales o movimientos DECLARADOS bloquean el cierre
     *   salvo `forceReason`.
     * La reapertura se hace con [reopenCaja] y queda auditada.
     */
    suspend fun closeCaja(actor: UserProfile, note: String?, forceReason: String? = null): CajaClosing {
        actor.require(Capability.ADMINISTRAR)
        val now = System.currentTimeMillis()
        val all = caja.closings()
        val valid = all.filter { !it.isReopened }

        // Un cierre vigente del mismo día (UTC) impide duplicar el cierre.
        val dayStart = now - (now % 86_400_000L)
        require(valid.none { it.closedAt >= dayStart }) {
            "Ya existe un cierre vigente para hoy; reábrelo para rehacerlo"
        }

        val periodStart = valid.maxByOrNull { it.closedAt }?.closedAt ?: 0L

        // Totales del período por moneda (solo CONFIRMADO mueve dinero).
        val periodMovements = movements.movements()
            .filter { it.effectiveAt > periodStart && it.effectiveAt <= now }
        val totals = periodMovements
            .filter { it.status == MovementStatus.CONFIRMADO }
            .groupBy { it.currencyCode }
            .mapValues { (_, list) ->
                val ins = list.filter { it.direction == MovementDirection.INGRESO }
                    .fold(BigDecimal.ZERO) { acc, m -> acc + m.amount.amount }
                val outs = list.filter { it.direction == MovementDirection.EGRESO }
                    .fold(BigDecimal.ZERO) { acc, m -> acc + m.amount.amount }
                "in=${ins.setScale(8, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()}" +
                    ",out=${outs.setScale(8, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()}" +
                    ",n=${list.size}"
            }
        val totalsSnapshot = totals.entries.joinToString(";") { "${it.key}:${it.value}" }

        // Pendientes que bloquean el cierre salvo motivo explícito.
        val pendingMovements = movements.movements()
            .count { it.status == MovementStatus.DECLARADO }
        val pendingOps = operations.operationsByStatus(
            OperationStatus.entries.filter { !it.isTerminal() }.toSet()
        ).size
        val pending = pendingMovements + pendingOps
        if (pending > 0) {
            require(!forceReason.isNullOrBlank()) {
                "Hay $pending pendientes (operaciones/movimientos); indica un motivo para forzar el cierre"
            }
        }

        val balances = movements.balancesByCurrency()
        val snapshot = balances.entries.joinToString(";") { (code, value) ->
            "$code=${value.setScale(8, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()}"
        }
        // Ventana de gracia de reapertura (spec 11/13, ADR-011): se congela
        // al cerrar según la configuración vigente; null = 30 min por defecto.
        val reopenWindowMinutes = catalog.settings().cajaReopenWindowMinutes ?: 30
        val closing = CajaClosing(
            id = Ids.newId("caja"),
            closedBy = actor.id,
            closedAt = now,
            balancesSnapshot = snapshot,
            note = note?.takeIf { it.isNotBlank() },
            periodStart = periodStart.takeIf { it > 0 },
            totalsSnapshot = totalsSnapshot.ifBlank { null },
            forceReason = forceReason?.takeIf { it.isNotBlank() && pending > 0 },
            reopenWindowEndsAt = now + reopenWindowMinutes * 60_000L,
        )
        caja.upsertClosing(closing)
        audit.audit("CajaClosing", closing.id, "CAJA_CLOSED", actor,
            "balances=${balances.keys.joinToString()} period=${closing.periodStart ?: 0} " +
                "pending=$pending" + (closing.forceReason?.let { " forced:$it" } ?: ""))
        return closing
    }

    /**
     * Reabre un cierre dentro de su ventana de gracia (spec 11/13, ADR-011):
     * solo ADMIN, motivo opcional, y únicamente mientras `reopenWindowEndsAt`
     * siga vigente. El registro reabierto queda en el historial y el
     * siguiente [closeCaja] recalcula y genera un cierre nuevo que lo
     * sustituye como vigente.
     */
    suspend fun reopenCaja(actor: UserProfile, closingId: String, reason: String?): CajaClosing {
        actor.require(Capability.ADMINISTRAR)
        val closing = caja.closings().firstOrNull { it.id == closingId }
            ?: error("Cierre inexistente")
        require(closing.canReopenAt(System.currentTimeMillis())) {
            "La ventana de gracia para reabrir este cierre ya venció " +
                "(reopenWindowEndsAt=${closing.reopenWindowEndsAt ?: "sin ventana"})"
        }
        val reopened = closing.copy(
            reopenedAt = System.currentTimeMillis(),
            reopenedBy = actor.id,
            reopenReason = reason?.takeIf { it.isNotBlank() }?.trim(),
        )
        caja.upsertClosing(reopened)
        audit.audit("CajaClosing", closingId, "CAJA_REOPENED", actor,
            reason?.takeIf { it.isNotBlank() }?.trim() ?: "sin motivo")
        notifications.notify("Cierre reabierto",
            "${closingId}${reason?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}",
            "CajaClosing", closingId)
        return reopened
    }

    /**
     * Reversión de un ajuste contable (G-CAJ-03/PR-18): crea el contra-ajuste
     * enlazado que deja el efecto neto en cero. Idempotente por movimiento
     * original: un segundo intento devuelve la reversión existente.
     */
    suspend fun reverseAdjustment(
        actor: UserProfile,
        movementId: String,
        reason: String,
    ): Movement {
        actor.require(Capability.ADMINISTRAR)
        require(reason.isNotBlank()) { "La reversión requiere motivo" }
        val original = movements.movement(movementId)
            ?: error("Movimiento inexistente")
        require(original.kind == MovementKind.AJUSTE) {
            "Solo se pueden revertir ajustes contables"
        }
        require(original.status == MovementStatus.CONFIRMADO) {
            "Solo se revierten ajustes confirmados"
        }
        // Idempotencia: ya existe una reversión enlazada a este movimiento.
        movements.movements().firstOrNull {
            it.kind == MovementKind.AJUSTE && it.reference == movementId
        }?.let { return it }

        val reversal = Movement(
            id = Ids.newId("mov"),
            currencyCode = original.currencyCode,
            amount = original.amount,
            direction = when (original.direction) {
                MovementDirection.INGRESO -> MovementDirection.EGRESO
                MovementDirection.EGRESO -> MovementDirection.INGRESO
            },
            effectiveAt = System.currentTimeMillis(),
            institution = "Reversión de ajuste",
            reference = movementId,
            accountLabel = null,
            operationId = null,
            operationRole = null,
            status = MovementStatus.CONFIRMADO,
            verifiedAt = System.currentTimeMillis(),
            verifiedBy = actor.id,
            notes = "REVERSA de $movementId: $reason",
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
            idempotencyKey = "reversal-$movementId",
            kind = MovementKind.AJUSTE,
        )
        movements.upsertMovement(reversal)
        audit.audit("Movement", reversal.id, "BALANCE_ADJUSTMENT_REVERSED", actor,
            "reverts=$movementId ${original.direction.label} ${original.amount.toPlainString()} " +
                "${original.currencyCode} — $reason")
        notifications.notify("Ajuste revertido",
            "${original.amount.toPlainString()} ${original.currencyCode}: $reason")
        return reversal
    }

    /** Reporte de movimientos filtrado (para historial/reportes). */
    suspend fun reportMovements(
        currencyCode: String?,
        operationId: String?,
        onlyConfirmed: Boolean,
    ): List<Movement> = movements.movements().filter { m ->
        (currencyCode == null || m.currencyCode == currencyCode) &&
            (operationId == null || m.operationId == operationId) &&
            (!onlyConfirmed || m.status == MovementStatus.CONFIRMADO)
    }.sortedByDescending { it.effectiveAt }
}
