package com.tucambio.app.domain.model

/**
 * Configuración por par: habilitación por dirección e intervalo de tasa.
 * La disponibilidad se evalúa por dimensión (spec §28): moneda activa,
 * par habilitado, tasa vigente, canal operativo — no una sola bandera.
 */
data class PairConfiguration(
    val pairId: String,
    val enabled: Boolean = true,
    val buyEnabled: Boolean = true,
    val sellEnabled: Boolean = true,
    val rateIntervalMinutes: Int = CurrencyPair.DEFAULT_RATE_INTERVAL_MINUTES,
    /** Límites opcionales por operación (P05–P08 pendientes: null = sin límite configurado). */
    val minOperationAmount: Money? = null,
    val maxOperationAmount: Money? = null,
)

/** Configuración global de la aplicación local. */
data class AppSettings(
    val roundingModeName: String = "HALF_EVEN",
    val operationExpirationHours: Long = 48,
    val seedCompleted: Boolean = false,
)

/** Entrada de notificación local (feed dentro de la app). */
data class NotificationEntry(
    val id: String,
    val title: String,
    val body: String,
    val entityType: String?,
    val entityId: String?,
    val createdAt: Long,
    val read: Boolean = false,
)

/** Cierre de caja: snapshot de saldos por moneda en un instante. */
data class CajaClosing(
    val id: String,
    val closedBy: String,
    val closedAt: Long,
    /** JSON: {"ARS":"123.45","BOB":"678.90"} */
    val balancesSnapshot: String,
    val note: String?,
)
