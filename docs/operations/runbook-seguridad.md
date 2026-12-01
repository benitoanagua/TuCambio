# Runbook de seguridad

Amenazas genéricas del sistema y sus mitigaciones vigentes.

## Autenticación y sesiones

| Amenaza | Mitigación |
|---|---|
| Contraseña débil o filtrada | Cambio de contraseña obligatorio en primer ingreso con Supabase Auth; rotación por el proveedor de identidad |
| Sesión robada | Tokens gestionados por Supabase Auth; revocación por el proveedor; la app no almacena credenciales propias |

## Datos y sincronización

| Amenaza | Mitigación |
|---|---|
| Manipulación de comandos offline | Comandos con clave de idempotencia y `expectedVersion`; el servidor es autoridad (ADR-004) |
| Reintento duplicado | Idempotencia por clave en comandos; los asserts de concurrencia (`supabaseAssertConcurrency`) verifican las carreras |
| Evidencia alterada | Evidencias con revisión; recorte/rotación solo del lado cliente; el servidor conserva lo recibido |

## Backend y red

| Amenaza | Mitigación |
|---|---|
| Error no trazable | `X-Request-Id` propagado a logs y cuerpo de error (ADR-039) |
| Exfiltración por logs | Logging estructurado sin payloads sensibles; request-id para correlación |
| Verificación de pagos comprometida | Verificador intercambiable por institución (ADR-039); manual por defecto |

## Operación

| Amenaza | Mitigación |
|---|---|
| Fraude de contraparte | Procedimiento en docs/operations/fraude.md; incidencias auditadas |
| Abuso de límites | Límites mensuales por canal/destino y de crédito por contraparte×moneda (ADR-038) |
| Pérdida de datos por borrado | Retención de evidencias (ADR-003); purga solo de información transitoria (ADR-032) |

## Respuesta ante incidente

1. Contener: desactivar canales/destinos afectados o suspender el par.
2. Preservar: no borrar incidencias ni auditoría; exportar el request-id
   y los eventos relevantes.
3. Corregir y verificar con `qualityGate` + asserts Supabase.
4. Documentar el caso y las lecciones en este runbook.
