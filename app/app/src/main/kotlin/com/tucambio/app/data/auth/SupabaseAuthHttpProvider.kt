package com.tucambio.app.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.tucambio.app.application.RemoteAuthIdentity
import com.tucambio.app.application.SupabaseAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Cliente mínimo de Supabase Auth REST. Solo usa la anon key, nunca service_role. */
class SupabaseAuthHttpProvider(
    context: Context,
    private val projectUrl: String,
    private val anonKey: String,
) : SupabaseAuthProvider {
    private val sessionStore = EncryptedSupabaseSessionStore(context.applicationContext)
    private val json = Json { ignoreUnknownKeys = true }
    override val configured: Boolean get() = projectUrl.startsWith("https://") && anonKey.isNotBlank()

    override suspend fun signIn(email: String, password: String): RemoteAuthIdentity = withContext(Dispatchers.IO) {
        persistSession(request("token?grant_type=password", buildJsonObject {
            put("email", email); put("password", password)
        }.toString()))
    }

    override suspend fun refreshSession(): RemoteAuthIdentity? = withContext(Dispatchers.IO) {
        val refresh = sessionStore.read()?.get("refresh_token")?.jsonPrimitive?.content ?: return@withContext null
        persistSession(request("token?grant_type=refresh_token", buildJsonObject {
            put("refresh_token", refresh)
        }.toString()))
    }

    override suspend fun currentIdentity(): RemoteAuthIdentity? = withContext(Dispatchers.IO) {
        val stored = sessionStore.read() ?: return@withContext null
        val id = stored["user_id"]?.jsonPrimitive?.content ?: return@withContext null
        RemoteAuthIdentity(id, stored["email"]?.jsonPrimitive?.content?.ifBlank { null })
    }

    override suspend fun accessToken(): String? = withContext(Dispatchers.IO) {
        sessionStore.read()?.get("access_token")?.jsonPrimitive?.content
    }

    override suspend fun signOut() = withContext(Dispatchers.IO) {
        val access = sessionStore.read()?.get("access_token")?.jsonPrimitive?.content
        try { if (!access.isNullOrBlank()) request("logout", bearer = access) }
        finally { sessionStore.clear() }
    }

    /** PUT /auth/v1/user con la sesión actual (ADR-041: cambio de contraseña). */
    override suspend fun changePassword(newPassword: String): Unit = withContext(Dispatchers.IO) {
        val access = sessionStore.read()?.get("access_token")?.jsonPrimitive?.content
            ?: throw IOException("No hay sesión remota activa")
        request("user", method = "PUT", bearer = access, body = buildJsonObject {
            put("password", newPassword)
        }.toString())
        Unit
    }

    private fun persistSession(response: kotlinx.serialization.json.JsonObject): RemoteAuthIdentity {
        val user = response["user"]?.jsonObject ?: throw IOException("Supabase Auth no devolvió el usuario")
        val rawId = user["id"]?.jsonPrimitive?.content ?: throw IOException("Supabase Auth no devolvió el subject")
        val id = runCatching { java.util.UUID.fromString(rawId).toString() }.getOrNull()
            ?: throw IOException("Supabase Auth devolvió un UUID inválido")
        require(id == rawId.lowercase()) { "Supabase Auth devolvió un subject no canónico" }
        val access = response["access_token"]?.jsonPrimitive?.content ?: throw IOException("Falta access_token")
        val refresh = response["refresh_token"]?.jsonPrimitive?.content ?: throw IOException("Falta refresh_token")
        val email = user["email"]?.jsonPrimitive?.content
        sessionStore.write(buildJsonObject {
            put("user_id", id); put("email", email ?: "")
            put("access_token", access); put("refresh_token", refresh)
        }.toString())
        return RemoteAuthIdentity(id, email)
    }

    private fun request(
        path: String,
        method: String = "POST",
        body: String? = null,
        bearer: String? = null,
    ): kotlinx.serialization.json.JsonObject {
        require(configured) { "Supabase Auth requiere HTTPS y anon key" }
        val connection = URL(projectUrl.trimEnd('/') + "/auth/v1/" + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 5_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("apikey", anonKey)
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Content-Type", "application/json")
        if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    val error = json.parseToJsonElement(payload).jsonObject
                    error["msg"]?.jsonPrimitive?.content ?: error["message"]?.jsonPrimitive?.content
                }.getOrNull()
                throw IOException(detail ?: "Supabase Auth respondió HTTP $status")
            }
            return if (payload.isBlank()) kotlinx.serialization.json.buildJsonObject { }
                else json.parseToJsonElement(payload).jsonObject
        } finally { connection.disconnect() }
    }
}

private class EncryptedSupabaseSessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("supabase_auth_session", Context.MODE_PRIVATE)
    private val alias = "com.tucambio.supabase.auth.session"

    fun write(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val packed = cipher.iv + cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        check(prefs.edit().putString("encrypted_session", Base64.encodeToString(packed, Base64.NO_WRAP)).commit())
    }

    fun read(): kotlinx.serialization.json.JsonObject? {
        val encoded = prefs.getString("encrypted_session", null) ?: return null
        return runCatching {
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            require(packed.size > 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
            Json.parseToJsonElement(String(cipher.doFinal(packed.copyOfRange(12, packed.size)), StandardCharsets.UTF_8)).jsonObject
        }.getOrElse { clear(); null }
    }

    fun clear() { prefs.edit().remove("encrypted_session").commit() }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
}
