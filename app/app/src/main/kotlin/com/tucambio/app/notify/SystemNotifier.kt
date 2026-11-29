package com.tucambio.app.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.tucambio.app.MainActivity
import com.tucambio.app.domain.model.NotificationEntry

/**
 * Publicación de notificaciones del sistema (G-AUX-01). Las notificaciones
 * también persisten en la bandeja Room; esta capa solo refleja al sistema
 * operativo con un `PendingIntent` que abre el recurso vía deep link.
 *
 * Sin permiso `POST_NOTIFICATIONS` (Android 13+) no se publica nada: la
 * bandeja local sigue funcionando.
 */
object SystemNotifier {

    const val CHANNEL_ID = "tucambio-operaciones"
    const val CHANNEL_NAME = "Operaciones TuCambio"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "Avisos de operaciones, liquidaciones y caja" }
            )
        }
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Deep link `tucambio://operation/{id}` cuando la notificación apunta a una operación. */
    fun deepLinkFor(entry: NotificationEntry): Uri? =
        if (entry.entityType == "Operation" && !entry.entityId.isNullOrBlank()) {
            Uri.parse("tucambio://operation/${entry.entityId}")
        } else {
            null
        }

    fun post(context: Context, entry: NotificationEntry) {
        if (!hasPermission(context)) return
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            deepLinkFor(entry)?.let { data = it }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, entry.id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(entry.title)
            .setContentText(entry.body)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        manager.notify(entry.id.hashCode(), notification)
    }
}
