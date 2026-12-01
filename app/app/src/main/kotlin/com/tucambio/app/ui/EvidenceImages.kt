package com.tucambio.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** Utilidades de imagen para evidencias (G-EVI-02; ADR-041: edición). */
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
        return cropJpeg(src, x.toFloat() / src.width, y.toFloat() / src.height,
            (x + side).toFloat() / src.width, (y + side).toFloat() / src.height, quality)
    }

    /**
     * Recorte libre: coordenadas normalizadas [0..1] sobre la imagen.
     * Devuelve JPEG; null si los bytes no decodifican o el rect es inválido.
     */
    fun cropJpeg(
        bytes: ByteArray,
        left: Float, top: Float, right: Float, bottom: Float,
        quality: Int = 90,
    ): ByteArray? {
        if (left < 0f || top < 0f || right > 1f || bottom > 1f ||
            right <= left || bottom <= top
        ) return null
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return cropJpeg(src, left, top, right, bottom, quality)
    }

    private fun cropJpeg(
        src: Bitmap, left: Float, top: Float, right: Float, bottom: Float,
        quality: Int,
    ): ByteArray? {
        val x = (left * src.width).roundToInt().coerceIn(0, src.width - 1)
        val y = (top * src.height).roundToInt().coerceIn(0, src.height - 1)
        val w = ((right - left) * src.width).roundToInt().coerceIn(1, src.width - x)
        val h = ((bottom - top) * src.height).roundToInt().coerceIn(1, src.height - y)
        val out = Bitmap.createBitmap(src, x, y, w, h)
        return ByteArrayOutputStream().use { bos ->
            out.compress(Bitmap.CompressFormat.JPEG, quality, bos)
            bos.toByteArray()
        }
    }

    /** Rota la imagen `degrees` (múltiplos de 90 soportados; otros se normalizan). */
    fun rotateJpeg(bytes: ByteArray, degrees: Int, quality: Int = 90): ByteArray? {
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return src.let {
            ByteArrayOutputStream().use { bos ->
                it.compress(Bitmap.CompressFormat.JPEG, quality, bos)
                bos.toByteArray()
            }
        }
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        return ByteArrayOutputStream().use { bos ->
            out.compress(Bitmap.CompressFormat.JPEG, quality, bos)
            bos.toByteArray()
        }
    }

    fun decode(bytes: ByteArray): Bitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}
