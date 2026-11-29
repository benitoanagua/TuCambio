package com.tucambio.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.tucambio.app.work.QuoteWidgetWorker

/**
 * G-AUX-02: receptor del widget de cotización. Al añadirse/actualizarse
 * fuerza una ejecución inmediata del worker que pinta las tasas vigentes.
 */
class QuoteWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val work = OneTimeWorkRequestBuilder<QuoteWidgetWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "quote-widget-refresh", ExistingWorkPolicy.REPLACE, work,
        )
    }
}
