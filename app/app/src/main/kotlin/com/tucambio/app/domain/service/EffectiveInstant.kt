package com.tucambio.app.domain.service

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Resolución del instante efectivo de un movimiento a partir de una fecha
 * y hora locales expresadas en una zona horaria IANA explícita (G-MON-01).
 *
 * El resultado es siempre un instante UTC inequívoco (`epochMillis`) más el
 * identificador de la zona utilizada, que se persiste junto al movimiento.
 *
 * Horarios DST:
 * - *Inexistente* (hueco por salto hacia adelante, p. ej. 02:30 el día del
 *   cambio) → [Resolution.NonExistent]: no existe instante real detrás.
 * - *Ambiguo* (repetición por salto hacia atrás) →
 *   [Resolution.Ambiguous] con ambos instantes candidatos; el caso de uso
 *   decide (por defecto se rechaza para no elegir en silencio una hora que
 *   el usuario no puede distinguir).
 */
object EffectiveInstant {

    sealed interface Resolution {
        /** Instante resuelto de forma inequívoca. */
        data class Resolved(val epochMillis: Long, val zoneId: String) : Resolution

        /** La hora local no existe en la zona (hueco DST). */
        data object NonExistent : Resolution

        /** La hora local ocurre dos veces; [earlier]/[later] son los candidatos UTC. */
        data class Ambiguous(
            val earlierEpochMillis: Long,
            val laterEpochMillis: Long,
            val zoneId: String,
        ) : Resolution
    }

    /** Interpreta `local` en `zone`. Nunca lanza por DST: clasifica el resultado. */
    fun resolve(local: LocalDateTime, zone: ZoneId): Resolution {
        val earlier = local.atZone(zone)
        // ZonedDateTime.atZone ya resuelve huecos desplazando y repeticiones
        // eligiendo el offset anterior; para distinguirlos comparamos con los
        // instantes candidatos explícitos.
        val validOffsets = zone.rules.getValidOffsets(local)
        return when (validOffsets.size) {
            0 -> Resolution.NonExistent
            1 -> Resolution.Resolved(earlier.toInstant().toEpochMilli(), zone.id)
            else -> {
                val instants = validOffsets
                    .map { local.toInstant(it) }
                    .sorted()
                    .map { it.toEpochMilli() }
                Resolution.Ambiguous(
                    earlierEpochMillis = instants.first(),
                    laterEpochMillis = instants.last(),
                    zoneId = zone.id,
                )
            }
        }
    }

    /** Atajo que lanza si la hora no es resoluble de forma inequívoca. */
    fun resolveOrThrow(local: LocalDateTime, zone: ZoneId): Resolution.Resolved =
        when (val r = resolve(local, zone)) {
            is Resolution.Resolved -> r
            Resolution.NonExistent ->
                throw IllegalArgumentException("La fecha/hora no existe en la zona $zone (cambio de hora)")
            is Resolution.Ambiguous ->
                throw IllegalArgumentException(
                    "La fecha/hora es ambigua en la zona $zone por el cambio de hora; " +
                        "ajusta la hora para desambiguarla"
                )
        }

    /** Valida que el identificador sea una zona IANA soportada por la JVM. */
    fun zoneOrNull(zoneId: String?): ZoneId? {
        val id = zoneId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            ZoneId.of(id)
        } catch (e: Exception) {
            null
        }
    }

    fun isValidZone(zoneId: String): Boolean = zoneOrNull(zoneId) != null

    private val DISPLAY_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US)

    /** Formatea el instante en la zona indicada para mostrarlo al usuario. */
    fun format(epochMillis: Long, zoneId: String?): String {
        val zone = zoneOrNull(zoneId) ?: ZoneId.systemDefault()
        return ZonedDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(epochMillis), zone,
        ).format(DISPLAY_FORMAT) + " (${zone.id})"
    }

    /** Parsea "yyyy-MM-dd HH:mm" en la zona; devuelve null si el formato es inválido. */
    fun parseLocal(text: String, zone: ZoneId): LocalDateTime? {
        val trimmed = text.trim()
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
        return try {
            LocalDateTime.parse(trimmed, formatter)
        } catch (e: DateTimeParseException) {
            null
        }
    }
}
