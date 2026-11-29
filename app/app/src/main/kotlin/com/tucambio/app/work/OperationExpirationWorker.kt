package com.tucambio.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tucambio.app.TuCambioApplication
import kotlinx.coroutines.CancellationException

/**
 * Expira operaciones pendientes cuyo `expiresAt` ya venció (G-OPS-02).
 * Reutiliza la instancia Room compartida del contenedor; la transición a
 * EXPIRADA y su auditoría ocurren en el caso de uso, de forma idempotente.
 */
class OperationExpirationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TuCambioApplication
            ?: return Result.failure()
        return try {
            app.container.operationUseCases.expireStale()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "tucambio-operation-expiration"
    }
}
