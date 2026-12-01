package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import java.math.BigDecimal

/**
 * Guardia de límite de crédito (ADR-038, rescate Tu-Pago-App
 * `limiteCreditoExcedido`): tras confirmar un movimiento con contraparte,
 * calcula la exposición "en contra" (confirmedOut − confirmedIn) por
 * moneda y, si supera el límite configurado, registra UNA incidencia
 * `LIMITE_CREDITO_EXCEDIDO` abierta + notificación. Es informativa:
 * nunca bloquea ni revierte el movimiento.
 */
object CreditLimitGuard {

    suspend fun checkAfterConfirm(
        counterparties: CounterpartyRepository,
        movements: MovementRepository,
        incidences: IncidenceRepository,
        notifications: NotificationRepository,
        movement: Movement,
    ) {
        val counterpartyId = movement.counterpartyId ?: return
        val cp = counterparties.counterparty(counterpartyId) ?: return
        if (!cp.active) return
        val limit = counterparties.creditLimit(counterpartyId, movement.currencyCode)
            ?: return

        var confirmedIn = BigDecimal.ZERO
        var confirmedOut = BigDecimal.ZERO
        movements.movements()
            .filter {
                it.counterpartyId == counterpartyId &&
                    it.currencyCode == movement.currencyCode &&
                    it.status == MovementStatus.CONFIRMADO
            }
            .forEach { m ->
                if (m.direction == MovementDirection.INGRESO) {
                    confirmedIn = confirmedIn.add(m.amount.amount)
                } else {
                    confirmedOut = confirmedOut.add(m.amount.amount)
                }
            }
        val exposure = confirmedOut.subtract(confirmedIn)
        if (exposure.compareTo(limit.limitAmount) <= 0) return

        // Una sola incidencia abierta por contraparte (la descripción
        // concreta la moneda y el exceso vigente).
        val alreadyOpen = incidences.openIncidencesFor("Counterparty", counterpartyId)
            .any { it.type == IncidenceType.LIMITE_CREDITO_EXCEDIDO }
        if (alreadyOpen) return

        val inc = Incidence(
            id = Ids.newId("inc"),
            type = IncidenceType.LIMITE_CREDITO_EXCEDIDO,
            entityType = "Counterparty", entityId = counterpartyId,
            description = "${cp.name} ($counterpartyId) supera su límite de crédito en " +
                "${movement.currencyCode}: exposición ${exposure.toPlainString()} > " +
                "límite ${limit.limitAmount.toPlainString()}",
            status = IncidenceStatus.ABIERTA, resolution = null,
            createdBy = "system", createdAt = System.currentTimeMillis(),
            resolvedBy = null, resolvedAt = null,
        )
        incidences.upsertIncidence(inc)
        notifications.notify(
            "Límite de crédito excedido",
            "${cp.name}: exposición ${exposure.toPlainString()} ${movement.currencyCode} " +
                "supera el límite ${limit.limitAmount.toPlainString()}",
            "Counterparty", counterpartyId,
        )
    }
}
