package com.tucambio.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tucambio.app.TuCambioApplication
import com.tucambio.app.application.RemoteAuthorizationUnavailableException
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Dispatcher del outbox (PR-31/ADR-004). Requiere red (constraint) y el
 * caso de uso decide fail-closed si falta configuración, sesión remota o
 * membresía verificada. Los reintentos de WorkManager aportan el backoff;
 * el estado PENDING/attempts vive en Room.
 */
class CommandSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TuCambioApplication
            ?: return Result.failure()
        return try {
            val report = app.container.commandSync()
            // Si quedan pendientes por fallo transitorio, el próximo tick
            // periódico reintenta; RunAttemptCount acota el backoff de WM.
            if (report.retried > 0 && runAttemptCount < MAX_ATTEMPTS) Result.retry()
            else Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: RemoteAuthorizationUnavailableException) {
            // Membresía no verificada: no es un fallo del worker; los
            // comandos quedan pendientes hasta que haya autorización.
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "tucambio-command-sync"
        private const val MAX_ATTEMPTS = 5
    }
}

object CommandSyncScheduler {
    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val work = PeriodicWorkRequestBuilder<CommandSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            CommandSyncWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            work,
        )
    }

    /** "Sincronizar ahora" (ADR-018): un OneTimeWork con la misma red requerida. */
    fun runNow(context: Context) {
        val work = OneTimeWorkRequestBuilder<CommandSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "${CommandSyncWorker.UNIQUE_WORK_NAME}-now",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            work,
        )
    }
}
