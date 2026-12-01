# ADR-039 — Observabilidad del backend y verificador de pagos intercambiable

## Contexto

La verificación de la Fase 0 clasificó como PARCIAL el ítem de
correlación de requests, mapeo uniforme de errores y logging estructurado
en backend: existía `CallLogging` (líneas de texto sin request id) y cada
endpoint devolvía `ErrorResponse(error)` sin correlación ni formato
estable más allá del campo `error`. El `PaymentVerifierFactory` existía
pero no estaba cableado: el puerto era código muerto.

## Decisión

1. **Request id**: plugin Ktor `RequestObservabilityPlugin`
   (`backend/.../RequestObservability.kt`). Propaga `X-Request-Id`
   entrante si es válido (`[A-Za-z0-9._-]{8,80}`), si no genera UUID;
   lo devuelve en la cabecera de respuesta y en `ErrorResponse.requestId`
   para que el cliente pueda reportarlo. Las migraciones de Supabase ya
   contemplan `request_id uuid` en eventos.
2. **Errores uniformes**: `ErrorResponse(error, requestId)` y helper
   `ApplicationCall.respondError(status, code)` concentran el formato;
   los ~100 puntos de error migraron de `respond(status, ErrorResponse(c))`
   a `respondError`. El código `error` sigue siendo el contrato estable.
3. **Logging estructurado**: una línea JSON por request al cerrarse
   (`ResponseSent`): ts, requestId, método, ruta, status, durationMs.
   Nunca payloads, tokens ni datos personales. Sustituye a `CallLogging`.
4. **Verificador intercambiable**: `MovementUseCases` acepta
   `DestinationRepository?` y `PaymentVerifierFactory?` (opcionales,
   default null). Al entrar un movimiento en `EN_VERIFICACION` resuelve
   el verificador por `Destination.verificationMethod` (fallback MANUAL),
   evalúa y audita `PAYMENT_VERIFICATION_EVALUATED`; si el resultado es
   `RequiresManualReview` notifica "Verificación manual requerida". El
   verificador nunca confirma: la transición sigue bajo
   `Capability.VERIFICAR`. `PaymentVerificationRequest.destination` pasa
   a ser nullable (movimientos sin operación/destino).

## Alternativas descartadas

- **MDC + CallLogging**: menos estructurado; no garantiza JSON ni campo
  requestId en el cuerpo de error.
- **Verificador en el backend**: la verificación de pagos es un concepto
  del dominio local (offline-first); el backend solo transporta comandos.
  El puerto vive en la app y es inyectable por institución.
- **Bloquear EN_VERIFICACION sin verificador**: el fallback manual es la
  conducta segura por defecto; un verificador ausente no debe impedir la
  operación.

## Consecuencias

- Todo error de la API lleva `requestId` correlacionable con el log.
- Añadir un verificador por institución = registrar un `PaymentVerifier`
  en el factory; sin cambios en use cases.
- Tests de backend actualizados: el cuerpo de error incluye `requestId`
  y hay test de propagación del header.
