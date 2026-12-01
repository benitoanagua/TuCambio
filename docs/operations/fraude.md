# Procedimiento de fraude

Procedimiento operativo para detectar y gestionar presuntos fraudes en
operaciones de cambio. Complementa la especificación 10 (incidencias)
y 11 (auditoría); no los reemplaza.

## Señales de alerta

| Señal | Dónde se detecta | Incidencia |
|---|---|---|
| Comprobante o movimiento duplicado | Evidencias y movimientos de la misma contraparte | `COMPROBANTE_DUPLICADO` / incidencia de movimiento duplicado |
| Diferencia de monto en depósito o pago | Confirmación de movimiento | `DIFERENCIA_MONTO` (bloquea; ADR-035) |
| Actividad inusual | Volumen/velocidad fuera de lo habitual de la contraparte | incidencia informativa auditada |
| Límite de crédito excedido | Confirmación de pago a contraparte | `LIMITE_CREDITO_EXCEDIDO` (informativa; ADR-038) |
| Canal deshabilitado usado | Intento de operar sobre par sin `enabled` | `CANAL_NO_DISPONIBLE` (ADR-035) |
| Operación con evidencia inconsistente | OCR vs. datos declarados | incidencia de evidencia / revisión manual |

## Procedimiento

1. **Detección**: la incidencia se crea automáticamente al confirmar
   el hecho; nunca se borra ni se "resuelve" el hecho original.
2. **Triage**: OPERACIONES revisa la incidencia con el hilo de notas y
   la auditoría de la operación. Si la sospecha es seria, escala al
   rol ADMINISTRAR.
3. **Contención**: desactivar el canal/destino afectado
   (`DestinationUseCases.setActive`) o suspender el par
   (`PairConfiguration.enabled=false`) para detener operaciones
   nuevas sin borrar historia.
4. **Resolución**: la incidencia se cierra con motivo documentado en
   el hilo; la resolución queda auditada.
5. **Postmortem**: si hubo pérdida o patrón repetido, registrar el
   caso en el runbook de seguridad (docs/operations/runbook-seguridad.md)
   y ajustar límites o reglas de OCR.

## Reglas duras

- Una incidencia **nunca** se elimina para ocultar un hecho.
- El bloqueo solo aplica donde la especificación lo exige
  (`DIFERENCIA_MONTO`); el resto son alertas informativas auditadas.
- Toda acción de contención (desactivar canal/par) genera evento de
  auditoría y notificación a los roles correspondientes.
