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

---

## Addendum de ejecución — 2026-11-29

Este addendum **sustituye el orden y alcance operativo anteriores**. La referencia vigente es el plan F0–F8 entregado en `files(1).zip`, junto con `gap-analysis.md` y `functional-migration-matrix.md`. No se deben considerar cerrados gaps por el mero hecho de que exista código: requieren los criterios de aceptación y validación indicados en el plan.

### Estado real en `main`

| Entregable | Estado | Observación |
|---|---|---|
| PR-00 — CI, lint y caché | Implementado parcialmente | Se añadió lint al workflow; el estado de los runs recientes no permite confirmar ejecución de jobs ni éxito. |
| PR-01 — Esquemas Room y migraciones | **Bloqueante** | `exportSchema`, ubicación KSP y reutilización de la base compartida por el worker están configurados. Faltan snapshots `app/schemas/*.json` y validación real v1→v3 con `MigrationTestHelper`. |
| PR-02 — Sin seed en release | Implementado, pendiente de ejecutar | Existe prueba de ausencia de catálogo demo en release. |
| PR-03 — Vectores de paridad | Implementado, pendiente de ejecutar | JSON compartido con 31 casos y pruebas en app/backend. |
| PR-07 — Liquidación individual | Parcial | Se exige movimiento destino confirmado, asociado a la operación, con importe/moneda coincidentes; pago exige institución y referencia. Falta completar snapshot y política configurable de evidencia D07. |
| PR-08 — Liquidación por lote | Bloqueado de forma segura | Se valida composición del lote. El procesamiento está cerrado deliberadamente: no crea pagos sintéticos. Falta el pago externo único persistido, su formulario, asignación y recuperación idempotente. |
| PR-04 a PR-06, PR-09 a PR-33 | Pendiente | No iniciar persistencia adicional antes de cerrar PR-01. F8 sigue condicionado a D11. |

### Siguiente secuencia

1. Cerrar PR-01: generar y versionar esquemas Room, incorporar `MigrationTestHelper` y validar v1→v3.
2. Ejecutar el gate local descrito en `TEST-GATE.md`.
3. Corregir cualquier incompatibilidad descubierta antes de avanzar.
4. Continuar con PR-04 y los PR restantes respetando dependencias y decisiones P01–P22.

Las pruebas aún no ejecutadas no se describen como aprobadas. Las políticas P01–P22 no se deben inferir ni codificar sin decisión; los cambios provisionales requieren ADR y ratificación pendiente.

