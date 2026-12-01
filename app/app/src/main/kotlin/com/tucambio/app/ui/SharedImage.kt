package com.tucambio.app.ui

import android.net.Uri

/** Imagen recibida por `ACTION_SEND`: WhatsApp u otra app. */
data class SharedImage(
    val uri: Uri,
    val mimeType: String,
    val displayName: String,
)
