# ADR-037 — Confirmación proactiva de comprobante

## Contexto

Tu-Pago-App notificaba al operador y al cliente apenas se subía un
comprobante. TuCambio ya tenía la bandeja local de notificaciones
(`NotificationRepository`) y el servidor ya emite eventos de dominio
`EVIDENCE_LINKED_TO_OPERATION/MOVEMENT` al vincular evidencias
(migración `20261110000400`), pero nada los convertía en aviso visible.

## Decisión

1. **Local**: `EvidenceUseCases.registerEvidence` emite
   `notifications.notify("Comprobante recibido", …)` con
   `entityType=Evidence`, visible para operador y cliente (feed único).
2. **Remoto**: se reutiliza el mecanismo existente de eventos de dominio
   (`financial_domain_events` + `GET /events?entityType=EVIDENCE_LINK`) en
   lugar de crear una tabla/broadcast nuevo: es el canal convencional ya
   protegido por RLS y consumido por el pull (`SyncPull`).
3. `SyncPull` consulta `events?entityType=EVIDENCE_LINK` y traduce cada
   `EVIDENCE_LINKED_TO_*` no visto en una notificación local, deduplicada
   por `entityId` = id remoto de la evidencia.

## Alternativas descartadas

- **Tabla `notifications` + Realtime de Supabase**: más piezas móviles
  (suscripción, estados de lectura remotos) para un aviso que el pull
  periódico ya cubre; puede adoptarse después sin romper este diseño.
- **Notificación push nativa (FCM)**: dependencia propietaria y fuera del
  alcance offline-first.

## Consecuencias

- Una evidencia subida por el propio dispositivo puede generar dos
  avisos (id local `ev-*` vs id remoto uuid): se acepta; el segundo es
  el acuse del servidor.
- La notificación no afecta el ciclo de revisión ni confirma movimientos.
- Spec 04 documenta el comportamiento.
