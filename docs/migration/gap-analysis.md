# Análisis de gaps: Tu-Pago-App → TuCambio

**Fecha del análisis fuente:** 2026-11-28  
**Base:** ZIPs Tu-Pago-App-main.zip y TuCambio-main.zip revisados en el paquete de migración adjunto.  
**Propósito:** planificar paridad funcional offline-first; no introducir cambios de negocio por inferencia.

## Conclusión ejecutiva
Tu-Pago-App es una aplicación Android de compra/venta ARS↔BOB basada en Firebase (Auth, Firestore, Storage, FCM) con FSM más granular, OCR, widgets, QR imagen, lotes, caja, cuenta corriente y reportes. TuCambio es una reimplementación genérica, multimoneda, offline-first y specification-first, con Room, casos de uso de dominio y backend Ktor/Supabase.

El análisis fuente identificó 28 flujos funcionales principales/secundarios y estimó aproximadamente 78% de cobertura ponderada del núcleo financiero offline. El gap crítico del núcleo no impide el ciclo básico; los faltantes son principalmente hardening y features de plataforma/UX.

## Áreas por gap

| Gap | Área | Estado fuente | Tratamiento |
|---|---|---|---|
| G01 | Identidad y roles | Diferente: perfiles locales | 4 roles offline; auth real e invitaciones quedan para decisión/fase futura |
| G02 | Catálogo de monedas | Completo | Mantener genérico y escala por moneda |
| G03 | Tasas y vigencia | Completo | Sin tasa vigente: incidencia, no tasa inventada |
| G04 | Calculadora previa | Completo | BigDecimal y rounding explícito |
| G05 | Operaciones/FSM | Diferente válido | FSM TuCambio/spec prevalece; documentar mapeo |
| G06 | Evidencias | Completo | Evidencia local, efectiva por movimiento |
| G07 | OCR | Implementado en app | ML Kit bundled on-device; texto OCR editable como sugerencia, nunca auto-confirmación |
| G08–G10 | Movimientos, verificación y liquidación individual | Completo | Preservar hechos y snapshots |
| G11 | Lotes | Completo, hardening | Errores parciales y reintentos idempotentes |
| G12 | Destinos/QR | Parcial | CRUD, moneda compatible, selector y QR bitmap local; image cards/compartir pendiente |
| G13 | Usuarios/casas | Parcial | perfiles locales; multiusuario/invitaciones no incluidos offline |
| G14 | Cuentas de cobro/ventana | Parcial | Ventana diaria opcional por par y zona IANA; fuera de ventana registra incidencia y no aplica tasa |
| G15 | Caja/arqueo/cierre | Completo | ajuste con movimiento de contrapartida; snapshot por moneda |
| G16 | Historial/reportes | Implementado en app | Filtro por moneda/rango temporal y CSV offline para operaciones, movimientos, pagos e incidencias |
| G17 | Notificaciones | Parcial | Bandeja local y WorkManager con recordatorio único ≥24 h; sin FCM ni notification system |
| G18 | Widgets | N/A offline | fuera de alcance |
| G19 | Deep links | Implementado en app | `tucambio://operation/{id}` y navegación posterior al selector de perfil |
| G20 | Notas | Parcial | notas/incidencias; no copiar chat legacy |
| G21 | Zona horaria | Diferente válido | Instant + zona de tenant/perfil; no hardcodear por moneda |
| G22 | Idempotencia/concurrencia | Completo local, parcial remoto | claves repetidas con payload diferente se rechazan en movimientos y payouts; FlowTest |
| G23 | Auditoría | Hardening local añadido | DAO append-only más triggers SQLite que rechazan UPDATE/DELETE; validar migración 2→3 en Gradle local |
| G24 | Políticas P01–P22 | Pendiente decisión | no automatizar diferencias, comisiones, límites, expiraciones, cancelaciones o devoluciones sin aprobación |
| G25 | Sync remoto | N/A offline/futuro | repositorios detrás de puertos; no sync real en esta fase |
| G26 | Image cards/WhatsApp | Implementado parcial | PNG local con QR y datos del destino; compartir por Android Sharesheet, sin API dedicada de WhatsApp |
| G27 | Observability | N/A | fuera de fase offline |
| G28 | E2E instrumentados | Parcial | fortalecer FlowTest/Room; UI E2E instrumentados es trabajo futuro |

## Diferencias válidas que no deben revertirse
- Monedas genéricas y escalas configurables, no ARS/BOB hardcodeados.
- FSM simplificada de TuCambio (spec) en lugar de copiar estados legacy.
- Movimiento con roles ORIGEN/DESTINO y snapshots.
- Instantes absolutos y zona del perfil/tenant, no zona por moneda.
- Redondeo explícito con BigDecimal/RoundingMode.
- Perfiles locales como modo offline, Firebase auth como adaptador futuro.
- Notas/incidencias en lugar del chat antiguo.

## Riesgos y criterios
- Integridad financiera: no borrar hechos ni ajustar importes silenciosamente.
- Los tests FlowTest deben ejecutarse sin red ni Docker.
- Toda diferencia de monto debe generar incidencia y preservar importe solicitado y movimiento registrado.
- La migración offline se considera completa cuando P0/P1 estén completos o documentados como DIFERENTE, compra/venta E2E, lote e incidencias cubiertos, roles/permisos verificados y evidencias/destinos funcionen en modo avión.

## Decisiones abiertas
1. P01–P22: políticas de negocio.
2. Integración API dedicada de WhatsApp (Sharesheet ya permite compartir PNG).
3. OCR (ML Kit on-device o servicio).
4. Auth de producción/multi-tenant y Supabase JWT.
5. Export PDF, widgets y prioridades de producto.
6. Mapeo formal de roles origen a capacidades TuCambio.

La matriz funcional en `functional-migration-matrix.md` es el registro operativo de avance.
