package com.tucambio.app

import com.tucambio.app.domain.service.OcrSuggestions
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

/** D12/ADR-012: sugerencias OCR deterministas, nunca inventan datos. */
class OcrSuggestionsTest {

    @Test
    fun `extrae monto fecha referencia e institucion de un comprobante tipico`() {
        val text = """
            BANCO NACIONAL
            Transferencia exitosa
            Monto: Bs 1.250,50
            Fecha: 12/03/2026
            Referencia: TRF-99887766
            Destino: cuenta 4455-8899
        """.trimIndent()
        val s = OcrSuggestions.parse(text)
        assertEquals(0, BigDecimal("1250.50").compareTo(s.amount!!))
        assertEquals("BOB", s.currencyCode)
        assertEquals("2026-03-12", s.dateIso)
        assertEquals("TRF-99887766", s.reference)
        assertNotNull(s.institution)
    }

    @Test
    fun `moneda iso junto al monto`() {
        val s = OcrSuggestions.parse("Pago USD 250.00 recibido")
        assertEquals(0, BigDecimal("250.00").compareTo(s.amount!!))
        assertEquals("USD", s.currencyCode)
    }

    @Test
    fun `fecha iso tambien se reconoce`() {
        val s = OcrSuggestions.parse("Operacion del 2026-01-05 por 99.99")
        assertEquals("2026-01-05", s.dateIso)
    }

    @Test
    fun `texto sin datos devuelve sugerencias vacias`() {
        val s = OcrSuggestions.parse("Hola, gracias por su compra")
        assertTrue(s.isEmpty || s.amount == null)
        assertNull(s.dateIso)
        assertNull(s.reference)
    }

    @Test
    fun `texto vacio no rompe`() {
        assertTrue(OcrSuggestions.parse("").isEmpty)
        assertTrue(OcrSuggestions.parse("   ").isEmpty)
    }

    @Test
    fun `monto invalido o cero no se sugiere`() {
        val s = OcrSuggestions.parse("Total 0.00 hoy")
        assertNull(s.amount)
    }

    @Test
    fun `extrae nombre del remitente declarado cuando existe`() {
        val s = OcrSuggestions.parse("""
            Transferencia recibida
            De: Juan Perez
            Monto: 100.00 USD
        """.trimIndent())
        assertEquals("Juan Perez", s.senderName)
    }

    @Test
    fun `sin etiqueta de remitente devuelve null`() {
        val s = OcrSuggestions.parse("Comprobante sin ordenante visible")
        assertNull(s.senderName)
    }
}
