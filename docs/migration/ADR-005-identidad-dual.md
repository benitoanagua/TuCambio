# ADR-005 — Identidad dual local y Supabase Auth

- **Estado:** Aceptado
- **Decisión:** D01 — PIN local offline + Supabase Auth remoto
- **Fecha:** 2026-11-29
- **Dependencia:** ADR-004 / D11

## Decisión

1. PIN local sigue siendo válido para el acceso offline. Un perfil local activo puede autenticar con su PIN sin conectividad.
2. Supabase Auth es la identidad remota. Cuando hay conectividad, el usuario puede iniciar sesión con email/contraseña y obtener un subject UUID emitido por Supabase Auth.
3. Los IDs son distintos. El ID del perfil local nunca se reutiliza como auth.users.id. La relación se almacena como vínculo local profileId → authUserId.
4. Solo se puede vincular el subject de la sesión Supabase vigente a un perfil local activo. Un mismo subject remoto no se puede vincular a dos perfiles locales en el mismo dispositivo.
5. El PIN y su hash no se envían a Supabase. La app usa exclusivamente la anon key; service_role y credenciales PostgreSQL permanecen en servidor.
6. Access/refresh tokens se guardan cifrados con AES-GCM y una clave no exportable de Android Keystore.
7. Autenticar en Supabase no concede acceso a una casa/tenant. Ktor resuelve membresía y capacidades vigentes para cada comando; D02 sigue siendo requisito para sincronizar.
8. Un fallo de Supabase no invalida el PIN local ni bloquea el modo offline.

## Implementación

- AuthPort separa login local, login remoto, refresh, logout y vínculo de identidades.
- ProfileRepository persiste el vínculo local con DataStore; el PIN y perfiles siguen en Room.
- SupabaseAuthHttpProvider usa los endpoints Auth REST de password, refresh_token y logout.
- URL y anon key se inyectan por SUPABASE_URL y SUPABASE_ANON_KEY; si faltan, el proveedor remoto queda deshabilitado.
- La pantalla Más permite vincular la cuenta remota al perfil local ya autenticado.

## Límites

- La vinculación no sustituye la aceptación de invitación ni crea tenant/membresía.
- No se sincronizan perfiles, PIN, tokens ni archivos privados.
- La sesión remota no convierte las escrituras locales en hechos confirmados por el servidor.
- D02 y los comandos PR-31 continúan siendo gates antes de activar despacho financiero.
