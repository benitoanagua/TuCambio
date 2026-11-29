package com.tucambio.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/** Utilidades de imagen para evidencias (G-EVI-02: recorte básico). */
object EvidenceImages {

    /**
     * Recorte centrado al cuadrado mínimo (recibos/QR suelen ser 1:1).
     * Devuelve JPEG; si no se puede decodificar devuelve null.
     */
    fun squareCenterCropJpeg(bytes: ByteArray, quality: Int = 90): ByteArray? {
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val side = minOf(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val out = Bitmap.createBitmap(src, x, y, side, side)
        return ByteArrayOutputStream().use { bos ->
            out.compress(Bitmap.CompressFormat.JPEG, quality, bos)
            bos.toByteArray()
        }
    }

    fun decode(bytes: ByteArray): Bitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}
