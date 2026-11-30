package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.PinHash
import kotlinx.coroutines.flow.Flow

/**
 * Gestión de perfiles de usuario locales (G-IDP-02/PR-21):
 * alta/edición/desactivación y PIN. La eliminación física solo se permite
 * cuando el perfil no tiene historial de auditoría (la bitácora es
 * append-only, por eso el borrado queda casi siempre bloqueado).
 */
class UserUseCases(
    private val profiles: ProfileRepository,
    private val audit: AuditRepository,
) {

    fun observeProfiles(): Flow<List<UserProfile>> = profiles.observeProfiles()
    suspend fun users() = profiles.profiles()
    suspend fun user(id: String) = profiles.profile(id)

    suspend fun createProfile(
        actor: UserProfile,
        displayName: String,
        role: Role,
        pin: String,
    ): UserProfile {
        actor.require(Capability.ADMINISTRAR)
        require(displayName.isNotBlank()) { "El nombre es obligatorio" }
        require(pin.length >= 4) { "El PIN debe tener al menos 4 dígitos" }
        val now = System.currentTimeMillis()
        val profile = UserProfile(
            id = Ids.newId("usr"),
            displayName = displayName.trim(),
            role = role,
            active = true,
            pinHash = PinHash.hash(pin),
            createdAt = now,
            updatedAt = now,
        )
        profiles.upsertProfile(profile)
        audit.audit("UserProfile", profile.id, "PROFILE_CREATED", actor,
            "role=${role.name}")
        return profile
    }

    suspend fun updateProfile(
        actor: UserProfile,
        profileId: String,
        displayName: String,
        role: Role,
    ): UserProfile {
        actor.require(Capability.ADMINISTRAR)
        val current = profiles.profile(profileId) ?: error("Perfil inexistente")
        require(displayName.isNotBlank()) { "El nombre es obligatorio" }
        val updated = current.copy(
            displayName = displayName.trim(), role = role, updatedAt = System.currentTimeMillis(),
        )
        profiles.upsertProfile(updated)
        audit.audit("UserProfile", profileId, "PROFILE_UPDATED", actor,
            "role=${role.name}")
        return updated
    }

    suspend fun setActive(actor: UserProfile, profileId: String, active: Boolean): UserProfile {
        actor.require(Capability.ADMINISTRAR)
        require(profileId != actor.id || active) {
            "No puedes desactivar tu propio perfil"
        }
        val current = profiles.profile(profileId) ?: error("Perfil inexistente")
        if (!active && current.role == Role.ADMIN) {
            val admins = profiles.profiles().count { it.role == Role.ADMIN && it.active }
            require(admins > 1) { "Debe quedar al menos un administrador activo" }
        }
        val updated = current.copy(active = active, updatedAt = System.currentTimeMillis())
        profiles.upsertProfile(updated)
        audit.audit("UserProfile", profileId,
            if (active) "PROFILE_ACTIVATED" else "PROFILE_DEACTIVATED", actor)
        return updated
    }

    /**
     * Eliminación física: bloqueada si el perfil tiene historial de
     * auditoría (bitácora append-only) o es el actor actual.
     */
    suspend fun deleteProfile(actor: UserProfile, profileId: String) {
        actor.require(Capability.ADMINISTRAR)
        require(profileId != actor.id) { "No puedes eliminar tu propio perfil" }
        val current = profiles.profile(profileId) ?: error("Perfil inexistente")
        require(!audit.hasActorHistory(profileId)) {
            "El perfil tiene historial de auditoría; desactívalo en su lugar"
        }
        profiles.deleteProfile(profileId)
        audit.audit("UserProfile", profileId, "PROFILE_DELETED", actor,
            "name=${current.displayName}")
    }

    /**
     * Preferencia de agrupación de liquidaciones (D09/ADR-010): el propio
     * perfil o un ADMIN. Afecta solo la sugerencia de lotes, nunca montos.
     */
    suspend fun setPayoutPreference(
        actor: UserProfile,
        profileId: String,
        preference: PayoutPreference,
    ): UserProfile {
        if (actor.id != profileId) actor.require(Capability.ADMINISTRAR)
        val target = profiles.profile(profileId) ?: error("Perfil inexistente")
        val updated = target.copy(payoutPreference = preference, updatedAt = System.currentTimeMillis())
        profiles.upsertProfile(updated)
        audit.audit("UserProfile", profileId, "PAYOUT_PREFERENCE_SET", actor,
            "pref=${preference.name}")
        return updated
    }

    /** Cambio de PIN: el propio usuario con su PIN actual, o un admin. */
    suspend fun setPin(
        actor: UserProfile,
        profileId: String,
        newPin: String,
        currentPin: String? = null,
    ) {
        require(newPin.length >= 4) { "El PIN debe tener al menos 4 dígitos" }
        val target = profiles.profile(profileId) ?: error("Perfil inexistente")
        if (actor.id != profileId) {
            actor.require(Capability.ADMINISTRAR)
        } else {
            // Auto-cambio: verificar el PIN actual.
            require(profiles.authenticate(profileId, currentPin)) {
                "PIN actual incorrecto"
            }
        }
        profiles.upsertProfile(target.copy(
            pinHash = PinHash.hash(newPin), updatedAt = System.currentTimeMillis(),
        ))
        audit.audit("UserProfile", profileId, "PIN_CHANGED", actor)
    }
}
