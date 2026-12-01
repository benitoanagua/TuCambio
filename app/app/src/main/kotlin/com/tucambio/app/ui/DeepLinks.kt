package com.tucambio.app.ui

import android.net.Uri

/** Resolución del deep link `tucambio://operation/{id}`. */
object DeepLinks {

    fun operationId(uri: Uri?): String? =
        uri?.takeIf { it.scheme == "tucambio" && it.host == "operation" }
            ?.lastPathSegment
            ?.takeIf { it.isNotBlank() }
}
