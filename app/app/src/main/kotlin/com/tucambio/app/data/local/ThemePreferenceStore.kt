package com.tucambio.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.themePreferences by preferencesDataStore(name = "theme")

/**
 * Preferencia de tema (claro/oscuro/sistema) persistida localmente.
 * Guarda el nombre del enum `ThemeMode` como string para no acoplar la
 * capa de datos a `ui.theme`; el mapeo se hace en `AppViewModel`.
 */
class ThemePreferenceStore(context: Context) {

    private val store = context.themePreferences
    private val key = stringPreferencesKey("theme_mode")

    /** null = sin preferencia guardada (la UI aplica su valor por defecto). */
    fun observe(): Flow<String?> = store.data.map { it[key] }

    suspend fun set(modeName: String) {
        store.edit { it[key] = modeName }
    }
}
