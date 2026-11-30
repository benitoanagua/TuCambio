package com.tucambio.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tucambio.app.application.DispatchReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.syncStatusDataStore by preferencesDataStore(name = "sync_status")

/**
 * Último `DispatchReport` persistido (ADR-018): la pantalla de
 * sincronización muestra el motivo de inactividad (`skippedReason`) y la
 * fecha del último intento aunque la app se reinicie. No es estado
 * autoritativo — solo informativo.
 */
class SyncStatusStore(context: Context) {

    data class LastReport(
        val dispatched: Int,
        val failed: Int,
        val retried: Int,
        val blocked: Int,
        val skippedReason: String?,
        val at: Long,
    )

    private val store = context.syncStatusDataStore

    suspend fun save(report: DispatchReport) {
        store.edit { prefs ->
            prefs[K_DISPATCHED] = report.dispatched
            prefs[K_FAILED] = report.failed
            prefs[K_RETRIED] = report.retried
            prefs[K_BLOCKED] = report.blocked
            if (report.skippedReason == null) prefs.remove(K_SKIPPED) else prefs[K_SKIPPED] = report.skippedReason
            prefs[K_AT] = System.currentTimeMillis()
        }
    }

    fun observe(): Flow<LastReport?> = store.data.map { prefs ->
        val at = prefs[K_AT] ?: return@map null
        LastReport(
            dispatched = prefs[K_DISPATCHED] ?: 0,
            failed = prefs[K_FAILED] ?: 0,
            retried = prefs[K_RETRIED] ?: 0,
            blocked = prefs[K_BLOCKED] ?: 0,
            skippedReason = prefs[K_SKIPPED],
            at = at,
        )
    }

    /**
     * ADR-019: marca del backfill inicial por organización. El dispatcher
     * lo ejecuta una sola vez por org verificada; "Re-escanear datos
     * locales" lo vuelve a ejecutar manualmente (es idempotente).
     */
    suspend fun markBackfillDone(organizationId: String) {
        store.edit { prefs ->
            prefs[longPreferencesKey("backfill_done_$organizationId")] = System.currentTimeMillis()
        }
    }

    suspend fun backfillDoneAt(organizationId: String): Long? =
        store.data.first()[longPreferencesKey("backfill_done_$organizationId")]

    private companion object {
        val K_DISPATCHED = intPreferencesKey("last_dispatched")
        val K_FAILED = intPreferencesKey("last_failed")
        val K_RETRIED = intPreferencesKey("last_retried")
        val K_BLOCKED = intPreferencesKey("last_blocked")
        val K_SKIPPED = stringPreferencesKey("last_skipped_reason")
        val K_AT = longPreferencesKey("last_sync_at")
    }
}
