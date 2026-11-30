package com.tucambio.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.tucambio.app.ui.SharedImage
import com.tucambio.app.ui.TuCambioApp
import com.tucambio.app.work.CommandSyncScheduler
import com.tucambio.app.work.EvidenceCleanupScheduler
import com.tucambio.app.work.OperationExpirationScheduler
import com.tucambio.app.work.QuoteWidgetScheduler
import com.tucambio.app.work.SettlementReminderScheduler
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var deepLinkUri by mutableStateOf<Uri?>(null)
    private var sharedImage by mutableStateOf<SharedImage?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_VIEW -> deepLinkUri = intent.data
            Intent.ACTION_SEND -> {
                val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val mime = intent.type ?: "image/*"
                if (uri != null && mime.startsWith("image/")) {
                    sharedImage = SharedImage(
                        uri = uri,
                        mimeType = mime,
                        displayName = uri.lastPathSegment ?: "imagen",
                    )
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        val container = (application as TuCambioApplication).container
        SettlementReminderScheduler.schedule(this)
        OperationExpirationScheduler.schedule(this)
        EvidenceCleanupScheduler.schedule(this)
        QuoteWidgetScheduler.schedule(this)
        CommandSyncScheduler.schedule(this)
        // La expiración también corre al abrir la app (G-OPS-02), sin esperar
        // al siguiente tick del trabajo periódico.
        lifecycleScope.launch { container.operationUseCases.expireStale() }
        setContent {
            TuCambioApp(
                container = container,
                initialDeepLink = deepLinkUri,
                sharedImage = sharedImage,
            )
        }
    }
}
