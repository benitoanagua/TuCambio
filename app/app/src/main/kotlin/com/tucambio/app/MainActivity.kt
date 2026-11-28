package com.tucambio.app

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tucambio.app.ui.TuCambioApp
import com.tucambio.app.work.SettlementReminderScheduler

class MainActivity : ComponentActivity() {
    private var deepLinkUri by mutableStateOf<Uri?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkUri = intent.data
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkUri = intent.data
        val container = (application as TuCambioApplication).container
        SettlementReminderScheduler.schedule(this)
        setContent {
            TuCambioApp(container = container, initialDeepLink = deepLinkUri)
        }
    }
}
