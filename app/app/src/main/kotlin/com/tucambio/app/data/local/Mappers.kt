package com.tucambio.app.data.local

import com.tucambio.app.domain.model.*
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal

// ── Money helpers ────────────────────────────────────────────────────

internal fun moneyToString(m: Money): String = "${m.currencyCode}:${m.amount.toPlainString()}"
internal fun moneyToStringOrNull(m: Money?): String? = m?.let { moneyToString(it) }

internal fun stringToMoney(raw: String?, currencyCode: String? = null): Money? {
    if (raw == null) return null
    return try {
        val idx = raw.indexOf(':')
        if (idx > 0) {
            Money.of(raw.substring(0, idx), raw.substring(idx + 1))
        } else {
            Money.of(currencyCode ?: "", raw)
        }
    } catch (e: Exception) { null }
}

// ── Catálogo ─────────────────────────────────────────────────────────

fun CurrencyEntity.toDomain() = Currency(code, name, symbol, decimalPlaces, enabled)
fun Currency.toEntity() = CurrencyEntity(code, name, symbol, decimalPlaces, enabled)

fun CurrencyPairEntity.toDomain() = CurrencyPair(
    id, baseCurrencyCode, quoteCurrencyCode, enabled, buyEnabled, sellEnabled, rateIntervalMinutes
)
fun CurrencyPair.toEntity() = CurrencyPairEntity(
    id, baseCurrencyCode, quoteCurrencyCode, enabled, buyEnabled, sellEnabled, rateIntervalMinutes
)

fun PairConfigurationEntity.toDomain() = PairConfiguration(
    pairId = pairId,
    enabled = enabled,
    buyEnabled = buyEnabled,
    sellEnabled = sellEnabled,
    rateIntervalMinutes = rateIntervalMinutes,
    minOperationAmount = stringToMoney(minAmount),
    maxOperationAmount = stringToMoney(maxAmount),
    depositWindowStartMinute = depositWindowStartMinute,
    depositWindowEndMinute = depositWindowEndMinute,
    depositWindowTimeZone = depositWindowTimeZone,
)

fun PairConfiguration.toEntity(pairIdDefault: String? = null) = PairConfigurationEntity(
    pairId = pairId,
    enabled = enabled,
    buyEnabled = buyEnabled,
    sellEnabled = sellEnabled,
    rateIntervalMinutes = rateIntervalMinutes,
    minAmount = moneyToStringOrNull(minOperationAmount),
    maxAmount = moneyToStringOrNull(maxOperationAmount),
    depositWindowStartMinute = depositWindowStartMinute,
    depositWindowEndMinute = depositWindowEndMinute,
    depositWindowTimeZone = depositWindowTimeZone,
)

fun AppSettingsEntity.toDomain() = AppSettings(roundingModeName, operationExpirationHours, cajaClosingTimeMinutes, cajaReopenWindowMinutes, seedCompleted)
fun AppSettings.toEntity() = AppSettingsEntity("app", roundingModeName, operationExpirationHours, cajaClosingTimeMinutes, cajaReopenWindowMinutes, seedCompleted)

// ── Tasas ────────────────────────────────────────────────────────────

fun ExchangeRateEntity.toDomain() = ExchangeRate(
    id, pairId, BigDecimal(buy), BigDecimal(sell), validFrom, validUntil, publishedAt, publishedBy
)
fun ExchangeRate.toEntity() = ExchangeRateEntity(
    id, pairId, buy.toPlainString(), sell.toPlainString(), validFrom, validUntil, publishedAt, publishedBy
)

// ── Operaciones ──────────────────────────────────────────────────────

fun OperationEntity.toDomain() = Operation(
    id = id,
    type = CommercialType.valueOf(type),
    pairId = pairId,
    sourceCurrencyCode = sourceCurrencyCode,
    targetCurrencyCode = targetCurrencyCode,
    requestedAmount = stringToMoney(requestedAmount, sourceCurrencyCode)
        ?: Money.of(sourceCurrencyCode, "0"),
    estimatedTargetAmount = stringToMoney(estimatedTargetAmount, targetCurrencyCode),
    estimateRateId = estimateRateId,
    appliedRateId = appliedRateId,
    appliedRateValue = appliedRateValue?.let { BigDecimal(it) },
    appliedRateAt = appliedRateAt,
    sourceMovementId = sourceMovementId,
    destinationMovementId = destinationMovementId,
    destinationId = destinationId,
    destinationSnapshot = destinationSnapshot,
    depositDestinationId = depositDestinationId,
    depositDestinationSnapshot = depositDestinationSnapshot,
    finalTargetAmount = stringToMoney(finalTargetAmount, targetCurrencyCode),
    status = OperationStatus.valueOf(status),
    ownerId = ownerId,
    createdBy = createdBy,
    createdAt = createdAt,
    updatedAt = updatedAt,
    expiresAt = expiresAt,
    cancelReason = cancelReason,
    rejectReason = rejectReason,
    destinationConfirmedAt = destinationConfirmedAt,
    destinationConfirmedAmount = stringToMoney(destinationConfirmedAmount, targetCurrencyCode),
    version = version,
    idempotencyKey = idempotencyKey,
    thirdPartyDestinationId = thirdPartyDestinationId,
    thirdPartyDeclaredBy = thirdPartyDeclaredBy,
    thirdPartyDeclaredAt = thirdPartyDeclaredAt,
    thirdPartyDeclaredReason = thirdPartyDeclaredReason,
    thirdPartyApprovedBy = thirdPartyApprovedBy,
    thirdPartyApprovedAt = thirdPartyApprovedAt,
    thirdPartyRejectionReason = thirdPartyRejectionReason,
)

fun Operation.toEntity() = OperationEntity(
    id = id,
    type = type.name,
    pairId = pairId,
    sourceCurrencyCode = sourceCurrencyCode,
    targetCurrencyCode = targetCurrencyCode,
    requestedAmount = moneyToString(requestedAmount),
    estimatedTargetAmount = moneyToStringOrNull(estimatedTargetAmount),
    estimateRateId = estimateRateId,
    appliedRateId = appliedRateId,
    appliedRateValue = appliedRateValue?.toPlainString(),
    appliedRateAt = appliedRateAt,
    sourceMovementId = sourceMovementId,
    destinationMovementId = destinationMovementId,
    destinationId = destinationId,
    destinationSnapshot = destinationSnapshot,
    depositDestinationId = depositDestinationId,
    depositDestinationSnapshot = depositDestinationSnapshot,
    finalTargetAmount = moneyToStringOrNull(finalTargetAmount),
    status = status.name,
    ownerId = ownerId,
    createdBy = createdBy,
    createdAt = createdAt,
    updatedAt = updatedAt,
    expiresAt = expiresAt,
    cancelReason = cancelReason,
    rejectReason = rejectReason,
    destinationConfirmedAt = destinationConfirmedAt,
    destinationConfirmedAmount = moneyToStringOrNull(destinationConfirmedAmount),
    version = version,
    idempotencyKey = idempotencyKey,
    thirdPartyDestinationId = thirdPartyDestinationId,
    thirdPartyDeclaredBy = thirdPartyDeclaredBy,
    thirdPartyDeclaredAt = thirdPartyDeclaredAt,
    thirdPartyDeclaredReason = thirdPartyDeclaredReason,
    thirdPartyApprovedBy = thirdPartyApprovedBy,
    thirdPartyApprovedAt = thirdPartyApprovedAt,
    thirdPartyRejectionReason = thirdPartyRejectionReason,
)

// ── Movimientos ──────────────────────────────────────────────────────

fun MovementEntity.toDomain() = Movement(
    id = id,
    currencyCode = currencyCode,
    amount = stringToMoney(amount, currencyCode) ?: Money.of(currencyCode, "0"),
    direction = MovementDirection.valueOf(direction),
    effectiveAt = effectiveAt,
    effectiveZone = effectiveZone,
    institution = institution,
    reference = reference,
    accountLabel = accountLabel,
    operationId = operationId,
    operationRole = operationRole?.let { MovementOperationRole.valueOf(it) },
    status = MovementStatus.valueOf(status),
    verifiedAt = verifiedAt,
    verifiedBy = verifiedBy,
    notes = notes,
    createdBy = createdBy,
    createdAt = createdAt,
    idempotencyKey = idempotencyKey,
    kind = MovementKind.valueOf(kind),
    counterpartyName = counterpartyName,
    counterpartyId = counterpartyId,
)

fun Movement.toEntity() = MovementEntity(
    id = id,
    currencyCode = currencyCode,
    amount = moneyToString(amount),
    direction = direction.name,
    effectiveAt = effectiveAt,
    effectiveZone = effectiveZone,
    institution = institution,
    reference = reference,
    accountLabel = accountLabel,
    operationId = operationId,
    operationRole = operationRole?.name,
    status = status.name,
    verifiedAt = verifiedAt,
    verifiedBy = verifiedBy,
    notes = notes,
    createdBy = createdBy,
    createdAt = createdAt,
    idempotencyKey = idempotencyKey,
    kind = kind.name,
    counterpartyName = counterpartyName,
    counterpartyId = counterpartyId,
)

// ── Notas de operación ───────────────────────────────────────────────

fun OperationNoteEntity.toDomain() = OperationNote(
    id = id,
    operationId = operationId,
    authorId = authorId,
    authorRole = authorRole,
    kind = OperationNoteKind.valueOf(kind),
    body = body,
    createdAt = createdAt,
)

fun OperationNote.toEntity() = OperationNoteEntity(
    id = id,
    operationId = operationId,
    authorId = authorId,
    authorRole = authorRole,
    kind = kind.name,
    body = body,
    createdAt = createdAt,
)

// ── Evidencias ───────────────────────────────────────────────────────

fun EvidenceEntity.toDomain() = Evidence(
    id = id,
    kind = EvidenceKind.valueOf(kind),
    fileName = fileName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    sha256 = sha256,
    storagePath = storagePath,
    reviewStatus = EvidenceReviewStatus.valueOf(reviewStatus),
    operationId = operationId,
    movementId = movementId,
    notes = notes,
    uploadedBy = uploadedBy,
    uploadedAt = uploadedAt,
    reviewedBy = reviewedBy,
    reviewedAt = reviewedAt,
    reviewNote = reviewNote,
)

fun Evidence.toEntity() = EvidenceEntity(
    id = id,
    kind = kind.name,
    fileName = fileName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    sha256 = sha256,
    storagePath = storagePath,
    reviewStatus = reviewStatus.name,
    operationId = operationId,
    movementId = movementId,
    notes = notes,
    uploadedBy = uploadedBy,
    uploadedAt = uploadedAt,
    reviewedBy = reviewedBy,
    reviewedAt = reviewedAt,
    reviewNote = reviewNote,
)

// ── Destinos ─────────────────────────────────────────────────────────

fun DestinationEntity.toDomain() = Destination(
    id = id,
    label = label,
    institution = institution,
    currencyCode = currencyCode,
    channelType = ChannelType.valueOf(channelType),
    accountHolder = accountHolder,
    accountNumber = accountNumber,
    walletAddress = walletAddress,
    qrPayload = qrPayload,
    verificationMethod = verificationMethod?.let { VerificationMethod.valueOf(it) },
    direction = runCatching { DestinationDirection.valueOf(direction) }
        .getOrDefault(DestinationDirection.PAGO),
    ownerId = ownerId,
    isDefault = isDefault,
    active = active,
    validFrom = validFrom,
    validUntil = validUntil,
    createdBy = createdBy,
    createdAt = createdAt,
    thirdParty = thirdParty,
    monthlyLimit = monthlyLimitAmount?.let { Money(currencyCode, java.math.BigDecimal(it)) },
)

fun Destination.toEntity() = DestinationEntity(
    id = id,
    label = label,
    institution = institution,
    currencyCode = currencyCode,
    channelType = channelType.name,
    accountHolder = accountHolder,
    accountNumber = accountNumber,
    walletAddress = walletAddress,
    qrPayload = qrPayload,
    verificationMethod = verificationMethod?.name,
    direction = direction.name,
    ownerId = ownerId,
    isDefault = isDefault,
    active = active,
    validFrom = validFrom,
    validUntil = validUntil,
    createdBy = createdBy,
    createdAt = createdAt,
    thirdParty = thirdParty,
    monthlyLimitAmount = monthlyLimit?.amount?.toPlainString(),
)

// ── Incidencias ──────────────────────────────────────────────────────

fun IncidenceEntity.toDomain() = Incidence(
    id, IncidenceType.valueOf(type), entityType, entityId, description,
    IncidenceStatus.valueOf(status), resolution, createdBy, createdAt,
    resolvedBy, resolvedAt,
)
fun Incidence.toEntity() = IncidenceEntity(
    id, type.name, entityType, entityId, description, status.name,
    resolution, createdBy, createdAt, resolvedBy, resolvedAt,
)

// ── Auditoría ────────────────────────────────────────────────────────

fun AuditEventEntity.toDomain() = AuditEvent(
    id, entityType, entityId, action, actorId, actorRole, at, detail, correlationId
)
fun AuditEvent.toEntity() = AuditEventEntity(
    id, entityType, entityId, action, actorId, actorRole, at, detail, correlationId
)

// ── Liquidaciones ────────────────────────────────────────────────────

internal fun encodeIdList(ids: List<String>): String = ids.joinToString("\u0001")
internal fun decodeIdList(raw: String): List<String> =
    if (raw.isBlank()) emptyList() else raw.split("\u0001")

fun SettlementBatchEntity.toDomain() = SettlementBatch(
    id = id,
    operationIds = decodeIdList(operationIds),
    status = SettlementBatchStatus.valueOf(status),
    createdBy = createdBy,
    createdAt = createdAt,
    processedAt = processedAt,
    note = note,
)
fun SettlementBatch.toEntity() = SettlementBatchEntity(
    id, encodeIdList(operationIds), status.name, createdBy, createdAt, processedAt, note
)

fun SettlementBatchItemEntity.toDomain() = SettlementBatchItem(
    batchId, operationId, SettlementBatchItemStatus.valueOf(status), error, processedAt, idempotencyKey
)
fun SettlementBatchItem.toEntity() = SettlementBatchItemEntity(
    batchId, operationId, status.name, error, processedAt, idempotencyKey
)

fun PayoutEntity.toDomain() = PayoutRecord(
    id = id,
    operationId = operationId,
    destinationId = destinationId,
    amount = stringToMoney(amount, currencyCode) ?: Money.of(currencyCode, "0"),
    paidAt = paidAt,
    reference = reference,
    institution = institution,
    registeredBy = registeredBy,
    registeredAt = registeredAt,
    idempotencyKey = idempotencyKey,
    batchId = batchId,
)
fun PayoutRecord.toEntity() = PayoutEntity(
    id, operationId, destinationId, moneyToString(amount), amount.currencyCode,
    paidAt, reference, institution, registeredBy, registeredAt, idempotencyKey, batchId
)

// ── Notificaciones / caja ────────────────────────────────────────────

fun NotificationEntity.toDomain() = NotificationEntry(id, title, body, entityType, entityId, createdAt, read)
fun NotificationEntry.toEntity() = NotificationEntity(id, title, body, entityType, entityId, createdAt, read)

fun CajaClosingEntity.toDomain() = CajaClosing(
    id, closedBy, closedAt, balancesSnapshot, note,
    periodStart, totalsSnapshot, forceReason, reopenedAt, reopenedBy, reopenReason,
    reopenWindowEndsAt,
)
fun CajaClosing.toEntity() = CajaClosingEntity(
    id, closedBy, closedAt, balancesSnapshot, note,
    periodStart, totalsSnapshot, forceReason, reopenedAt, reopenedBy, reopenReason,
    reopenWindowEndsAt,
)

fun UserProfileEntity.toDomain() = UserProfile(
    id, displayName, Role.valueOf(role), active, pinHash,
    runCatching { PayoutPreference.valueOf(payoutPreference) }
        .getOrDefault(PayoutPreference.POR_DEPOSITO),
    passwordChangeRequired, createdAt, updatedAt,
)
fun UserProfile.toEntity() = UserProfileEntity(
    id, displayName, role.name, active, pinHash, payoutPreference.name,
    passwordChangeRequired, createdAt, updatedAt,
)

// ── Organización remota y membresías (D02) ───────────────────────────

fun OrganizationEntity.toDomain() = Organization(
    id, name, slug, OrganizationStatus.valueOf(status), syncedAt,
)
fun Organization.toEntity() = OrganizationEntity(
    id, name, slug, status.name, syncedAt,
)

fun OrganizationMembershipEntity.toDomain() = OrganizationMembership(
    id, organizationId, remoteUserId,
    MembershipStatus.valueOf(status), joinedAt, syncedAt,
)
fun OrganizationMembership.toEntity() = OrganizationMembershipEntity(
    id, organizationId, remoteUserId, status.name, joinedAt, syncedAt,
)

// ── Contrapartes (ADR-007) ───────────────────────────────────────────

fun CounterpartyEntity.toDomain() = Counterparty(
    id, organizationId, name, CounterpartyKind.valueOf(kind), parentId, active,
    createdBy, createdAt,
)
fun Counterparty.toEntity() = CounterpartyEntity(
    id, organizationId, name, kind.name, parentId, active, createdBy, createdAt,
)

fun CounterpartyCreditLimitEntity.toDomain() = CounterpartyCreditLimit(
    counterpartyId, currencyCode, java.math.BigDecimal(limitAmount), updatedBy, updatedAt,
)
fun CounterpartyCreditLimit.toEntity() = CounterpartyCreditLimitEntity(
    counterpartyId, currencyCode, limitAmount.toPlainString(), updatedBy, updatedAt,
)

// ── Outbox ───────────────────────────────────────────────────────────

private fun encodeDependsOnKeys(keys: List<String>): String? =
    if (keys.isEmpty()) null
    else kotlinx.serialization.json.JsonArray(
        keys.map { kotlinx.serialization.json.JsonPrimitive(it) },
    ).toString()

private fun decodeDependsOnKeys(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        (kotlinx.serialization.json.Json.parseToJsonElement(raw)
            as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            ?: emptyList()
    }.getOrDefault(emptyList())
}

fun OutboxEntryEntity.toDomain() = OutboxEntry(
    id, commandType, endpoint, payloadJson, idempotencyKey, organizationId,
    OutboxStatus.valueOf(status), attempts, lastError, createdAt, updatedAt,
    dependsOnKeys = decodeDependsOnKeys(dependsOnKeys),
    resourceEntityType = resourceEntityType,
    resourceLocalId = resourceLocalId,
    actorProfileId = actorProfileId,
    discardedByCascadeOf = discardedByCascadeOf,
)
fun OutboxEntry.toEntity() = OutboxEntryEntity(
    id, commandType, endpoint, payloadJson, idempotencyKey, organizationId,
    status.name, attempts, lastError, createdAt, updatedAt,
    dependsOnKeys = encodeDependsOnKeys(dependsOnKeys),
    resourceEntityType = resourceEntityType,
    resourceLocalId = resourceLocalId,
    actorProfileId = actorProfileId,
    discardedByCascadeOf = discardedByCascadeOf,
)

// ── Mapa de ids remotos (ADR-017) ────────────────────────────────────

fun RemoteIdMapEntity.toDomain() = RemoteIdMapping(
    entityType, localId, organizationId, remoteId,
)
fun RemoteIdMapping.toEntity(createdAt: Long = System.currentTimeMillis()) = RemoteIdMapEntity(
    entityType, localId, organizationId, remoteId, createdAt,
)
