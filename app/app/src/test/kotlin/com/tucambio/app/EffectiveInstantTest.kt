package com.tucambio.app

import com.tucambio.app.domain.service.EffectiveInstant
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * G-MON-01 / PR-04: la fecha/hora local se interpreta en una zona IANA
 * explícita y produce un instante UTC inequívoco. Los horarios inexistentes
 * (hueco DST) y ambiguos (repetición DST) se clasifican, nunca se resuelven
 * en silencio.
 */
class EffectiveInstantTest {

    @Test
    fun `hora normal en zona sin DST produce el instante UTC correcto`() {
        // America/La_Paz es UTC-4 todo el año.
        val r = EffectiveInstant.resolve(
            LocalDateTime.of(2025, 6, 15, 23, 30),
            ZoneId.of("America/La_Paz"),
        )
        val resolved = r as EffectiveInstant.Resolution.Resolved
        // 2025-06-15 23:30 -04:00 == 2025-06-16 03:30 UTC
        assertEquals(1750044600000L, resolved.epochMillis)
        assertEquals("America/La_Paz", resolved.zoneId)
    }

    @Test
    fun `hora inexistente por salto DST se clasifica como NonExistent`() {
        // America/New_York: 2026-03-08 a las 02:00 salta a 03:00 (EST→EDT).
        val r = EffectiveInstant.resolve(
            LocalDateTime.of(2026, 3, 8, 2, 30),
            ZoneId.of("America/New_York"),
        )
        assertEquals(EffectiveInstant.Resolution.NonExistent, r)
    }

    @Test
    fun `hora ambigua por repeticion DST devuelve ambos candidatos`() {
        // America/New_York: 2026-11-01 a las 02:00 vuelve a 01:00 (EDT→EST).
        val r = EffectiveInstant.resolve(
            LocalDateTime.of(2026, 11, 1, 1, 30),
            ZoneId.of("America/New_York"),
        )
        val ambiguous = r as EffectiveInstant.Resolution.Ambiguous
        assertEquals("America/New_York", ambiguous.zoneId)
        // Candidatos: 01:30 EDT (05:30 UTC) y 01:30 EST (06:30 UTC).
        assertEquals(1793511000000L, ambiguous.earlierEpochMillis)
        assertEquals(1793514600000L, ambiguous.laterEpochMillis)
        assertTrue(ambiguous.earlierEpochMillis < ambiguous.laterEpochMillis)
    }

    @Test
    fun `resolveOrThrow rechaza horarios DST invalidos`() {
        assertThrows(IllegalArgumentException::class.java) {
            EffectiveInstant.resolveOrThrow(
                LocalDateTime.of(2026, 3, 8, 2, 30),
                ZoneId.of("America/New_York"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            EffectiveInstant.resolveOrThrow(
                LocalDateTime.of(2026, 11, 1, 1, 30),
                ZoneId.of("America/New_York"),
            )
        }
    }

    @Test
    fun `zona invalida se rechaza`() {
        assertNull(EffectiveInstant.zoneOrNull("No/Existe"))
        assertNull(EffectiveInstant.zoneOrNull(""))
        assertNull(EffectiveInstant.zoneOrNull(null))
        assertEquals(ZoneId.of("Europe/Madrid"), EffectiveInstant.zoneOrNull("Europe/Madrid"))
    }

    @Test
    fun `parseLocal exige formato fecha hora explicito`() {
        assertNull(EffectiveInstant.parseLocal("1700000000000", ZoneId.systemDefault()))
        assertNull(EffectiveInstant.parseLocal("15/06/2025 23:30", ZoneId.systemDefault()))
        assertEquals(
            LocalDateTime.of(2025, 6, 15, 23, 30),
            EffectiveInstant.parseLocal("2025-06-15 23:30", ZoneId.systemDefault()),
        )
    }
}
