package com.tucambio.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        CurrencyEntity::class,
        CurrencyPairEntity::class,
        PairConfigurationEntity::class,
        AppSettingsEntity::class,
        ExchangeRateEntity::class,
        OperationEntity::class,
        MovementEntity::class,
        EvidenceEntity::class,
        DestinationEntity::class,
        IncidenceEntity::class,
        AuditEventEntity::class,
        SettlementBatchEntity::class,
        SettlementBatchItemEntity::class,
        PayoutEntity::class,
        NotificationEntity::class,
        CajaClosingEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class TuCambioDatabase : RoomDatabase() {
    abstract fun currencyDao(): CurrencyDao
    abstract fun pairDao(): PairDao
    abstract fun pairConfigurationDao(): PairConfigurationDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun exchangeRateDao(): ExchangeRateDao
    abstract fun operationDao(): OperationDao
    abstract fun movementDao(): MovementDao
    abstract fun evidenceDao(): EvidenceDao
    abstract fun destinationDao(): DestinationDao
    abstract fun incidenceDao(): IncidenceDao
    abstract fun auditDao(): AuditDao
    abstract fun settlementDao(): SettlementDao
    abstract fun notificationDao(): NotificationDao
    abstract fun cajaClosingDao(): CajaClosingDao
}
