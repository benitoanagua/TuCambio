# Guía de observabilidad

Cómo observar y depurar TuCambio en producción.

## Backend (Ktor)

- **Request-id**: cada request genera o propaga `X-Request-Id`
  (`RequestObservability.kt`). El id viaja en logs estructurados y en el
  cuerpo de error (`requestId`), lo que permite correlacionar el error
  reportado por el cliente con el log del servidor.
- **Logging estructurado**: eventos JSON con request-id, ruta, método y
  resultado. Nunca registrar payloads con datos sensibles.
- **Errores uniformes**: todo error responde el formato estable con
  `requestId`; el cliente puede mostrarlo directamente.
- **Verificador de pagos**: `paymentVerifierFactory` es intercambiable
  por institución; cada evaluación audita
  `PAYMENT_VERIFICATION_EVALUATED` y notifica revisión manual.

## App

- **CrashReporter** (`app/.../application/CrashReporter.kt`): puerto sin
  dependencia propietaria; engancha el manejador de excepciones no
  capturadas. Implementar el destino (p. ej. backend propio o servicio
  de crash) sin cambiar el contrato.
- **Outbox**: los comandos pendientes y su estado de sync son visibles
  en la UI de sincronización (ADR-018); una cola que no drena indica
  problema de red o de backend — revisar request-ids recientes.
- **Incidencias**: toda alerta operativa es una incidencia auditada
  (docs/operations/fraude.md), no un mensaje efímero.

## Supabase

- Las migraciones se validan con `supabaseAssert` y
  `supabaseAssertConcurrency` en base desechable; RLS se prueba en los
  `assert_*.sql`.
- Para producción, revisar las políticas RLS de cada migración antes de
  aplicar y usar `supabaseReset`/`supabaseSeed` solo en local.

## Checklist de depuración

1. Obtener el `requestId` del error mostrado al usuario.
2. Buscar ese id en los logs del backend (mismo formato estructurado).
3. Si el error es de sync, revisar el estado del outbox en la app.
4. Si es de verificación de pago, revisar el evento
   `PAYMENT_VERIFICATION_EVALUATED` y la incidencia asociada.
