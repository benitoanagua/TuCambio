package com.tucambio.app.application

import com.tucambio.app.domain.repository.ProfileRepository

data class RemoteAuthIdentity(val userId: String, val email: String?)

interface SupabaseAuthProvider {
    val configured: Boolean
    suspend fun signIn(email: String, password: String): RemoteAuthIdentity
    suspend fun refreshSession(): RemoteAuthIdentity?
    suspend fun currentIdentity(): RemoteAuthIdentity?
    /** Access token de la sesión actual para llamadas API/RPC; null si no hay sesión. */
    suspend fun accessToken(): String?
    suspend fun signOut()
    /**
     * Cambia la contraseña de la cuenta autenticada (ADR-041).
     * Requiere sesión activa; el servidor decide la política de seguridad.
     */
    suspend fun changePassword(newPassword: String)
}

interface AuthPort {
    val remoteAuthAvailable: Boolean
    suspend fun authenticateOffline(profileId: String, pin: String?): Boolean
    suspend fun signInRemote(email: String, password: String): RemoteAuthIdentity
    suspend fun refreshRemoteSession(): RemoteAuthIdentity?
    suspend fun currentRemoteIdentity(): RemoteAuthIdentity?
    suspend fun linkRemoteIdentity(profileId: String, remoteUserId: String)
    suspend fun remoteIdentityFor(profileId: String): String?
    /** Access token Supabase de la sesión remota actual; null si no hay sesión. */
    suspend fun currentAccessToken(): String?
    suspend fun signOutRemote()
    /** Cambia la contraseña de la sesión remota actual (PUT /auth/v1/user). */
    suspend fun changeRemotePassword(newPassword: String)
}

class OfflineFirstAuthPort(
    private val profiles: ProfileRepository,
    private val remote: SupabaseAuthProvider?,
) : AuthPort {
    override val remoteAuthAvailable: Boolean get() = remote?.configured == true
    override suspend fun authenticateOffline(profileId: String, pin: String?) =
        profiles.authenticate(profileId, pin)

    override suspend fun signInRemote(email: String, password: String): RemoteAuthIdentity {
        require(remoteAuthAvailable) { "Supabase Auth no está configurado" }
        require(email.isNotBlank() && password.isNotBlank()) { "Email y contraseña son obligatorios" }
        return requireNotNull(remote).signIn(email.trim(), password)
    }

    override suspend fun refreshRemoteSession(): RemoteAuthIdentity? =
        if (remoteAuthAvailable) remote?.refreshSession() else null
    override suspend fun currentRemoteIdentity(): RemoteAuthIdentity? =
        if (remoteAuthAvailable) remote?.currentIdentity() else null

    override suspend fun linkRemoteIdentity(profileId: String, remoteUserId: String) {
        val current = currentRemoteIdentity() ?: error("Primero inicia sesión en Supabase")
        require(current.userId == remoteUserId) { "La identidad remota no coincide con la sesión autenticada" }
        profiles.linkRemoteIdentity(profileId, remoteUserId)
    }

    override suspend fun remoteIdentityFor(profileId: String) = profiles.remoteIdentityFor(profileId)
    override suspend fun currentAccessToken(): String? =
        if (remoteAuthAvailable) remote?.accessToken() else null
    override suspend fun signOutRemote() { if (remoteAuthAvailable) remote?.signOut() }

    override suspend fun changeRemotePassword(newPassword: String) {
        require(remoteAuthAvailable) { "Supabase Auth no está configurado" }
        require(newPassword.length >= 8) { "La contraseña debe tener al menos 8 caracteres" }
        requireNotNull(remote).changePassword(newPassword)
    }
}
