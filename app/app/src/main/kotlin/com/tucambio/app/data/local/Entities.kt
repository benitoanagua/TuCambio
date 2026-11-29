package com.tucambio.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// ── Catálogo ─────────────────────────────────────────────────────────

@Entity(tableName = "currencies")
data class CurrencyEntity(
    @PrimaryKey val code: String,
    val name: String,
    val symbol: String,
    val decimalPlaces: Int,
    val enabled: Boolean,
)

@Entity(tableName = "currency_pairs")
data class CurrencyPairEntity(
    @PrimaryKey val id: String,
    val baseCurrencyCode: String,
    val quoteCurrencyCode: String,
    val enabled: Boolean,
    val buyEnabled: Boolean,
    val sellEnabled: Boolean,
    val rateIntervalMinutes: Int,
)

@Entity(tableName = "pair_configurations")
data class PairConfigurationEntity(
    @PrimaryKey val pairId: String,
    val enabled: Boolean,
    val buyEnabled: Boolean,
    val sellEnabled: Boolean,
    val rateIntervalMinutes: Int,
    /** "CODE=amount" o null. */
    val minAmount: String?,
    val maxAmount: String?,
    val depositWindowStartMinute: Int?,
    val depositWindowEndMinute: Int?,
    val depositWindowTimeZone: String?,
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val key: String = "app",
    val roundingModeName: String,
    /** null = sin expiración configurada (política pendiente D04/P09). */
    val operationExpirationHours: Long?,
    val cajaClosingTimeMinutes: Int?,
    val seedCompleted: Boolean,
)

// ── Tasas ────────────────────────────────────────────────────────────

@Entity(
    tableName = "exchange_rates",
    indices = [Index("pairId", "validFrom")],
)
data class ExchangeRateEntity(
    @PrimaryKey val id: String,
    val pairId: String,
    val buy: String,
    val sell: String,
    val validFrom: Long,
    val validUntil: Long?,
    val publishedAt: Long,
    val publishedBy: String,
)

// ── Operaciones ──────────────────────────────────────────────────────

@Entity(
    tableName = "operations",
    indices = [
        Index("status"), Index("ownerId"), Index("pairId"),
        Index(value = ["idempotencyKey"], unique = true),
    ],
)
data class OperationEntity(
    @PrimaryKey val id: String,
    val type: String,
    val pairId: String,
    val sourceCurrencyCode: String,
    val targetCurrencyCode: String,
    val requestedAmount: String,
    val estimatedTargetAmount: String?,
    val estimateRateId: String?,
    val appliedRateId: String?,
    val appliedRateValue: String?,
    val appliedRateAt: Long?,
    val sourceMovementId: String?,
    val destinationMovementId: String?,
    val destinationId: String?,
    val destinationSnapshot: String?,
    /** Canal de depósito asociado a la operación (G-CTA-02). */
    val depositDestinationId: String?,
    val depositDestinationSnapshot: String?,
    val finalTargetAmount: String?,
    val status: String,
    val ownerId: String,
    val createdBy: String,
    val createdAt: Long,
    val updatedAt: Long,
    val expiresAt: Long?,
    val cancelReason: String?,
    val rejectReason: String?,
    /** Instante e importe del destino confirmado al finalizar (PR-07). */
    val destinationConfirmedAt: Long?,
    val destinationConfirmedAmount: String?,
    /** Versión optimista: se incrementa en cada escritura persistida. */
    val version: Int = 1,
    /** Clave de idempotencia de la creación; única cuando no es nula. */
    val idempotencyKey: String? = null,
)

// ── Movimientos ──────────────────────────────────────────────────────

@Entity(
    tableName = "movements",
    indices = [Index("operationId"), Index("status"), Index("currencyCode")],
)
data class MovementEntity(
    @PrimaryKey val id: String,
    val currencyCode: String,
    val amount: String,
    val direction: String,
    val effectiveAt: Long,
    val effectiveZone: String? = null,
    val institution: String?,
    val reference: String?,
    val accountLabel: String?,
    val operationId: String?,
    val operationRole: String?,
    val status: String,
    val verifiedAt: Long?,
    val verifiedBy: String?,
    val notes: String?,
    val createdBy: String,
    val createdAt: Long,
    val idempotencyKey: String?,
    val kind: String,
    /** Ordenante declarado (G-MOV-03); opcional. */
    val counterpartyName: String? = null,
)

// ── Evidencias ───────────────────────────────────────────────────────

@Entity(
    tableName = "evidences",
    indices = [Index("operationId"), Index("movementId"), Index("sha256")],
)
data class EvidenceEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val storagePath: String,
    val reviewStatus: String,
    val operationId: String?,
    val movementId: String?,
    val notes: String?,
    val uploadedBy: String,
    val uploadedAt: Long,
    val reviewedBy: String?,
    val reviewedAt: Long?,
    val reviewNote: String?,
)

// ── Destinos ─────────────────────────────────────────────────────────

@Entity(tableName = "destinations")
data class DestinationEntity(
    @PrimaryKey val id: String,
    val label: String,
    val institution: String,
    val currencyCode: String,
    val channelType: String,
    val accountHolder: String?,
    val accountNumber: String?,
    val walletAddress: String?,
    val qrPayload: String?,
    val verificationMethod: String?,
    /** Sentido del canal: DEPOSITO (cliente deposita) o PAGO (se paga al cliente). */
    val direction: String = "PAGO",
    /** Propietario del destino; null = canal de la casa. */
    val ownerId: String?,
    val isDefault: Boolean = false,
    val active: Boolean,
    val validFrom: Long,
    val validUntil: Long?,
    val createdBy: String,
    val createdAt: Long,
)

// ── Notas de operación (append-only) ─────────────────────────────────

@Entity(
    tableName = "operation_notes",
    indices = [Index("operationId")],
)
data class OperationNoteEntity(
    @PrimaryKey val id: String,
    val operationId: String,
    val authorId: String,
    val authorRole: String,
    val kind: String,
    val body: String,
    val createdAt: Long,
)

// ── Incidencias ──────────────────────────────────────────────────────

@Entity(tableName = "incidences", indices = [Index("entityType", "entityId")])
data class IncidenceEntity(
    @PrimaryKey val id: String,
    val type: String,
    val entityType: String,
    val entityId: String,
    val description: String,
    val status: String,
    val resolution: String?,
    val createdBy: String,
    val createdAt: Long,
    val resolvedBy: String?,
    val resolvedAt: Long?,
)

// ── Auditoría ────────────────────────────────────────────────────────

@Entity(
    tableName = "audit_events",
    indices = [Index("entityType", "entityId")],
)
data class AuditEventEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val action: String,
    val actorId: String,
    val actorRole: String,
    val at: Long,
    val detail: String?,
    val correlationId: String?,
)

// ── Liquidaciones ────────────────────────────────────────────────────

@Entity(tableName = "settlement_batches")
data class SettlementBatchEntity(
    @PrimaryKey val id: String,
    val operationIds: String, // JSON array
    val status: String,
    val createdBy: String,
    val createdAt: Long,
    val processedAt: Long?,
    val note: String?,
)

@Entity(
    tableName = "settlement_batch_items",
    primaryKeys = ["batchId", "operationId"],
)
data class SettlementBatchItemEntity(
    val batchId: String,
    val operationId: String,
    val status: String,
    val error: String?,
    val processedAt: Long?,
    val idempotencyKey: String,
)

@Entity(
    tableName = "payouts",
    indices = [Index("operationId"), Index("idempotencyKey")],
)
data class PayoutEntity(
    @PrimaryKey val id: String,
    val operationId: String,
    val destinationId: String?,
    val amount: String,
    val currencyCode: String,
    val paidAt: Long,
    val reference: String?,
    val institution: String?,
    val registeredBy: String,
    val registeredAt: Long,
    val idempotencyKey: String,
    val batchId: String?,
)

// ── Notificaciones / caja ────────────────────────────────────────────

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val body: String,
    val entityType: String?,
    val entityId: String?,
    val createdAt: Long,
    val read: Boolean,
)

@Entity(tableName = "caja_closings")
data class CajaClosingEntity(
    @PrimaryKey val id: String,
    val closedBy: String,
    val closedAt: Long,
    val balancesSnapshot: String,
    val note: String?,
    val periodStart: Long?,
    val totalsSnapshot: String?,
    val forceReason: String?,
    val reopenedAt: Long?,
    val reopenedBy: String?,
    val reopenReason: String?,
)

// ── Perfiles de usuario (identidad local, PR-21/G-IDP-02) ─────────────

@Entity(tableName = "user_profiles")
data class UserProfileEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val role: String,
    val active: Boolean,
    /** "salt$sha256" o null si el perfil aún no tiene PIN. */
    val pinHash: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

// ── Organización remota y membresías (D02) ───────────────────────────

/** Vínculo perfil local ↔ identidad remota (auth.users.id). No autoriza. */
@Entity(tableName = "remote_identities")
data class RemoteIdentityEntity(
    /** id del perfil local (user_profiles.id). */
    @PrimaryKey val profileId: String,
    /** auth.users.id de Supabase (uuid como texto). */
    val remoteUserId: String,
    val linkedAt: Long,
    val lastVerifiedAt: Long?,
)

/** Caché local del tenant remoto; la autoridad es el servidor. */
@Entity(tableName = "organizations")
data class OrganizationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val slug: String,
    val status: String,
    val syncedAt: Long,
)

/** Caché local de membresías del usuario remoto en cada organización. */
@Entity(
    tableName = "organization_memberships",
    indices = [Index("remoteUserId"), Index("organizationId")],
)
data class OrganizationMembershipEntity(
    @PrimaryKey val id: String,
    val organizationId: String,
    val remoteUserId: String,
    val status: String,
    val joinedAt: Long,
    val syncedAt: Long,
)
