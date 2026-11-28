package com.tucambio.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.ProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.profileDataStore by preferencesDataStore(name = "profiles")

/**
 * Perfiles de prueba locales. Herramienta de desarrollo: NO es
 * autenticación de producción.
 */
class ProfileRepositoryImpl(context: Context) : ProfileRepository {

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

    override suspend fun profiles(): List<UserProfile> = PROFILES

    companion object {
        val PROFILES = listOf(
            UserProfile("usr-admin", "Administrador local", Role.ADMIN),
            UserProfile("usr-operaciones", "Operaciones local", Role.OPERACIONES),
            UserProfile("usr-tasas", "Tasas local", Role.TASAS),
            UserProfile("usr-socio", "Socio local", Role.SOCIO),
        )
    }
}
