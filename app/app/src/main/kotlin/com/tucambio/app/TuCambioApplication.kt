package com.tucambio.app

import android.app.Application
import com.tucambio.app.di.AppContainer
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.tucambio.app.work.SettlementReminderWorker
import java.util.concurrent.TimeUnit

class TuCambioApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.seed()
        val reminders = PeriodicWorkRequestBuilder<SettlementReminderWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            SettlementReminderWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            reminders,
        )
    }
}
