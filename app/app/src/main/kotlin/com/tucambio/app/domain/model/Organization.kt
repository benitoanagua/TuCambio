package com.tucambio.app.domain.model

/**
 * D02 — Contexto de organización (tenant) para comandos compartidos.
 *
 * Modelo alineado con el esquema servidor (`tenants`,
 * `tenant_memberships`): la organización remota es la autoridad; lo que se
 * persiste localmente es una caché de membresías descubiertas y la
 * selección activa, que es solo una preferencia de navegación — nunca una
 * concesión de permisos.
 */

/** Estado del tenant remoto (espejo de `tenants.status`). */
enum class OrganizationStatus(val label: String) {
    ACTIVE("Activa"),
    SUSPENDED("Suspendida"),
    CLOSED("Cerrada"),
}

/** Estado de la membresía del usuario remoto en el tenant. */
enum class MembershipStatus(val label: String) {
    ACTIVE("Activa"),
    SUSPENDED("Suspendida"),
    REVOKED("Revocada"),
}

/** Organización remota (tenant) cacheada localmente desde el servidor. */
data class Organization(
    val id: String,
    val name: String,
    val slug: String,
    val status: OrganizationStatus,
    /** Instante de la última sincronización de este registro (ms epoch). */
    val syncedAt: Long,
)

/** Membresía de una identidad remota en una organización. */
data class OrganizationMembership(
    val id: String,
    val organizationId: String,
    /** `auth.users.id` de Supabase (uuid), no el id del perfil local. */
    val remoteUserId: String,
    val status: MembershipStatus,
    val joinedAt: Long,
    val syncedAt: Long,
)

/**
 * Vínculo explícito perfil local ↔ identidad remota (auth.users.id).
 * No concede autorización: solo permite resolver membresías en el servidor.
 */
data class RemoteIdentity(
    val profileId: String,
    val remoteUserId: String,
    val linkedAt: Long,
    /** Última confirmación del servidor de que la identidad es válida. */
    val lastVerifiedAt: Long?,
)

/**
 * Resultado de resolver el contexto de organización activa para un perfil.
 * `Authorized` solo significa que la caché local es coherente; los comandos
 * compartidos exigen además `remoteVerified == true` (verificación en
 * servidor), que hoy siempre es false hasta que exista el cliente Supabase
 * (M1.3) — el gate de comandos compartidos falla cerrado.
 */
sealed interface OrganizationAccess {
    /** El perfil local no tiene identidad remota vinculada. */
    data object NoRemoteIdentity : OrganizationAccess

    /** No hay organización activa seleccionada. */
    data object NoSelection : OrganizationAccess

    /** La selección apunta a una organización sin membresía cacheada. */
    data class MembershipMissing(val organizationId: String) : OrganizationAccess

    /** La membresía existe pero no está activa (suspendida o revocada). */
    data class MembershipInactive(
        val organization: Organization,
        val membership: OrganizationMembership,
    ) : OrganizationAccess

    /** La organización está suspendida o cerrada en el servidor. */
    data class OrganizationInactive(
        val organization: Organization,
        val membership: OrganizationMembership,
    ) : OrganizationAccess

    /** Contexto local coherente. `remoteVerified` exige confirmación servidor. */
    data class Authorized(
        val organization: Organization,
        val membership: OrganizationMembership,
        val remoteVerified: Boolean,
    ) : OrganizationAccess
}
