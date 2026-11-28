# Plan de implementación: cerrar gaps Tu-Pago-App → TuCambio

**Objetivo:** Alcanzar paridad funcional offline-first de los flujos críticos de Tu-Pago-App dentro de la arquitectura genérica y especificación de TuCambio, sin copiar Firebase, marca ni reglas hardcodeadas ARS/BOB.

**Alcance:** Solo los gaps identificados en el análisis que no estén marcados N/A o DIFERENTE válido. No se implementan políticas P01–P22 hasta decisión de producto.

## Fuera de alcance de la fase offline
- Auth de producción y UI multi-tenant completa.
- Sincronización remota Firestore/Supabase.
- Widgets Android.
- Crashlytics / observability avanzada.
- Integración API dedicada de WhatsApp; el compartir PNG se realiza mediante Android Sharesheet.
- Deep links opcionales.

## Fases y entregables

### Fase 0 — Hardening del núcleo (P0)

- **PR-0.3 (en curso en main):** auditoría append-only protegida por triggers SQLite y migración Room 2→3; carga demo solo en debug; seed completo dentro de una transacción Room.
- **PR-0.1 (main):** tests monetarios ampliados, límites, pares invertidos, división no exacta y rechazo de tasa de otro par; idempotencia de movimiento/payout rechaza payload diferente.
- **PR-0.2 (main):** comportamiento seguro documentado; tests confirman diferencia → incidencia y preservación del monto solicitado y movimiento externo.

### Fase 1 — Destinos, QR textual y permisos locales (P1)
- **PR-1.1 (main):** CRUD Destination, validación de moneda habilitada, selector de liquidación y QR bitmap desde qrPayload.
- **PR-1.2 (main):** matriz de permisos por Role y pruebas negativas.
- **PR-1.3 (main):** cuatro perfiles locales (ADMIN/OPERACIONES/TASAS/SOCIO) disponibles offline; CRUD de usuarios/invitaciones queda fuera de la fase offline.

### Fase 2 — Liquidación avanzada y caja (P1)
- **PR-2.1:** reintentos y errores parciales de lote (base existente; hardening).
- **PR-2.2 (main):** arqueo/cierre con saldos por moneda; ajuste con movimiento de contrapartida y test de snapshot.

### Fase 3 — Captura y evidencias (P2)
- **PR-3.1 (main):** archivo persistido y preview; monto/fecha efectivos editables solo mientras el movimiento está DECLARADO.
- **PR-3.2 (main):** OCR on-device bundled; texto editable como sugerencia, nunca auto-confirmación.
- **PR-3.3 (main):** QR bitmap generado localmente desde qrPayload.

### Fase 4 — Reportes, notificaciones y pulido (P2/P3)
- **PR-4.1 (main):** filtros de moneda/rango temporal y export CSV offline para operaciones, movimientos, pagos e incidencias.
- **PR-4.2 (main):** recordatorio único por operación con ≥24 h en liquidación mediante WorkManager, en la bandeja local y sin FCM.
- **PR-4.3 (main):** deep link interno tucambio://operation/{id}.

### Fase 5 — Preparación de sincronización (futuro)
- **PR-5.1:** puertos de repositorio listos para adaptador remoto; sin sync real.
- **PR-5.2:** Supabase JWT como adaptador, después de decisión de producto.

## Estado de integración (2026-11-28)\n\nLos cambios anteriores se están integrando directamente en `main`. El workflow `android-app-ci` se añadió para ejecutar `:app:testDebugUnitTest` y `:app:assembleDebug`; considerar los cambios validados solo cuando el run más reciente termine en success.\n\n## Orden recomendado
PR-0.1 → PR-0.2 → PR-1.1 → PR-1.2 → PR-1.3 → PR-2.1 → PR-2.2 → PR-3.1 → PR-3.2 → PR-3.3 → PR-4.x.

## Integración y aceptación
- Cada cambio deja `cd app && ./gradlew test` verde; backend tests si se toca backend.
- FlowTest no depende de red ni Docker.
- Matriz funcional se actualiza junto al gap cerrado.
- Migración offline completa: gaps P0/P1 completos o DIFERENTE documentado; compra y venta E2E; lotes; incidencias por diferencia/sin tasa; no automatismos de políticas pendientes; mapeo FSM publicado; roles/permisos verificados; destinos/evidencias sin red; flujo crítico usable en modo avión.

## Decisiones que no se deben asumir
- Políticas P01–P22 (diferencias, comisiones, límites, tasas especiales, cancelaciones y devoluciones).
- API dedicada de WhatsApp (Android Sharesheet ya comparte la tarjeta PNG).
- Auth de producción y multi-tenant UI.
- Export adicional PDF, widgets y prioridad de negocio.
- Mapeo de roles origen → roles/capacidades TuCambio.

## Principios de dominio
No copiar defaults ARS/BOB, colecciones Firestore, marca Tu-Pago, integraciones Mercado Pago legacy ni chat antiguo (reemplazado por Notas). La especificación TuCambio prevalece. No se ajustan montos silenciosamente ni se inventan tasas.
