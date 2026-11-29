package com.tucambio.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tucambio.app.TuCambioApplication
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * G-EVI-03: limpieza diaria de archivos de evidencia huérfanos antiguos.
 * Solo borra archivos sin referencia en Room; los referenciados se conservan
 * (el historial de evidencias es inmutable).
 */
class EvidenceCleanupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TuCambioApplication
            ?: return Result.failure()
        return try {
            app.container.evidenceUseCases.cleanupOrphanedFiles()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "tucambio-evidence-cleanup"
    }
}

object EvidenceCleanupScheduler {
    fun schedule(context: Context) {
        val work = PeriodicWorkRequestBuilder<EvidenceCleanupWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            EvidenceCleanupWorker.UNIQUE_WORK_NAME,
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            work,
        )
    }
}
