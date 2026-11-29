package com.tucambio.app.work

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tucambio.app.R
import com.tucambio.app.TuCambioApplication
import com.tucambio.app.widget.QuoteWidgetProvider
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * G-AUX-02: widget de cotización. Lee las tasas vigentes desde Room (misma
 * fuente que la app) y pinta un RemoteViews. No recalcula nada: solo muestra
 * buy/sell publicados y vigentes en el instante actual.
 */
class QuoteWidgetWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TuCambioApplication
            ?: return Result.failure()
        return try {
            val container = app.container
            val now = System.currentTimeMillis()
            val pairs = container.catalogRepository.pairs()
                .filter { it.enabled }
            val configs = container.catalogRepository.pairConfigurations().associateBy { it.pairId }
            val rows = pairs.mapNotNull { pair ->
                if (configs[pair.id]?.enabled == false) return@mapNotNull null
                val rate = container.rateRepository.ratesForPair(pair.id)
                    .filter { it.validFrom <= now && (it.validUntil == null || now < it.validUntil) }
                    .maxByOrNull { it.validFrom }
                    ?: return@mapNotNull null
                "${pair.baseCurrencyCode}/${pair.quoteCurrencyCode}  " +
                    "C ${rate.buy.stripTrailingZeros().toPlainString()} · " +
                    "V ${rate.sell.stripTrailingZeros().toPlainString()}"
            }.take(MAX_ROWS)

            val manager = AppWidgetManager.getInstance(applicationContext)
            val ids = manager.getAppWidgetIds(
                android.content.ComponentName(applicationContext, QuoteWidgetProvider::class.java)
            )
            ids.forEach { id ->
                val views = buildViews(applicationContext, rows, now)
                manager.updateAppWidget(id, views)
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val MAX_ROWS = 4
        const val UNIQUE_WORK_NAME = "tucambio-quote-widget"

        internal fun buildViews(
            context: Context,
            rows: List<String>,
            updatedAt: Long,
        ): android.widget.RemoteViews {
            val views = android.widget.RemoteViews(context.packageName, R.layout.widget_quote)
            val rowIds = listOf(R.id.widget_row1, R.id.widget_row2, R.id.widget_row3, R.id.widget_row4)
            rowIds.forEachIndexed { i, id ->
                views.setTextViewText(
                    id,
                    rows.getOrElse(i) {
                        if (i == 0) context.getString(R.string.widget_empty) else ""
                    }
                )
            }
            val stamp = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(updatedAt))
            views.setTextViewText(R.id.widget_updated, "${context.getString(R.string.widget_updated)} $stamp")
            return views
        }
    }
}

object QuoteWidgetScheduler {
    fun schedule(context: Context) {
        val work = PeriodicWorkRequestBuilder<QuoteWidgetWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            QuoteWidgetWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            work,
        )
    }
}
