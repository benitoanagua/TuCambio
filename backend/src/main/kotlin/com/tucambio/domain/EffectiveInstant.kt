package com.tucambio.domain

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Resolución del instante efectivo de un movimiento a partir de una fecha
 * y hora locales expresadas en una zona horaria IANA explícita (spec §18).
 *
 * Espejo de `EffectiveInstant` de la app: los vectores de
 * contracts/vectors/effective-instant.json se ejecutan en ambos lados.
 */
object EffectiveInstantResolver {

    sealed interface Resolution {
        data class Resolved(val epochMillis: Long, val zoneId: String) : Resolution
        data object NonExistent : Resolution
        data class Ambiguous(
            val earlierEpochMillis: Long,
            val laterEpochMillis: Long,
            val zoneId: String,
        ) : Resolution
    }

    fun zoneOrNull(zoneId: String?): ZoneId? {
        val id = zoneId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            ZoneId.of(id)
        } catch (e: Exception) {
            null
        }
    }

    fun resolve(local: LocalDateTime, zone: ZoneId): Resolution {
        val validOffsets = zone.rules.getValidOffsets(local)
        return when (validOffsets.size) {
            0 -> Resolution.NonExistent
            1 -> Resolution.Resolved(
                ZonedDateTime.ofLocal(local, zone, null).toInstant().toEpochMilli(),
                zone.id,
            )
            else -> {
                val instants = validOffsets
                    .map { local.toInstant(it).toEpochMilli() }
                    .sorted()
                Resolution.Ambiguous(instants.first(), instants.last(), zone.id)
            }
        }
    }
}
