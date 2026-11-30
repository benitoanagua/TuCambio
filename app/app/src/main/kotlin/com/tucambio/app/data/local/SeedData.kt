package com.tucambio.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.tucambio.app.data.repository.*
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.ExchangeCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Identificadores de los datos de demostración que crea [DatabaseSeeder]
 * (solo debug). El backfill de sincronización (ADR-019) los excluye para
 * no subir datos demo; un padre demo solo se encola si un registro real
 * (no demo) depende de él.
 */
object SeedMarkers {
    val CURRENCY_CODES = setOf("USD", "EUR", "BOB", "ARS", "JPY")
    val PAIR_IDS = setOf("pair-usd-bob", "pair-eur-usd", "pair-ars-bob", "pair-usd-jpy")
    const val RATE_PUBLISHED_BY = "seed"
    const val OPERATION_ID_PREFIX = "op-seed-"
    const val MOVEMENT_ID_PREFIX = "mov-seed-"
    const val MOVEMENT_KEY_PREFIX = "seed-mov-"
    const val EVIDENCE_ID_PREFIX = "ev-seed-"
}

/**
 * Seed determinista e idempotente: solo se ejecuta si el catálogo está
 * vacío o `seedCompleted` es false. No duplica datos en reinicios.
 */
object DatabaseSeeder {

    suspend fun seedIfNeeded(db: TuCambioDatabase) {
        db.withTransaction { seedWithinTransaction(db) }
    }

    private suspend fun seedWithinTransaction(db: TuCambioDatabase) {
        val catalog = CatalogRepositoryImpl(
            db.currencyDao(), db.pairDao(), db.pairConfigurationDao(), db.appSettingsDao()
        )
        val settings = catalog.settings()
        if (settings.seedCompleted && catalog.currencies().isNotEmpty()) return

        val now = System.currentTimeMillis()
        val hour = 3_600_000L

        // ── Monedas (datos ficticios de prueba) ──
        val currencies = listOf(
            Currency("USD", "Dólar estadounidense", "$", 2),
            Currency("EUR", "Euro", "€", 2),
            Currency("BOB", "Boliviano", "Bs", 2),
            Currency("ARS", "Peso argentino", "$", 2),
            Currency("JPY", "Yen japonés", "¥", 0),
        )
        currencies.forEach { catalog.upsertCurrency(it) }

        // ── Pares directivos + configuración ──
        fun pair(id: String, base: String, quote: String) = CurrencyPair(
            id = id, baseCurrencyCode = base, quoteCurrencyCode = quote,
            enabled = true, buyEnabled = true, sellEnabled = true,
            rateIntervalMinutes = 60,
        )
        val pairs = listOf(
            pair("pair-usd-bob", "USD", "BOB"),
            pair("pair-eur-usd", "EUR", "USD"),
            pair("pair-ars-bob", "ARS", "BOB"),
            pair("pair-usd-jpy", "USD", "JPY"), // sin tasa aún: demuestra "sin tasa"
        )
        pairs.forEach {
            catalog.upsertPair(it)
            catalog.upsertPairConfiguration(PairConfiguration(pairId = it.id))
        }

        // ── Tasas: una vencida + una vigente por par con tasa ──
        val rateDao = RateRepositoryImpl(db.exchangeRateDao())
        data class RateSeed(val pairId: String, val buy: String, val sell: String, val fromOffsetH: Long)
        val rateSeeds = listOf(
            RateSeed("pair-usd-bob", "6.91", "6.96", -3),
            RateSeed("pair-usd-bob", "6.95", "7.00", -1),
            RateSeed("pair-eur-usd", "1.08", "1.09", -2),
            RateSeed("pair-eur-usd", "1.09", "1.10", 0),
            RateSeed("pair-ars-bob", "0.0095", "0.0098", -4),
            RateSeed("pair-ars-bob", "0.0098", "0.0101", -1),
        )
        for (r in rateSeeds) {
            val from = now + r.fromOffsetH * hour
            rateDao.publishRate(
                ExchangeRate(
                    id = "rate-${r.pairId}-${r.fromOffsetH}",
                    pairId = r.pairId,
                    buy = BigDecimal(r.buy), sell = BigDecimal(r.sell),
                    validFrom = from, validUntil = null,
                    publishedAt = now, publishedBy = "seed",
                )
            )
        }
        // Nota: publicar en orden cronológico para no violar ventanas.
        // (publishRate cierra la ventana abierta previa; el orden de la
        // lista ya es cronológico por par.)

        // ── Destinos ──
        val destRepo = DestinationRepositoryImpl(db.destinationDao())
        val destinations = listOf(
            Destination(
                id = "dst-bank-bob", label = "Banco Demo BOB", institution = "Banco Demo",
                currencyCode = "BOB", channelType = ChannelType.BANK_TRANSFER,
                accountHolder = "TuCambio Demo", accountNumber = "BOB-000-111",
                walletAddress = null, qrPayload = null,
                verificationMethod = VerificationMethod.MANUAL,
                active = true, validFrom = now - 24 * hour, validUntil = null,
                createdBy = "seed", createdAt = now,
            ),
            Destination(
                id = "dst-wallet-usd", label = "Billetera Demo USD", institution = "WalletCo",
                currencyCode = "USD", channelType = ChannelType.WALLET,
                accountHolder = "TuCambio Demo", accountNumber = null,
                walletAddress = "wallet-demo-123", qrPayload = "wallet-demo-123",
                verificationMethod = VerificationMethod.QR_SCAN,
                active = true, validFrom = now - 24 * hour, validUntil = null,
                createdBy = "seed", createdAt = now,
            ),
            // Canal de depósito de la casa (demo): el cliente deposita USD aquí.
            Destination(
                id = "dst-deposit-usd", label = "Depósito USD Demo", institution = "Banco Demo",
                currencyCode = "USD", channelType = ChannelType.BANK_TRANSFER,
                accountHolder = "TuCambio Demo", accountNumber = "USD-555-999",
                walletAddress = null, qrPayload = null,
                verificationMethod = VerificationMethod.MANUAL,
                direction = DestinationDirection.DEPOSITO,
                isDefault = true,
                active = true, validFrom = now - 24 * hour, validUntil = null,
                createdBy = "seed", createdAt = now,
            ),
        )
        destinations.forEach { destRepo.upsertDestination(it) }

        // ── Operaciones y movimientos de ejemplo ──
        val opRepo = OperationRepositoryImpl(db.operationDao())
        val movRepo = MovementRepositoryImpl(db.movementDao())
        val rate = rateDao.ratesForPair("pair-usd-bob").maxByOrNull { it.validFrom }!!
        val rounding = RoundingMode.HALF_EVEN

        // Op A: PENDIENTE con movimiento origen confirmado → EN_VERIFICACION con tasa aplicada.
        val opA = Operation(
            id = "op-seed-001", type = CommercialType.COMPRA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", "100"),
            estimatedTargetAmount = ExchangeCalculator.convert(
                Money.of("USD", "100"), pairs[0], rate, 2, rounding),
            estimateRateId = rate.id,
            appliedRateId = rate.id, appliedRateValue = rate.buy,
            appliedRateAt = now - 2 * hour,
            sourceMovementId = "mov-seed-001", destinationMovementId = null,
            destinationId = null, destinationSnapshot = null,
            finalTargetAmount = ExchangeCalculator.convert(
                Money.of("USD", "100"), pairs[0], rate, 2, rounding),
            status = OperationStatus.EN_VERIFICACION,
            ownerId = "usr-socio", createdBy = "usr-socio",
            createdAt = now - 3 * hour, updatedAt = now - 2 * hour,
            expiresAt = now + 45 * hour, cancelReason = null, rejectReason = null,
        )
        val movA = Movement(
            id = "mov-seed-001", currencyCode = "USD", amount = Money.of("USD", "100"),
            direction = MovementDirection.INGRESO, effectiveAt = now - 2 * hour,
            institution = "Banco Demo", reference = "REF-SEED-001", accountLabel = null,
            operationId = opA.id, operationRole = MovementOperationRole.ORIGEN,
            status = MovementStatus.CONFIRMADO, verifiedAt = now - 2 * hour,
            verifiedBy = "usr-operaciones", notes = null,
            createdBy = "usr-socio", createdAt = now - 3 * hour,
            idempotencyKey = "seed-mov-001", kind = MovementKind.EXTERNO,
        )
        opRepo.upsertOperation(opA)
        movRepo.upsertMovement(movA)

        // Op B: PENDIENTE_LIQUIDACION lista para pago (tiene destino snapshot).
        val opB = Operation(
            id = "op-seed-002", type = CommercialType.COMPRA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", "250"),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = rate.id, appliedRateValue = rate.buy,
            appliedRateAt = now - 5 * hour,
            sourceMovementId = "mov-seed-002", destinationMovementId = null,
            destinationId = "dst-bank-bob",
            destinationSnapshot = destinations[0].snapshot(),
            finalTargetAmount = ExchangeCalculator.convert(
                Money.of("USD", "250"), pairs[0], rate, 2, rounding),
            status = OperationStatus.PENDIENTE_LIQUIDACION,
            ownerId = "usr-socio", createdBy = "usr-socio",
            createdAt = now - 6 * hour, updatedAt = now - hour,
            expiresAt = now + 42 * hour, cancelReason = null, rejectReason = null,
        )
        val movB = Movement(
            id = "mov-seed-002", currencyCode = "USD", amount = Money.of("USD", "250"),
            direction = MovementDirection.INGRESO, effectiveAt = now - 5 * hour,
            institution = "Banco Demo", reference = "REF-SEED-002", accountLabel = null,
            operationId = opB.id, operationRole = MovementOperationRole.ORIGEN,
            status = MovementStatus.CONFIRMADO, verifiedAt = now - 5 * hour,
            verifiedBy = "usr-operaciones", notes = null,
            createdBy = "usr-socio", createdAt = now - 6 * hour,
            idempotencyKey = "seed-mov-002", kind = MovementKind.EXTERNO,
        )
        opRepo.upsertOperation(opB)
        movRepo.upsertMovement(movB)

        // Op C: BORRADOR recién creada (sin movimientos).
        val opC = Operation(
            id = "op-seed-003", type = CommercialType.VENTA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "BOB", targetCurrencyCode = "USD",
            requestedAmount = Money.of("BOB", "700"),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
            sourceMovementId = null, destinationMovementId = null,
            destinationId = null, destinationSnapshot = null, finalTargetAmount = null,
            status = OperationStatus.BORRADOR,
            ownerId = "usr-socio", createdBy = "usr-socio",
            createdAt = now - hour, updatedAt = now - hour,
            expiresAt = now + 47 * hour, cancelReason = null, rejectReason = null,
        )
        opRepo.upsertOperation(opC)

        // Movimiento no asociado (depósito previo a la operación).
        movRepo.upsertMovement(
            Movement(
                id = "mov-seed-000", currencyCode = "USD", amount = Money.of("USD", "50"),
                direction = MovementDirection.INGRESO, effectiveAt = now - 4 * hour,
                institution = "Banco Demo", reference = "REF-HUERFANO", accountLabel = null,
                operationId = null, operationRole = null,
                status = MovementStatus.DECLARADO, verifiedAt = null, verifiedBy = null,
                notes = "Depósito sin operación asociada", createdBy = "usr-socio",
                createdAt = now - 4 * hour, idempotencyKey = "seed-mov-000",
                kind = MovementKind.EXTERNO,
            )
        )

        // ── Evidencia de ejemplo (bytes ficticios) ──
        val evRepo = EvidenceRepositoryImpl(db.evidenceDao())
        val fakePng = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            1, 2, 3, 4, 5, 6, 7, 8
        )
        val store = LocalEvidenceFileStoreHolder.context?.let { LocalEvidenceFileStore(it) }
        val evPath = store?.save("ev-seed-001.png", fakePng) ?: "seed/ev-seed-001.png"
        evRepo.upsertEvidence(
            Evidence(
                id = "ev-seed-001", kind = EvidenceKind.COMPROBANTE_BANCARIO,
                fileName = "comprobante-seed.png", mimeType = "image/png",
                sizeBytes = fakePng.size.toLong(),
                sha256 = com.tucambio.app.application.EvidenceUseCases.sha256(fakePng),
                storagePath = evPath,
                reviewStatus = EvidenceReviewStatus.VALIDA,
                operationId = opA.id, movementId = "mov-seed-001",
                notes = "Comprobante de ejemplo", uploadedBy = "usr-socio",
                uploadedAt = now - 2 * hour, reviewedBy = "usr-operaciones",
                reviewedAt = now - 2 * hour, reviewNote = null,
            )
        )

        // ── Incidencia de ejemplo ──
        IncidenceRepositoryImpl(db.incidenceDao()).upsertIncidence(
            Incidence(
                id = "inc-seed-001", type = IncidenceType.MOVIMIENTO_NO_ASOCIADO,
                entityType = "Movement", entityId = "mov-seed-000",
                description = "Movimiento externo sin operación asociada pendiente de conciliar",
                status = IncidenceStatus.ABIERTA, resolution = null,
                createdBy = "seed", createdAt = now - 3 * hour,
                resolvedBy = null, resolvedAt = null,
            )
        )

        // ── Ajustes ──
        catalog.updateSettings {
            it.copy(seedCompleted = true)
        }
    }

    /** Contexto retenido por la Application para el file store del seed. */
    object LocalEvidenceFileStoreHolder {
        var context: Context? = null
    }

    fun launch(context: Context, db: TuCambioDatabase) {
        LocalEvidenceFileStoreHolder.context = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch { seedIfNeeded(db) }
    }
}
