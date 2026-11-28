# Plan de implementación: cerrar gaps Tu-Pago-App → TuCambio

**Objetivo:** Alcanzar paridad funcional offline-first de los flujos críticos de Tu-Pago-App dentro de la arquitectura genérica y especificación de TuCambio, sin copiar Firebase, marca ni reglas hardcodeadas ARS/BOB.

**Alcance:** Solo los gaps identificados en el análisis que no estén marcados N/A o DIFERENTE válido. No se implementan políticas P01–P22 hasta decisión de producto.

## Fuera de alcance de la fase offline
- Auth de producción y UI multi-tenant completa.
- Sincronización remota Firestore/Supabase.
- Widgets Android.
- Crashlytics / observability avanzada.
- OCR, QR bitmap y image cards como opciones que requieren decisión.
- Deep links opcionales.

## Fases y entregables

### Fase 0 — Hardening del núcleo (P0)
- **PR-0.1:** ampliar tests de Money, ExchangeCalculator, tasa/snapshots; escalas 0–18, pares invertidos, división no exacta, sin tasa → incidencia, idempotencia.
- **PR-0.2:** documentar comportamiento seguro ante políticas pendientes; ninguna comisión, redondeo o ajuste automático inventado; diferencia de monto → incidencia, sin modificar hechos originales.

### Fase 1 — Destinos, QR textual y permisos locales (P1)
- **PR-1.1:** completar CRUD de Destination, validar moneda de liquidación y ofrecer selector de destino.
- **PR-1.2:** matriz de permisos por Role y pruebas negativas.
- **PR-1.3:** perfiles locales/seed; cuatro roles utilizables offline.

### Fase 2 — Liquidación avanzada y caja (P1)
- **PR-2.1:** reintentos y errores parciales de lote (base existente; hardening).
- **PR-2.2:** arqueo y cierre con saldos por moneda; ajuste con movimiento de contrapartida y snapshot de cierre.

### Fase 3 — Captura y evidencias (P2)
- **PR-3.1:** fecha/hora editable, preview y edición de monto/fecha antes de verificación; archivo persistido.
- **PR-3.2 (opcional):** OCR on-device/servicio; solo sugerencia, nunca auto-confirmación.
- **PR-3.3 (opcional):** QR bitmap a partir de qrPayload.

### Fase 4 — Reportes, notificaciones y pulido (P2/P3)
- **PR-4.1:** filtros de historial y export CSV offline.
- **PR-4.2:** notificaciones locales y recordatorios básicos de liquidación pendiente mediante WorkManager, sin FCM.
- **PR-4.3 (opcional):** deep links internos.

### Fase 5 — Preparación de sincronización (futuro)
- **PR-5.1:** puertos de repositorio listos para adaptador remoto; sin sync real.
- **PR-5.2:** Supabase JWT como adaptador, después de decisión de producto.

## Orden recomendado
PR-0.1 → PR-0.2 → PR-1.1 → PR-1.2 → PR-1.3 → PR-2.1 → PR-2.2 → PR-3.1 → decisiones OCR/QR → PR-4.x.

## Integración y aceptación
- Cada cambio deja `cd app && ./gradlew test` verde; backend tests si se toca backend.
- FlowTest no depende de red ni Docker.
- Matriz funcional se actualiza junto al gap cerrado.
- Migración offline completa: gaps P0/P1 completos o DIFERENTE documentado; compra y venta E2E; lotes; incidencias por diferencia/sin tasa; no automatismos de políticas pendientes; mapeo FSM publicado; roles/permisos verificados; destinos/evidencias sin red; flujo crítico usable en modo avión.

## Decisiones que no se deben asumir
- Políticas P01–P22 (diferencias, comisiones, límites, tasas especiales, cancelaciones y devoluciones).
- Alcance de QR bitmap/image cards.
- OCR.
- Auth de producción y multi-tenant UI.
- Export adicional PDF, widgets y prioridad de negocio.
- Mapeo de roles origen → roles/capacidades TuCambio.

## Principios de dominio
No copiar defaults ARS/BOB, colecciones Firestore, marca Tu-Pago, integraciones Mercado Pago legacy ni chat antiguo (reemplazado por Notas). La especificación TuCambio prevalece. No se ajustan montos silenciosamente ni se inventan tasas.
