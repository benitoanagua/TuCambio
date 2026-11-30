package com.tucambio.app

import com.tucambio.app.domain.service.PinHash
import org.junit.Assert.*
import org.junit.Test

class PinHashTest {

    @Test
    fun `hash produces salted sha256 format`() {
        val stored = PinHash.hash("1234")
        val (saltHex, digestHex) = stored.split("$", limit = 2)
        assertEquals(32, saltHex.length) // 16 bytes en hex
        assertEquals(64, digestHex.length) // SHA-256 en hex
    }

    @Test
    fun `hash is salted - same pin produces different digests`() {
        val a = PinHash.hash("1234")
        val b = PinHash.hash("1234")
        assertNotEquals(a, b)
        assertTrue(PinHash.matches("1234", a))
        assertTrue(PinHash.matches("1234", b))
    }

    @Test
    fun `matches accepts correct pin and rejects wrong`() {
        val stored = PinHash.hash("9876")
        assertTrue(PinHash.matches("9876", stored))
        assertFalse(PinHash.matches("9877", stored))
    }

    @Test
    fun `matches rejects null blank and malformed stored values`() {
        val stored = PinHash.hash("1234")
        assertFalse(PinHash.matches(null, stored))
        assertFalse(PinHash.matches("", stored))
        assertFalse(PinHash.matches("   ", stored))
        assertFalse(PinHash.matches("1234", null))
        assertFalse(PinHash.matches("1234", ""))
        assertFalse(PinHash.matches("1234", "sin-separador"))
        assertFalse(PinHash.matches("1234", "$") )
        // Salt hex válido pero digest incorrecto → false, nunca excepción.
        assertFalse(PinHash.matches("1234", "00".repeat(16) + "$" + "0".repeat(64)))
    }

    @Test
    fun `pin comparison is exact - no trimming`() {
        val stored = PinHash.hash("1234")
        assertFalse(PinHash.matches(" 1234", stored))
        assertFalse(PinHash.matches("1234 ", stored))
    }
}
