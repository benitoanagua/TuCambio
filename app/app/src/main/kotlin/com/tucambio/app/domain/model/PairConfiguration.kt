package com.tucambio.app.domain.model

import java.time.Instant
import java.time.ZoneId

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
    /** Ventana diaria de depósitos, opcional. null/null significa sin restricción horaria. */
    val depositWindowStartMinute: Int? = null,
    val depositWindowEndMinute: Int? = null,
    val depositWindowTimeZone: String? = null,
) {
    init {
        require((depositWindowStartMinute == null) == (depositWindowEndMinute == null)) {
            "La ventana requiere hora inicial y final"
        }
        require(depositWindowStartMinute == null || depositWindowStartMinute in 0..1439) {
            "Minuto inicial fuera de rango"
        }
        require(depositWindowEndMinute == null || depositWindowEndMinute in 0..1439) {
            "Minuto final fuera de rango"
        }
        depositWindowTimeZone?.takeIf { it.isNotBlank() }?.let { ZoneId.of(it) }
    }

    fun isWithinDepositWindow(instant: Long): Boolean {
        val start = depositWindowStartMinute ?: return true
        val end = depositWindowEndMinute ?: return true
        val zone = ZoneId.of(depositWindowTimeZone?.takeIf { it.isNotBlank() } ?: ZoneId.systemDefault().id)
        val local = Instant.ofEpochMilli(instant).atZone(zone)
        val minute = local.hour * 60 + local.minute
        return if (start <= end) minute >= start && minute < end
        else minute >= start || minute < end
    }
}

/** Configuración global de la aplicación local. */
data class AppSettings(
    val roundingModeName: String = "HALF_EVEN",
    /**
     * Horas hasta expirar una operación pendiente (D04/ADR-013): defecto
     * global 24 h; el override por organización vive en
     * `organization_settings`. null en filas antiguas se resuelve a 24 h.
     */
    val operationExpirationHours: Long? = 24,
    /**
     * Minuto del día UTC para el cierre automático de caja. null = sin cierre programado.
     */
    val cajaClosingTimeMinutes: Int? = null,
    /**
     * Ventana de gracia en minutos para reabrir un cierre de caja
     * (spec 11/13, ADR-011): defecto 30 min; 0 deshabilita la reapertura.
     * null en filas antiguas se resuelve a 30.
     */
    val cajaReopenWindowMinutes: Long? = 30,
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
    /** Inicio del período cubierto por este cierre (cierre anterior no reabierto). */
    val periodStart: Long? = null,
    /** Totales del período "CODE:in=X,out=Y,n=N;..." más pendientes. */
    val totalsSnapshot: String? = null,
    /** Motivo para cerrar con pendientes (operaciones/movimientos sin resolver). */
    val forceReason: String? = null,
    /** Reapertura trazable (G-CAJ-02). */
    val reopenedAt: Long? = null,
    val reopenedBy: String? = null,
    val reopenReason: String? = null,
    /**
     * Fin de la ventana de gracia para reabrir (spec 11/13): congelado al
     * cerrar según `AppSettings.cajaReopenWindowMinutes`. null en cierres
     * antiguos se interpreta como ventana expirada.
     */
    val reopenWindowEndsAt: Long? = null,
) {
    val isReopened: Boolean get() = reopenedAt != null

    /** ¿Se puede reabrir en `now`? Requiere ventana vigente y no reabierto. */
    fun canReopenAt(now: Long): Boolean =
        !isReopened && reopenWindowEndsAt != null && now <= reopenWindowEndsAt
}
