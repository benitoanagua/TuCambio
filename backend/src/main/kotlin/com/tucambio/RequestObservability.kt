package com.tucambio

import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationPlugin
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.hooks.ResponseSent
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.util.AttributeKey
import org.slf4j.LoggerFactory
import java.time.Instant
import java.util.UUID

private val RequestIdAttribute = AttributeKey<String>("tucambio.requestId")
private val RequestStartAttribute = AttributeKey<Long>("tucambio.requestStart")

/** Id de correlación del request actual (generado o propagado por header). */
fun ApplicationCall.requestId(): String =
    attributes.getOrNull(RequestIdAttribute) ?: "unknown"

/**
 * ADR-039 — Correlación de requests y logging estructurado.
 *
 * - `X-Request-Id` entrante válido se propaga; si no, se genera un UUID.
 * - El id vuelve en la cabecera de respuesta y en el cuerpo de error
 *   (`ErrorResponse.requestId`) para que el cliente pueda reportarlo.
 * - Al terminar cada request se emite UNA línea JSON con ts, requestId,
 *   método, ruta, status y duración. Nunca se registran payloads, tokens
 *   ni datos personales: solo metadatos del request.
 */
val RequestObservabilityPlugin: ApplicationPlugin<Unit> =
    createApplicationPlugin("RequestObservability") {
        val logger = LoggerFactory.getLogger("tucambio.http")
        onCall { call ->
            val incoming = call.request.header("X-Request-Id")
                ?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{8,80}")) }
            val id = incoming ?: UUID.randomUUID().toString()
            call.attributes.put(RequestIdAttribute, id)
            call.attributes.put(RequestStartAttribute, System.nanoTime())
            call.response.headers.append("X-Request-Id", id)
        }
        on(ResponseSent) { call ->
            val start = call.attributes.getOrNull(RequestStartAttribute)
                ?: return@on
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            val status = call.response.status()?.value ?: 0
            val path = call.request.path().replace("\"", "'")
            val requestId = call.attributes.getOrNull(RequestIdAttribute) ?: "unknown"
            logger.info(
                """{"ts":"${Instant.now()}","requestId":"$requestId",""" +
                    """"method":"${call.request.httpMethod.value}","path":"$path",""" +
                    """"status":$status,"durationMs":$elapsedMs}"""
            )
        }
    }
