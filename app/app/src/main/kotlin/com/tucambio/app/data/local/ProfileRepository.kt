package com.tucambio.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.ProfileRepository
import com.tucambio.app.domain.service.PinHash
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.profileDataStore by preferencesDataStore(name = "profiles")

/**
 * Perfiles de usuario persistidos en Room (G-IDP-02) con PIN local
 * hasheado. La identidad remota Supabase se vincula por separado y nunca
 * sustituye al PIN para operar offline. La selección libre solo se permite en debug.
 */
class ProfileRepositoryImpl(
    context: Context,
    private val dao: UserProfileDao,
) : ProfileRepository {

    private val store = context.profileDataStore
    private val key = stringPreferencesKey("selected_profile_id")

    override fun observeSelectedProfileId(): Flow<String?> =
        store.data.map { it[key] }

    override suspend fun selectedProfileId(): String? = store.data.first()[key]

    override suspend fun selectProfile(id: String?) {
        store.edit { prefs ->
            if (id == null) prefs.remove(key) else prefs[key] = id
        }
    }

    override fun observeProfiles(): Flow<List<UserProfile>> =
        dao.observeAll().map { l -> l.map { it.toDomain() } }

    override suspend fun profiles(): List<UserProfile> {
        ensureDefaults()
        return dao.all().map { it.toDomain() }
    }

    override suspend fun profile(id: String): UserProfile? =
        dao.byId(id)?.toDomain()

    override suspend fun upsertProfile(profile: UserProfile) {
        val now = System.currentTimeMillis()
        val existing = dao.byId(profile.id)
        dao.upsert(profile.toEntity().copy(
            createdAt = existing?.createdAt ?: profile.createdAt.takeIf { it > 0 } ?: now,
            updatedAt = now,
        ))
    }

    override suspend fun deleteProfile(id: String) {
        dao.delete(id)
        if (selectedProfileId() == id) selectProfile(null)
    }

    /**
     * Autenticación local: el perfil debe estar activo y tener PIN
     * configurado; el PIN debe coincidir. Sin PIN no hay acceso (ni en
     * release ni en debug vía este método — el bypass debug es de UI).
     */
    override suspend fun authenticate(profileId: String, pin: String?): Boolean {
        val p = dao.byId(profileId)?.toDomain() ?: return false
        if (!p.active) return false
        return PinHash.matches(pin, p.pinHash)
    }

    /** Vincula un subject Auth canónico a un perfil local activo. */
    override suspend fun linkRemoteIdentity(profileId: String, remoteUserId: String) {
        val canonicalId = java.util.UUID.fromString(remoteUserId).toString()
        require(canonicalId == remoteUserId.lowercase()) { "El subject remoto debe ser un UUID canónico" }
        val local = dao.byId(profileId)?.toDomain() ?: error("Perfil local inexistente")
        require(local.active) { "No se puede vincular un perfil local inactivo" }
        val key = stringPreferencesKey(REMOTE_ID_PREFIX + profileId)
        store.edit { prefs ->
            val duplicate = prefs.asMap().entries.firstOrNull { entry ->
                entry.key.name.startsWith(REMOTE_ID_PREFIX) && entry.key.name != key.name && entry.value == canonicalId
            }
            require(duplicate == null) { "La identidad Supabase ya está vinculada a otro perfil local" }
            prefs[key] = canonicalId
        }
        // ADR-041: la credencial recién vinculada es inicial; el primer
        // ingreso remoto exige cambiarla antes de operar.
        dao.byId(profileId)?.let { dao.upsert(it.copy(passwordChangeRequired = true)) }
    }

    override suspend fun remoteIdentityFor(profileId: String): String? =
        store.data.first()[stringPreferencesKey(REMOTE_ID_PREFIX + profileId)]

    override fun observeRemoteIdentity(profileId: String): Flow<String?> =
        store.data.map { it[stringPreferencesKey(REMOTE_ID_PREFIX + profileId)] }

    override suspend fun unlinkRemoteIdentity(profileId: String) {
        store.edit { it.remove(stringPreferencesKey(REMOTE_ID_PREFIX + profileId)) }
        dao.byId(profileId)?.let { dao.upsert(it.copy(passwordChangeRequired = false)) }
    }

    /** Siembra los 4 perfiles de desarrollo con PIN de desarrollo "1234". */
    private suspend fun ensureDefaults() {
        if (dao.count() > 0) return
        val now = System.currentTimeMillis()
        DEFAULTS.forEach { (id, name, role) ->
            dao.upsert(UserProfileEntity(
                id = id, displayName = name, role = role.name,
                active = true, pinHash = PinHash.hash(DEFAULT_PIN),
                createdAt = now, updatedAt = now,
            ))
        }
    }

    companion object {
        private const val REMOTE_ID_PREFIX = "remote_auth_user_id:"
        /** PIN de desarrollo de los perfiles semilla; cambiar por usuario. */
        const val DEFAULT_PIN = "1234"
        val DEFAULTS = listOf(
            Triple("usr-admin", "Administrador local", Role.ADMIN),
            Triple("usr-operaciones", "Operaciones local", Role.OPERACIONES),
            Triple("usr-tasas", "Tasas local", Role.TASAS),
            Triple("usr-socio", "Socio local", Role.SOCIO),
        )
    }
}
