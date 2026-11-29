# ADR-006 — Contexto de organización y autorización (D02)

**Estado:** implementado en cliente (Android) y servidor (SQL ya existente); ratificación de la parte de "contraparte" (casa/sucursal/socio) sigue pendiente como decisión de negocio para PR-19/PR-20.

## Contexto

D02 exige definir el modelo de organización (tenant), la pertenencia de usuarios y el contexto de autorización necesario para ejecutar comandos remotos de forma segura. Es un bloqueo arquitectónico para la sincronización de comandos financieros (F8), que permanece sin implementar.

El servidor ya tenía el modelo multi-tenant (`tenants`, `tenant_memberships`, `tenant_roles`, `tenant_role_capabilities`, `membership_roles`, `tenant_invitations`) con RLS y `resolve_tenant_access()` SECURITY DEFINER (ver `supabase/IDENTITY.md`). Lo que faltaba era el lado cliente: cómo un perfil local descubre sus organizaciones, cómo se selecciona la activa y cómo se garantiza que ninguna operación compartida se despache sin autorización verificada.

## Decisiones

1. **Identidad dual preservada.** El PIN local (`user_profiles`) sigue siendo la identidad de operación offline. La identidad remota es el vínculo explícito `user_profiles.id ↔ auth.users.id` que ya gestiona `ProfileRepository`/`AuthPort` (ADR-005, validación de UUID canónico, perfil activo y unicidad); nunca se infiere del perfil ni del `organization_id`.
2. **La selección local no es un permiso.** La organización activa por perfil se guarda en DataStore (`organizations` → `active_org_<profileId>`) como preferencia de navegación. Manipularla no concede acceso: la resolución del contexto vuelve a comprobar membresía y estado del tenant en la caché, y los comandos compartidos exigen verificación remota.
3. **Caché de solo lectura.** `organizations` y `organization_memberships` en Room (v13) son una copia de lectura del servidor (`syncedAt` marca la frescura). La autoridad es siempre el servidor (RLS + `resolve_tenant_access`).
4. **Fail-closed.** `OrganizationAccess` distingue: sin identidad remota, sin selección, membresía ausente, membresía inactiva (suspendida/revocada), tenant inactivo y `Authorized` (solo caché coherente, `remoteVerified=false`). `requireSharedContext` lanza `RemoteAuthorizationUnavailableException` salvo que `RemoteMembershipVerifier` confirme la membresía en el servidor. La única implementación disponible hoy es `DenyAllRemoteMembershipVerifier` → **ninguna operación compartida puede despacharse**.
5. **Descubrimiento de membresías.** Nueva función SQL `my_tenant_memberships()` SECURITY DEFINER: RLS solo permite SELECT de membresías propias activas, por lo que sin la función el cliente no podría descubrir membresías suspendidas/revocadas ni listar tenants donde fue expulsado. Devuelve solo las filas del `auth.uid()` actual.
6. **Offline intacto.** Toda la resolución del contexto es local; sin red el flujo offline sigue funcionando. La verificación remota es un paso adicional solo para operaciones compartidas.
7. **Sin `service_role` en Android** y sin roles decididos por el cliente: los roles/capacidades los asigna el servidor.

## Consecuencias

- Room v13 añade `organizations`, `organization_memberships` (caché de tenants/membresías); la identidad remota permanece en `ProfileRepository`/DataStore según ADR-005, sin tabla duplicada. Migración `MIGRATION_12_13` y esquema `13.json` versionados; `RoomSchemaMigrationTest` cubre v1→v13 y v12→v13.
- `OrganizationUseCases` expone: vincular/desvincular identidad remota (uuid validado), listar membresías/organizaciones visibles, selección validada (misma regla que el contexto) y `requireSharedContext` para el futuro dispatcher.
- `OrganizationContextTest` cubre dominio, persistencia (restauración DataStore, offline), seguridad (manipulación del id, revocación, membresía de otro usuario, ausencia de sesión) — 15 casos.
- UI: pestaña "Organización" en `AdminScreen` (vínculo, estado del contexto, membresías y selector).
- **Pendiente para habilitar el dispatcher financiero:** adaptador real de `RemoteMembershipVerifier` contra Ktor/Supabase (M1.3 cliente Auth sigue abierto), sincronización de la caché de membresías desde el servidor, y la decisión de negocio residual sobre el modelo de contraparte (casa/sucursal/socio) que condiciona PR-19/PR-20/PR-14.

## Alternativas descartadas

- Confiar en `organization_id` del cliente o en la sesión Supabase como prueba de pertenencia: rechazado por el enunciado D02 y por RLS.
- Roles en DataStore/Room como fuente de autorización: el dispositivo no es autoridad.
- Modelo de contraparte (socios/plana) en esta tarea: sigue siendo decisión de negocio; este ADR solo fija la organización/tenant.
