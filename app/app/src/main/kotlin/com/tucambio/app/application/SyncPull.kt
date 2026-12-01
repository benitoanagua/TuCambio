package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.time.Instant

/**
 * Pull mínimo de solo lectura (C4/ADR-026).
 *
 * Descarga del servidor (autoridad sobre hechos compartidos):
 * - catálogo: monedas y pares (`GET /catalog`, query_tenant_catalog);
 * - tasas (`GET /currency-rates`, historial inmutable);
 * - estado CONFIRMED de movimientos y FINALIZED de operaciones
 *   (`GET /movements?status=CONFIRMED`, `GET /operations?status=FINALIZED`).
 *
 * Reglas (fail-safe, nunca last-write-wins):
 * - Catálogo: inserta lo ausente; nunca sobrescribe datos locales
 *   (nombres/flags locales se conservan).
 * - Tasas: inserta las que no existen localmente (misma pareja, misma
 *   ventana y mismos importes); el historial es inmutable.
 * - Operaciones/movimientos: solo se reconcilian las entidades con
 *   mapeo local→remoto (`remote_id_map`). Un hecho confirmado en
 *   servidor que la app aún no registró se aplica (misma dirección,
 *   nunca downgrade); una contradicción (p.ej. NO_CONFIRMADO local vs
 *   CONFIRMED remoto) se reporta como incidencia ABIERTA y NO se
 *   sobrescribe.
 * - Las entidades remotas sin contraparte local NO se insertan: los
 *   reads no exponen campos locales obligatorios (direction del
 *   movimiento, type de la operación) y fabricarlos violaría "no
 *   inventar". Se cuentan como `remoteOnly` en el informe.
 *
 * Todo el pull es best-effort: cualquier colección que falle devuelve
 * null y esa parte se omite; el informe refleja lo aplicado.
 */
class SyncPull(
    private val outbox: OutboxRepository,
    private val catalog: CatalogRepository,
    private val rates: RateRepository,
    private val operations: OperationRepository,
    private val movements: MovementRepository,
    private val incidences: IncidenceRepository,
    private val audit: AuditRepository,
    private val notifications: NotificationRepository? = null,
    private val txRunner: suspend (suspend () -> Unit) -> Unit,
) {

    data class PullReport(
        val currenciesAdded: Int = 0,
        val pairsAdded: Int = 0,
        val pairsMapped: Int = 0,
        val ratesAdded: Int = 0,
        val movementsSynced: Int = 0,
        val movementsUpdated: Int = 0,
        val operationsSynced: Int = 0,
        val conflicts: Int = 0,
        val remoteOnly: Int = 0,
        val failedSections: List<String> = emptyList(),
    ) {
        val applied: Boolean get() =
            currenciesAdded + pairsAdded + pairsMapped + ratesAdded +
                movementsSynced + movementsUpdated + operationsSynced +
                conflicts + remoteOnly > 0
    }

    /**
     * Ejecuta el pull. `fetchCatalog` devuelve el JsonObject de
     * `/catalog`; `fetchCollection` devuelve los items de una ruta de
     * lectura paginada (null = fallo). Devuelve null si el catálogo
     * falla (sin catálogo no tiene sentido reconciliar referencias).
     */
    suspend fun run(
        actor: UserProfile,
        organizationId: String,
        fetchCatalog: suspend () -> JsonObject?,
        fetchCollection: suspend (path: String) -> List<JsonObject>?,
    ): PullReport? {
        val catalogJson = fetchCatalog() ?: return null

        var currenciesAdded = 0
        var pairsAdded = 0
        var pairsMapped = 0
        var ratesAdded = 0
        var movementsSynced = 0
        var movementsUpdated = 0
        var operationsSynced = 0
        var conflicts = 0
        var remoteOnly = 0
        val failed = mutableListOf<String>()

        // Par remoto (uuid) → id local de par, resuelto vía remote_id_map
        // o por coincidencia de monedas; si el par no existe localmente
        // se crea con el uuid remoto como id local (identidad).
        suspend fun localPairId(remotePairId: String, base: String, quote: String): String? {
            outbox.localIdForRemote(SyncEntityTypes.PAIR, remotePairId, organizationId)
                ?.let { return it }
            catalog.pairs().firstOrNull {
                it.baseCurrencyCode == base && it.quoteCurrencyCode == quote
            }?.let { existing ->
                outbox.recordRemoteMapping(
                    RemoteIdMapping(SyncEntityTypes.PAIR, existing.id, organizationId, remotePairId))
                pairsMapped++
                return existing.id
            }
            val created = CurrencyPair.directed(remotePairId, base, quote)
            catalog.upsertPair(created)
            catalog.upsertPairConfiguration(PairConfiguration(pairId = remotePairId))
            outbox.recordRemoteMapping(
                RemoteIdMapping(SyncEntityTypes.PAIR, remotePairId, organizationId, remotePairId))
            pairsAdded++
            return remotePairId
        }

        // 1) Catálogo: monedas y pares (insert-only).
        catalogJson["currencies"]?.jsonArray?.forEach { el ->
            val o = el.jsonObject
            val code = o["code"]?.jsonPrimitive?.content ?: return@forEach
            if (catalog.currency(code) == null) {
                catalog.upsertCurrency(Currency(
                    code = code,
                    name = o["name"]?.jsonPrimitive?.content ?: code,
                    symbol = code,
                    decimalPlaces = o["decimalPlaces"]?.jsonPrimitive?.content?.toIntOrNull() ?: 2,
                    enabled = o["status"]?.jsonPrimitive?.content != "inactive",
                ))
                currenciesAdded++
            }
        }
        catalogJson["pairs"]?.jsonArray?.forEach { el ->
            val o = el.jsonObject
            val remoteId = o["id"]?.jsonPrimitive?.content ?: return@forEach
            val base = o["base_currency_code"]?.jsonPrimitive?.content ?: return@forEach
            val quote = o["quote_currency_code"]?.jsonPrimitive?.content ?: return@forEach
            localPairId(remoteId, base, quote)
        }

        // 2) Tasas: historial inmutable, dedupe por ventana+importes.
        val rateItems = fetchCollection("currency-rates")
        if (rateItems == null) failed += "currency-rates" else {
            txRunner {
                rateItems.forEach { o ->
                    val remoteRateId = o["id"]?.jsonPrimitive?.content ?: return@forEach
                    val remotePairId = o["pair_id"]?.jsonPrimitive?.content ?: return@forEach
                    val base = o["base_currency_code"]?.jsonPrimitive?.content ?: return@forEach
                    val quote = o["quote_currency_code"]?.jsonPrimitive?.content ?: return@forEach
                    val localPair = localPairId(remotePairId, base, quote) ?: return@forEach
                    val validFrom = runCatching {
                        Instant.parse(o["valid_from"]!!.jsonPrimitive.content).toEpochMilli()
                    }.getOrNull() ?: return@forEach
                    val buy = runCatching {
                        BigDecimal(o["buy_rate"]!!.jsonPrimitive.content)
                    }.getOrNull() ?: return@forEach
                    val sell = runCatching {
                        BigDecimal(o["sell_rate"]!!.jsonPrimitive.content)
                    }.getOrNull() ?: return@forEach
                    val validUntil = o["valid_until"]?.jsonPrimitive?.content
                        ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                    val duplicate = rates.ratesForPair(localPair).any {
                        it.validFrom == validFrom && it.buy.compareTo(buy) == 0 &&
                            it.sell.compareTo(sell) == 0
                    }
                    if (!duplicate) {
                        rates.publishRate(ExchangeRate(
                            id = remoteRateId, pairId = localPair, buy = buy, sell = sell,
                            validFrom = validFrom, validUntil = validUntil,
                            publishedAt = runCatching {
                                Instant.parse(o["created_at"]!!.jsonPrimitive.content).toEpochMilli()
                            }.getOrDefault(validFrom),
                            publishedBy = "sync-pull",
                        ), closeOpenWindows = false)
                        outbox.recordRemoteMapping(RemoteIdMapping(
                            SyncEntityTypes.RATE, remoteRateId, organizationId, remoteRateId))
                        ratesAdded++
                    }
                }
            }
        }

        // 3) Movimientos CONFIRMED: reconciliación de mapeados.
        val movementItems = fetchCollection("movements?status=CONFIRMED")
        if (movementItems == null) failed += "movements" else {
            txRunner {
                movementItems.forEach { o ->
                    val remoteId = o["id"]?.jsonPrimitive?.content ?: return@forEach
                    val localId = outbox.localIdForRemote(
                        SyncEntityTypes.MOVEMENT, remoteId, organizationId)
                    if (localId == null) {
                        remoteOnly++
                        return@forEach
                    }
                    val local = movements.movement(localId) ?: run {
                        remoteOnly++
                        return@forEach
                    }
                    when (local.status) {
                        MovementStatus.CONFIRMADO -> movementsSynced++
                        MovementStatus.NO_CONFIRMADO -> {
                            // Contradicción: servidor CONFIRMED vs local
                            // NO_CONFIRMADO. Incidencia visible, sin overwrite.
                            reportConflict(actor, organizationId, "MOVEMENT", local.id,
                                "El servidor confirma el movimiento ${local.id} " +
                                    "pero localmente está NO_CONFIRMADO")
                            conflicts++
                        }
                        else -> {
                            // Hecho confirmado nuevo para la app: aplicar
                            // (nunca un downgrade: solo hacia CONFIRMADO).
                            movements.upsertMovement(local.copy(
                                status = MovementStatus.CONFIRMADO,
                                verifiedAt = runCatching {
                                    Instant.parse(o["updated_at"]!!.jsonPrimitive.content)
                                        .toEpochMilli()
                                }.getOrNull() ?: System.currentTimeMillis(),
                                verifiedBy = null,
                            ))
                            movementsUpdated++
                        }
                    }
                }
            }
        }

        // 4) Operaciones FINALIZED: reconciliación de mapeados.
        val operationItems = fetchCollection("operations?status=FINALIZED")
        if (operationItems == null) failed += "operations" else {
            txRunner {
                operationItems.forEach { o ->
                    val remoteId = o["id"]?.jsonPrimitive?.content ?: return@forEach
                    val localId = outbox.localIdForRemote(
                        SyncEntityTypes.OPERATION, remoteId, organizationId)
                    if (localId == null) {
                        remoteOnly++
                        return@forEach
                    }
                    val local = operations.operation(localId) ?: run {
                        remoteOnly++
                        return@forEach
                    }
                    if (local.status == OperationStatus.FINALIZADA) {
                        operationsSynced++
                    } else {
                        // El servidor finalizó (p.ej. otro dispositivo) pero
                        // la app no tiene los hechos locales de liquidación:
                        // no se fabrica FINALIZADA; se reporta incidencia.
                        reportConflict(actor, organizationId, "OPERATION", local.id,
                            "La operación ${local.id} está FINALIZED en el " +
                                "servidor pero ${local.status.label} en local")
                        conflicts++
                    }
                }
            }
        }

        // 5) Eventos remotos EVIDENCE_LINK → confirmación proactiva de
        // comprobante (rescate Tu-Pago-App): el servidor ya emite
        // EVIDENCE_LINKED_TO_* al vincular; el pull los convierte en
        // notificaciones locales una sola vez por evidencia remota.
        pullEvidenceNotifications(actor, fetchCollection)

        val report = PullReport(
            currenciesAdded, pairsAdded, pairsMapped, ratesAdded,
            movementsSynced, movementsUpdated, operationsSynced,
            conflicts, remoteOnly, failed,
        )
        audit.audit("Sync", organizationId, "SYNC_PULL", actor,
            "currencies=+$currenciesAdded pairs=+$pairsAdded(mapped $pairsMapped) " +
                "rates=+$ratesAdded mov=~$movementsSynced/+$movementsUpdated " +
                "ops=~$operationsSynced conflicts=$conflicts remoteOnly=$remoteOnly" +
                if (failed.isEmpty()) "" else " failed=${failed.joinToString()}")
        return report
    }

    /**
     * Traduce los eventos remotos `EVIDENCE_LINKED_TO_*` en notificaciones
     * locales "Comprobante recibido". Dedup por `entityId` = id remoto de
     * la evidencia; una evidencia subida por este dispositivo puede
     * notificarse dos veces (id local ≠ id remoto) — aceptado y documentado.
     */
    private suspend fun pullEvidenceNotifications(
        actor: UserProfile,
        fetchCollection: suspend (path: String) -> List<JsonObject>?,
    ) {
        val notify = notifications ?: return
        val items = fetchCollection("events?entityType=EVIDENCE_LINK") ?: return
        val seen = notify.notifications()
            .filter { it.title == "Comprobante recibido" }
            .mapNotNull { it.entityId }
            .toSet()
        items.forEach { o ->
            val type = o["event_type"]?.jsonPrimitive?.content ?: return@forEach
            if (type != "EVIDENCE_LINKED_TO_OPERATION" &&
                type != "EVIDENCE_LINKED_TO_MOVEMENT") return@forEach
            val evidenceRemoteId = o["entity_id"]?.jsonPrimitive?.content
                ?: return@forEach
            if (evidenceRemoteId in seen) return@forEach
            notify.notify(
                "Comprobante recibido",
                "Un comprobante fue registrado y vinculado en el servidor " +
                    "($type)",
                "Evidence", evidenceRemoteId,
            )
        }
    }

    private suspend fun reportConflict(
        actor: UserProfile, organizationId: String,
        entityType: String, entityId: String, description: String,
    ) {
        val marker = "sync-pull:"
        val alreadyOpen = incidences.openIncidencesFor(entityType, entityId)
            .any { it.description.startsWith(marker) }
        if (alreadyOpen) return
        incidences.upsertIncidence(Incidence(
            id = Ids.newId("inc"),
            type = IncidenceType.VERIFICACION,
            entityType = entityType,
            entityId = entityId,
            description = "$marker $description",
            status = IncidenceStatus.ABIERTA,
            resolution = null,
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
            resolvedBy = null,
            resolvedAt = null,
        ))
    }
}
