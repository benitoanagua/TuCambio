package com.tucambio.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tucambio.app.TuCambioApplication
import kotlinx.coroutines.CancellationException

/**
 * Recordatorio local de operaciones que llevan al menos 24 h en liquidación.
 * Se escribe en la bandeja Room una sola vez por operación; no requiere FCM
 * ni permisos de notificación del sistema.
 */
class SettlementReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TuCambioApplication
            ?: return Result.failure()
        // Reutiliza exactamente la instancia Room del contenedor: mismas migraciones,
        // callback de auditoría e invalidación de Flow que el resto de la aplicación.
        val db = app.container.database
        return try {
            val cutoff = System.currentTimeMillis() - REMINDER_AFTER_MS
            val pending = db.operationDao().byStatuses(
                listOf("PENDIENTE_LIQUIDACION", "EN_LIQUIDACION")
            ).filter { it.updatedAt <= cutoff }
            val existingIds = db.notificationDao().all().map { it.id }.toSet()
            val now = System.currentTimeMillis()
            pending.forEach { operation ->
                val notificationId = "settlement-reminder-${operation.id}"
                if (notificationId !in existingIds) {
                    // Va por el repositorio para que también se publique la
                    // notificación del sistema con deep link (G-AUX-01).
                    app.container.notificationRepository.upsert(
                        com.tucambio.app.domain.model.NotificationEntry(
                            id = notificationId,
                            title = "Liquidación pendiente",
                            body = "La operación ${operation.id} lleva más de 24 horas en ${operation.status}.",
                            entityType = "Operation",
                            entityId = operation.id,
                            createdAt = now,
                            read = false,
                        )
                    )
                }
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val REMINDER_AFTER_MS = 24L * 60 * 60 * 1000
        const val UNIQUE_WORK_NAME = "tucambio-settlement-reminders"
    }
}
