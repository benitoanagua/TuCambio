package com.tucambio.app

import android.app.Application
import com.tucambio.app.di.AppContainer

class TuCambioApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.seed()
    }
}
