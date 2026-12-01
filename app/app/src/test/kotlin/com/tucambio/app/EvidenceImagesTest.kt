package com.tucambio.app

import android.graphics.Bitmap
import android.graphics.Color
import com.tucambio.app.ui.EvidenceImages
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** ADR-041: rotación y recorte libre de evidencias. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EvidenceImagesTest {

    /** JPEG 4×2: mitad izquierda roja, mitad derecha azul. */
    private fun sampleJpeg(): ByteArray {
        val bmp = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        for (x in 0 until 4) for (y in 0 until 2) {
            bmp.setPixel(x, y, if (x < 2) Color.RED else Color.BLUE)
        }
        return ByteArrayOutputStream().use {
            bmp.compress(Bitmap.CompressFormat.JPEG, 100, it)
            it.toByteArray()
        }
    }

    @Test
    fun `recorte libre devuelve solo la zona pedida`() {
        val out = EvidenceImages.cropJpeg(sampleJpeg(), 0.5f, 0f, 1f, 1f)!!
        val bmp = EvidenceImages.decode(out)!!
        assertEquals(2, bmp.width)
        assertEquals(2, bmp.height)
        // La mitad derecha era azul: canal azul > canal rojo (JPEG difumina,
        // por eso la comparación es relativa y no un umbral absoluto).
        val px = bmp.getPixel(0, 0)
        assertTrue(((px shr 0) and 0xFF) > ((px shr 16) and 0xFF))
    }

    @Test
    fun `recorte invalido devuelve null`() {
        assertNull(EvidenceImages.cropJpeg(sampleJpeg(), 0.8f, 0f, 0.2f, 1f))
        assertNull(EvidenceImages.cropJpeg(sampleJpeg(), -0.1f, 0f, 0.5f, 1f))
        assertNull(EvidenceImages.cropJpeg(byteArrayOf(1, 2, 3), 0f, 0f, 1f, 1f))
    }

    @Test
    fun `rotacion 90 intercambia ancho y alto`() {
        val bmp = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        bmp.compress(Bitmap.CompressFormat.JPEG, 100, ByteArrayOutputStream())
        val src = ByteArrayOutputStream().use {
            bmp.compress(Bitmap.CompressFormat.JPEG, 100, it); it.toByteArray()
        }
        val out = EvidenceImages.rotateJpeg(src, 90)!!
        val rotated = EvidenceImages.decode(out)!!
        assertEquals(2, rotated.width)
        assertEquals(4, rotated.height)
    }

    @Test
    fun `squareCenterCrop sigue funcionando tras refactor`() {
        val wide = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888)
        val src = ByteArrayOutputStream().use {
            wide.compress(Bitmap.CompressFormat.JPEG, 100, it); it.toByteArray()
        }
        val out = EvidenceImages.squareCenterCropJpeg(src)!!
        val bmp = EvidenceImages.decode(out)!!
        assertEquals(bmp.width, bmp.height)
        assertEquals(4, bmp.width)
    }
}
