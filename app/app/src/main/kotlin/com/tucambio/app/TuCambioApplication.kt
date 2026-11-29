package com.tucambio.app

import android.app.Application
import com.tucambio.app.di.AppContainer

class TuCambioApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.tucambio.app.notify.SystemNotifier.ensureChannel(this)
        container = AppContainer(this)
        container.seed()
    }
}
