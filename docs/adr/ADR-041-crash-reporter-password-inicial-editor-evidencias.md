# ADR-041 — Menores: CrashReporter, contraseña inicial y editor de evidencias

## Contexto

Tres mejoras menores rescatas del origen y del estado de la app:

1. El origen tenía reporte de errores; TuCambio solo tenía
   `LocalErrorLog` invocado directamente desde el ViewModel — sin puerto.
2. La cuenta Supabase se vincula con la contraseña que el administrador
   creó; nada exigía cambiarla en el primer ingreso.
3. La edición de evidencias se limitaba al recorte 1:1; los comprobantes
   llegan rotados o con márgenes que hay que recortar libremente.

## Decisión

1. **`CrashReporter`** (`application/CrashReporter.kt`): puerto
   `record(throwable, tag)` + `recent()`. Implementación por defecto
   `LocalCrashReporter` sobre `LocalErrorLog` (registro local rotativo,
   sin envío externo). Un crash reporter remoto puede sustituirla por
   inyección sin tocar casos de uso ni UI.
2. **Contraseña inicial obligatoria**: `UserProfile.passwordChangeRequired`
   (Room MIGRATION_19_20, DB v20). `ProfileRepositoryImpl.linkRemoteIdentity`
   la activa al vincular (la credencial es la inicial); desvincular la
   limpia. `SupabaseAuthProvider.changePassword` usa
   `PUT /auth/v1/user` con el access token de la sesión; `AuthPort`
   exige mínimo 8 caracteres. En `MoreScreen`, si el perfil la tiene
   activa y Auth remoto está configurado, un `AlertDialog` no descartable
   pide la nueva contraseña dos veces; al éxito se limpia la bandera.
3. **Editor de evidencias**: `EvidenceImages` gana `rotateJpeg` (grados
   normalizados a 90°) y `cropJpeg` con coordenadas normalizadas.
   `EvidenceCropDialog` (Compose) permite mover el recuadro y ajustar
   cuatro esquinas, rotar 90° y aplicar; se ofrece desde la tarjeta de
   imagen compartida (G-EVI-02) antes de registrar. El recorte 1:1 se
   conserva como atajo.

## Alternativas descartadas

- **Forzar cierre de sesión si no cambia la contraseña**: la operación
  financiera es offline-first; bloquear el acceso local por una credencial
  remota contradice el modelo. El diálogo obligatorio en More es
  suficiente como barrera visible, y la bandera se limpia al desvincular.
- **SDK propietario de crashes (p. ej. Firebase Crashlytics)**: la misión
  prohíbe dependencias propietarias obligatorias; el puerto permite
  adoptarlo después sin refactor.
- **Editor con gesto de pinza/zoom completo**: el recuadro móvil +
  esquinas cubre el caso real (enderezar y recortar comprobantes)
  con una fracción del costo de un editor completo.

## Consecuencias

- Los errores de UI/auth quedan tras el puerto `crashReporter`.
- Vincular una cuenta Supabase siempre exige definir una contraseña
  nueva; la UI no deja continuar sin hacerlo mientras Auth esté
  configurado.
- Las evidencias compartidas pueden editarse (rotar/recorte libre)
  antes del registro; las pruebas Robolectric cubren las primitivas
  de imagen.
