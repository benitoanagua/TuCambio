package com.tucambio.app

import com.tucambio.app.application.OfflineFirstAuthPort
import com.tucambio.app.application.RemoteAuthIdentity
import com.tucambio.app.application.SupabaseAuthProvider
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.domain.repository.ProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthPortTest {
    @Test
    fun `offline authentication delegates to local PIN repository`() = runBlocking {
        val profiles = FakeProfiles().apply { authenticated = true }
        val port = OfflineFirstAuthPort(profiles, null)
        assertTrue(port.authenticateOffline("local-profile", "1234"))
        assertFalse(port.remoteAuthAvailable)
    }

    @Test
    fun `remote identity can only be linked from current authenticated session`() = runBlocking {
        val profiles = FakeProfiles()
        val remote = FakeRemote(RemoteAuthIdentity("10000000-0000-0000-0000-000000000001", "user@example.test"))
        val port = OfflineFirstAuthPort(profiles, remote)
        val identity = port.signInRemote("user@example.test", "secret")
        port.linkRemoteIdentity("local-profile", identity.userId)
        assertEquals(identity.userId, profiles.linkedRemoteId)
    }

    @Test
    fun `link rejects identity different from authenticated session`() = runBlocking {
        val profiles = FakeProfiles()
        val remote = FakeRemote(RemoteAuthIdentity("10000000-0000-0000-0000-000000000001", null))
        val port = OfflineFirstAuthPort(profiles, remote)
        try {
            port.linkRemoteIdentity("local-profile", "20000000-0000-0000-0000-000000000002")
            throw AssertionError("Expected identity mismatch to fail")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("no coincide"))
        }
    }

    @Test
    fun `remote login fails closed when provider is not configured`() = runBlocking {
        val port = OfflineFirstAuthPort(FakeProfiles(), null)
        try {
            port.signInRemote("user@example.test", "secret")
            throw AssertionError("Expected missing provider to fail")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("no está configurado"))
        }
    }

    @Test
    fun `remote password change delegates to provider and enforces minimum length`() = runBlocking {
        val remote = FakeRemote(RemoteAuthIdentity("10000000-0000-0000-0000-000000000001", null))
        val port = OfflineFirstAuthPort(FakeProfiles(), remote)
        port.changeRemotePassword("nueva-clave-123")
        assertEquals("nueva-clave-123", remote.changedPassword)
        try {
            port.changeRemotePassword("corta")
            throw AssertionError("Expected short password to fail")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("8 caracteres"))
        }
    }

    private class FakeRemote(private val identity: RemoteAuthIdentity) : SupabaseAuthProvider {
        override val configured = true
        override suspend fun signIn(email: String, password: String) = identity
        override suspend fun refreshSession() = identity
        override suspend fun currentIdentity() = identity
        override suspend fun accessToken(): String? = "test-token"
        override suspend fun signOut() = Unit
        var changedPassword: String? = null
        override suspend fun changePassword(newPassword: String) { changedPassword = newPassword }
    }

    private class FakeProfiles : ProfileRepository {
        var authenticated = false
        var linkedRemoteId: String? = null
        override fun observeSelectedProfileId(): Flow<String?> = flowOf(null)
        override suspend fun selectedProfileId(): String? = null
        override suspend fun selectProfile(id: String?) = Unit
        override fun observeProfiles(): Flow<List<UserProfile>> = flowOf(emptyList())
        override suspend fun profiles(): List<UserProfile> = emptyList()
        override suspend fun profile(id: String): UserProfile? = null
        override suspend fun upsertProfile(profile: UserProfile) = Unit
        override suspend fun deleteProfile(id: String) = Unit
        override suspend fun authenticate(profileId: String, pin: String?) = authenticated
        override suspend fun linkRemoteIdentity(profileId: String, remoteUserId: String) {
            linkedRemoteId = remoteUserId
        }
        override suspend fun remoteIdentityFor(profileId: String) = linkedRemoteId
        override fun observeRemoteIdentity(profileId: String): Flow<String?> = flowOf(linkedRemoteId)
        override suspend fun unlinkRemoteIdentity(profileId: String) {
            linkedRemoteId = null
        }
    }
}
