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
 * hasheado (G-IDP-01, provisional pendiente de D01: biometría/JWT).
 * La selección libre sin PIN solo se permite en builds debug.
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

    /** Siembra los 4 perfiles de desarrollo con PIN provisional "1234" (D01 pendiente). */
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
        /** PIN provisional de los perfiles semilla; cambiar por usuario (pendiente D01). */
        const val DEFAULT_PIN = "1234"
        val DEFAULTS = listOf(
            Triple("usr-admin", "Administrador local", Role.ADMIN),
            Triple("usr-operaciones", "Operaciones local", Role.OPERACIONES),
            Triple("usr-tasas", "Tasas local", Role.TASAS),
            Triple("usr-socio", "Socio local", Role.SOCIO),
        )
    }
}
