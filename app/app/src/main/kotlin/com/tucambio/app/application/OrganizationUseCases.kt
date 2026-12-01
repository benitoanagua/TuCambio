package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.OrganizationRepository
import com.tucambio.app.domain.repository.ProfileRepository

/**
 * Puerto de verificación remota de membresía (D02). La implementación real
 * consultará al servidor; hasta entonces la única implementación disponible
 * niega todo (fail-closed) para que ninguna operación compartida pueda
 * despacharse sin autorización verificada.
 */
fun interface RemoteMembershipVerifier {
    suspend fun verify(remoteUserId: String, organizationId: String): Boolean
}

/** Verificador que niega toda autorización remota mientras no haya integración (fail-closed). */
object DenyAllRemoteMembershipVerifier : RemoteMembershipVerifier {
    override suspend fun verify(remoteUserId: String, organizationId: String): Boolean = false
}

/**
 * Contexto de organización del perfil local activo (D02, ADR-006).
 *
 * Reglas:
 * - El perfil local es la identidad de operación offline; la identidad
 *   remota (auth.users.id) se vincula explícitamente vía AuthPort /
 *   `ProfileRepository.linkRemoteIdentity` (ADR-005) y nunca se infiere.
 * - La organización activa seleccionada es preferencia local, no permiso.
 * - Solo una membresía ACTIVE sobre un tenant ACTIVE produce contexto
 *   autorizado; cualquier otro estado falla cerrado.
 * - Los comandos compartidos exigen además confirmación del servidor a
 *   través de [RemoteMembershipVerifier]; sin él nunca se despachan.
 */
class OrganizationUseCases(
    private val repo: OrganizationRepository,
    private val profiles: ProfileRepository,
    private val remoteVerifier: RemoteMembershipVerifier = DenyAllRemoteMembershipVerifier,
) {

    suspend fun currentProfile(): UserProfile? =
        profiles.selectedProfileId()?.let { profiles.profile(it) }

    /** `auth.users.id` vinculado al perfil, o null si no hay vínculo. */
    suspend fun remoteUserId(actor: UserProfile): String? = profiles.remoteIdentityFor(actor.id)

    /** Membresías del usuario remoto del perfil (caché local). */
    suspend fun memberships(actor: UserProfile): List<OrganizationMembership> {
        val remoteId = profiles.remoteIdentityFor(actor.id) ?: return emptyList()
        return repo.membershipsFor(remoteId)
    }

    /** Organizaciones visibles para el perfil: solo donde su membresía existe. */
    suspend fun organizations(actor: UserProfile): List<Organization> {
        val remoteId = profiles.remoteIdentityFor(actor.id) ?: return emptyList()
        val visible = repo.membershipsFor(remoteId).map { it.organizationId }.toSet()
        return repo.organizations().filter { it.id in visible }
    }

    /**
     * Selecciona la organización activa del perfil. Solo puede seleccionarse
     * una organización donde el usuario remoto tiene membresía ACTIVE sobre
     * un tenant ACTIVE; pasar `null` limpia la selección.
     */
    suspend fun selectActiveOrganization(actor: UserProfile, organizationId: String?) {
        if (organizationId == null) {
            repo.selectActiveOrganization(actor.id, null)
            return
        }
        val remoteId = profiles.remoteIdentityFor(actor.id)
            ?: throw IllegalStateException("El perfil no tiene identidad remota vinculada")
        val membership = repo.membership(organizationId, remoteId)
            ?: throw IllegalStateException("Sin membresía en la organización seleccionada")
        if (membership.status != MembershipStatus.ACTIVE)
            throw IllegalStateException("La membresía no está activa (${membership.status})")
        val org = repo.organization(organizationId)
            ?: throw IllegalStateException("Organización desconocida")
        if (org.status != OrganizationStatus.ACTIVE)
            throw IllegalStateException("La organización no está activa (${org.status})")
        repo.selectActiveOrganization(actor.id, organizationId)
    }

    /**
     * Resuelve el contexto de organización del perfil. La membresía y el
     * tenant se leen de la caché local; `remoteVerified` solo es true cuando
     * el verificador remoto confirma la membresía ahora mismo.
     */
    suspend fun activeOrganizationContext(actor: UserProfile): OrganizationAccess {
        val remoteId = profiles.remoteIdentityFor(actor.id)
            ?: return OrganizationAccess.NoRemoteIdentity
        val orgId = repo.activeOrganizationId(actor.id)
            ?: return OrganizationAccess.NoSelection
        val org = repo.organization(orgId)
        val membership = repo.membership(orgId, remoteId)
        if (org == null || membership == null)
            return OrganizationAccess.MembershipMissing(orgId)
        if (membership.status != MembershipStatus.ACTIVE)
            return OrganizationAccess.MembershipInactive(org, membership)
        if (org.status != OrganizationStatus.ACTIVE)
            return OrganizationAccess.OrganizationInactive(org, membership)
        return OrganizationAccess.Authorized(org, membership, remoteVerified = false)
    }

    /**
     * Verifica la membresía del usuario remoto contra el servidor y
     * devuelve el contexto resultante.
     */
    suspend fun verifyRemoteMembership(actor: UserProfile, organizationId: String): OrganizationAccess {
        val remoteId = profiles.remoteIdentityFor(actor.id)
            ?: return OrganizationAccess.NoRemoteIdentity
        remoteVerifier.verify(remoteId, organizationId)
        return activeOrganizationContext(actor)
    }

    /**
     * Contexto autorizado y verificado remotamente para despachar operaciones
     * compartidas. Falla cerrado: sin identidad remota, sin organización
     * activa, sin membresía/tenant activos o sin confirmación del verificador
     * remoto, lanza [RemoteAuthorizationUnavailableException]. No se usa
     * para el flujo offline local.
     */
    suspend fun requireSharedContext(actor: UserProfile): Organization {
        val remoteId = profiles.remoteIdentityFor(actor.id)
            ?: throw RemoteAuthorizationUnavailableException()
        val orgId = repo.activeOrganizationId(actor.id)
            ?: throw RemoteAuthorizationUnavailableException()
        val membership = repo.membership(orgId, remoteId)
        val org = repo.organization(orgId)
        val verified = remoteVerifier.verify(remoteId, orgId)
        if (!verified ||
            membership?.status != MembershipStatus.ACTIVE ||
            org?.status != OrganizationStatus.ACTIVE
        ) throw RemoteAuthorizationUnavailableException()
        return org
    }
}

/** La autorización remota no pudo verificarse: las operaciones compartidas no pueden despacharse. */
class RemoteAuthorizationUnavailableException : IllegalStateException(
    "Autorización remota no disponible: membresía no verificada",
)
