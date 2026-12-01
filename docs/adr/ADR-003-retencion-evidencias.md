# ADR-003 — Retención de archivos de evidencia

- **Estado**: Provisional (pendiente de ratificación de negocio)
- **Gap**: G-EVI-03 / PR-26
- **Fecha**: 2026-11-29

## Contexto

Las evidencias (comprobantes, capturas) se guardan como archivos en
`filesDir/evidence` y se referencian desde Room. Sin política de retención
el almacenamiento crece sin límite.

## Decisión provisional

1. **Nunca se borran archivos referenciados.** El historial de evidencias
   es inmutable: una `Evidence` en Room conserva su `storagePath` para
   siempre.
2. **Solo se eliminan huérfanos antiguos.** Un archivo es huérfano cuando
   ningún registro de `evidences` lo referencia (p. ej. guardado por
   `fileStore.save` cuya transacción de registro falló).
3. **Ventana de seguridad de 24 h.** Solo se consideran huérfanos los
   archivos con `lastModified` anterior a 24 h, para no borrar un archivo
   recién escrito antes de que Room registre su evidencia.
4. **Limpieza periódica.** `EvidenceCleanupWorker` (WorkManager, 24 h)
   ejecuta `EvidenceUseCases.cleanupOrphanedFiles`.
5. **Sin cifrado en reposo ni antimalware en esta fase** (el almacenamiento
   ya es privado de la app); se reevaluará con la política de seguridad
   final.

## Alternativas descartadas

- Borrado por antigüedad de la evidencia: destruiría comprobantes
  históricos necesarios para auditoría y disputas.
- Compresión/archivado: complejidad sin beneficio claro en el volumen
  esperado.

## Consecuencias

- Crecimiento acotado a archivos referenciados + huérfanos < 24 h.
- La limpieza es idempotente y segura ante reintentos.
