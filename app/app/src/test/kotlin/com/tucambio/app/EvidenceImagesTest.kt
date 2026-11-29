package com.tucambio.app

import android.graphics.Bitmap
import com.tucambio.app.ui.EvidenceImages
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** G-EVI-02: recorte básico de imágenes de evidencia. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EvidenceImagesTest {

    private fun png(width: Int, height: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            it.toByteArray()
        }
    }

    @Test
    fun `recorte cuadrado centrado reduce al lado menor`() {
        val out = EvidenceImages.squareCenterCropJpeg(png(8, 4))
        assertNotNull(out)
        val decoded = android.graphics.BitmapFactory.decodeByteArray(out, 0, out!!.size)
        assertEquals(4, decoded.width)
        assertEquals(4, decoded.height)
    }

    @Test
    fun `imagen cuadrada se conserva`() {
        val out = EvidenceImages.squareCenterCropJpeg(png(3, 3))
        val decoded = android.graphics.BitmapFactory.decodeByteArray(out!!, 0, out.size)
        assertEquals(3, decoded.width)
        assertEquals(3, decoded.height)
    }

    @Test
    fun `decode lee png valido`() {
        val bmp = EvidenceImages.decode(png(5, 5))
        assertNotNull(bmp)
        assertEquals(5, bmp!!.width)
    }
    // Nota: el caso "bytes inválidos → null" no es verificable bajo
    // Robolectric porque su BitmapFactory simulado decodifica cualquier
    // entrada; en dispositivo real devuelve null y la UI lo maneja.
}
