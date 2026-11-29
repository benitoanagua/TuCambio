package com.tucambio.app.domain.service

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * PIN local con hash salted SHA-256 ("salt$hex"). Provisional pendiente de
 * D01 (biometría/Supabase Auth); nunca se almacena el PIN en claro.
 */
object PinHash {
    private val random = SecureRandom()

    fun hash(pin: String): String {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((salt + pin.toByteArray(Charsets.UTF_8)))
        return salt.joinToString("") { "%02x".format(it) } + "$" +
            digest.joinToString("") { "%02x".format(it) }
    }

    fun matches(pin: String?, stored: String?): Boolean {
        if (pin.isNullOrBlank() || stored.isNullOrBlank()) return false
        val saltHex = stored.substringBefore('$')
        val expected = stored.substringAfter('$', "")
        if (saltHex.isEmpty() || expected.isEmpty()) return false
        val salt = saltHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(salt + pin.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return digest == expected
    }
}
