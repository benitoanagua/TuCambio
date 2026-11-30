package com.tucambio.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.application.DenyAllRemoteMembershipVerifier
import com.tucambio.app.application.OrganizationUseCases
import com.tucambio.app.application.RemoteAuthorizationUnavailableException
import com.tucambio.app.application.RemoteMembershipVerifier
import com.tucambio.app.data.local.AUDIT_IMMUTABILITY_CALLBACK
import com.tucambio.app.data.local.OrganizationRepositoryImpl
import com.tucambio.app.data.local.ProfileRepositoryImpl
import com.tucambio.app.data.local.TuCambioDatabase
import com.tucambio.app.domain.model.*
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D02 — Contexto de organización: dominio, persistencia y seguridad.
 * Cubre usuario sin organización, una y varias organizaciones, membresías
 * activas/suspendidas/revocadas, selección no autorizada, manipulación
 * local del identificador, revocación y ausencia de sesión remota.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OrganizationContextTest {

    private lateinit var db: TuCambioDatabase
    private lateinit var orgRepo: OrganizationRepositoryImpl
    private lateinit var profileRepo: ProfileRepositoryImpl
    private var verifierAllows = false
    private lateinit var orgUC: OrganizationUseCases

    private val actor = UserProfile("p1", "Socio", Role.SOCIO)
    private val remoteUser = "11111111-2222-3333-4444-555555555555"
    private val remoteUser2 = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
    private val orgA = Organization("org-a", "Casa A", "casa-a", OrganizationStatus.ACTIVE, 1L)
    private val orgB = Organization("org-b", "Casa B", "casa-b", OrganizationStatus.ACTIVE, 1L)
    private val orgSuspended = Organization("org-s", "Suspendida", "susp", OrganizationStatus.SUSPENDED, 1L)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TuCambioDatabase::class.java)
            .addCallback(AUDIT_IMMUTABILITY_CALLBACK)
            .build()
        orgRepo = OrganizationRepositoryImpl(
            context, db.organizationDao(), db.organizationMembershipDao(),
            db.organizationSettingsDao(),
        )
        profileRepo = ProfileRepositoryImpl(context, db.userProfileDao())
        verifierAllows = false
        orgUC = OrganizationUseCases(
            orgRepo, profileRepo,
            RemoteMembershipVerifier { _, _ -> verifierAllows },
        )
        // DataStore persiste entre tests del mismo sandbox: limpiar vínculos y selecciones.
        kotlinx.coroutines.runBlocking {
            orgRepo.selectActiveOrganization(actor.id, null)
            orgRepo.selectActiveOrganization("p-sin-id", null)
            profileRepo.unlinkRemoteIdentity(actor.id)
            profileRepo.unlinkRemoteIdentity("p-sin-id")
        }
    }

    @After
    fun tearDown() = db.close()


    private suspend inline fun <reified T : Throwable> expectThrows(
        noinline block: suspend () -> Unit,
    ): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        throw AssertionError("Se esperaba ${T::class.simpleName}")
    }

    private suspend fun seedOrg(org: Organization = orgA, remote: String = remoteUser,
                                status: MembershipStatus = MembershipStatus.ACTIVE) {
        orgRepo.upsertOrganization(org)
        orgRepo.upsertMembership(
            OrganizationMembership("m-${org.id}-$remote", org.id, remote, status, 1L, 1L),
        )
    }

    private suspend fun link(remote: String = remoteUser, profile: UserProfile = actor) {
        profileRepo.upsertProfile(profile)
        profileRepo.linkRemoteIdentity(profile.id, remote)
    }

    // ── Dominio ────────────────────────────────────────────────────

    @Test
    fun `perfil sin identidad remota no tiene contexto ni membresias`() = runTest {
        assertEquals(OrganizationAccess.NoRemoteIdentity, orgUC.activeOrganizationContext(actor))
        assertTrue(orgUC.memberships(actor).isEmpty())
        assertTrue(orgUC.organizations(actor).isEmpty())
    }

    @Test
    fun `identidad remota sin membresias ni seleccion`() = runTest {
        link()
        assertEquals(OrganizationAccess.NoSelection, orgUC.activeOrganizationContext(actor))
    }

    @Test
    fun `membresia activa en org activa produce contexto autorizado local`() = runTest {
        link(); seedOrg()
        orgUC.selectActiveOrganization(actor, orgA.id)
        val access = orgUC.activeOrganizationContext(actor)
        assertTrue(access is OrganizationAccess.Authorized)
        assertFalse((access as OrganizationAccess.Authorized).remoteVerified)
    }

    @Test
    fun `membresia suspendida o revocada bloquea el contexto`() = runTest {
        link()
        seedOrg(status = MembershipStatus.SUSPENDED)
        orgRepo.selectActiveOrganization(actor.id, orgA.id) // bypass para simular caché previa
        val access = orgUC.activeOrganizationContext(actor)
        assertTrue(access is OrganizationAccess.MembershipInactive)
    }

    @Test
    fun `tenant suspendido bloquea el contexto aunque la membresia este activa`() = runTest {
        link(); seedOrg(orgSuspended)
        orgRepo.selectActiveOrganization(actor.id, orgSuspended.id)
        val access = orgUC.activeOrganizationContext(actor)
        assertTrue(access is OrganizationAccess.OrganizationInactive)
    }

    @Test
    fun `seleccion de organizacion sin membresia es rechazada`() = runTest {
        link(); seedOrg()
        expectThrows<IllegalStateException> { orgUC.selectActiveOrganization(actor, orgB.id) }
        assertEquals(OrganizationAccess.NoSelection, orgUC.activeOrganizationContext(actor))
    }

    // ── Persistencia ───────────────────────────────────────────────

    @Test
    fun `la seleccion activa se restaura desde DataStore`() = runTest {
        link(); seedOrg(); seedOrg(orgB)
        orgUC.selectActiveOrganization(actor, orgA.id)
        // Nueva instancia del repo sobre el mismo DataStore.
        val repo2 = OrganizationRepositoryImpl(
            ApplicationProvider.getApplicationContext(),
            db.organizationDao(), db.organizationMembershipDao(),
            db.organizationSettingsDao(),
        )
        assertEquals(orgA.id, repo2.activeOrganizationId(actor.id))
    }

    @Test
    fun `perfil sin identidad remota no puede seleccionar organizacion`() = runTest {
        val sinIdentidad = UserProfile("p-sin-id", "Sin vínculo", Role.SOCIO)
        seedOrg()
        expectThrows<IllegalStateException> { orgUC.selectActiveOrganization(sinIdentidad, orgA.id) }
        assertNull(orgRepo.activeOrganizationId(sinIdentidad.id))
    }

    @Test
    fun `identidad remota invalida es rechazada`() = runTest {
        profileRepo.upsertProfile(actor)
        expectThrows<IllegalArgumentException> { profileRepo.linkRemoteIdentity(actor.id, "no-es-uuid") }
        expectThrows<IllegalArgumentException> { profileRepo.linkRemoteIdentity(actor.id, "123") }
    }

    @Test
    fun `funciona sin conexion - toda la resolucion es local`() = runTest {
        // Sin verificador remoto (deny-all) el contexto local sigue resolviendo.
        link(); seedOrg(); orgUC.selectActiveOrganization(actor, orgA.id)
        assertTrue(orgUC.activeOrganizationContext(actor) is OrganizationAccess.Authorized)
        assertEquals(DenyAllRemoteMembershipVerifier.verify(remoteUser, orgA.id), false)
    }

    // ── Seguridad ──────────────────────────────────────────────────

    @Test
    fun `manipular el id de organizacion en DataStore no otorga acceso`() = runTest {
        link()
        // El usuario solo tiene membresía en orgA, pero "selecciona" orgB
        // escribiendo directamente en la preferencia local.
        orgRepo.selectActiveOrganization(actor.id, orgB.id)
        // orgB ni siquiera está en caché: el contexto falla cerrado.
        assertEquals(
            OrganizationAccess.MembershipMissing(orgB.id),
            orgUC.activeOrganizationContext(actor),
        )
    }

    @Test
    fun `revocacion de membresia corta el acceso aunque la seleccion persista`() = runTest {
        link(); seedOrg(); orgUC.selectActiveOrganization(actor, orgA.id)
        // El servidor revoca: la caché se actualiza con el nuevo estado.
        orgRepo.upsertMembership(
            OrganizationMembership("m-org-a-$remoteUser", orgA.id, remoteUser,
                MembershipStatus.REVOKED, 1L, 2L),
        )
        val access = orgUC.activeOrganizationContext(actor)
        assertTrue(access is OrganizationAccess.MembershipInactive)
    }

    @Test
    fun `sin sesion remota no hay requireSharedContext`() = runTest {
        seedOrg(); orgRepo.selectActiveOrganization(actor.id, orgA.id)
        verifierAllows = true
        expectThrows<RemoteAuthorizationUnavailableException> {
            orgUC.requireSharedContext(actor)
        }
    }

    @Test
    fun `requireSharedContext exige verificacion remota aunque todo este cacheado`() = runTest {
        link(); seedOrg(); orgUC.selectActiveOrganization(actor, orgA.id)
        verifierAllows = false // verificador niega
        expectThrows<RemoteAuthorizationUnavailableException> {
            orgUC.requireSharedContext(actor)
        }
    }

    @Test
    fun `requireSharedContext devuelve la org solo si el servidor confirma`() = runTest {
        link(); seedOrg(); orgUC.selectActiveOrganization(actor, orgA.id)
        verifierAllows = true
        assertEquals(orgA, orgUC.requireSharedContext(actor))
    }

    @Test
    fun `membresia de otro usuario remoto no autoriza al perfil`() = runTest {
        link()
        seedOrg(remote = remoteUser2) // membresía de otro usuario
        // La selección segura la rechaza; y una selección forzada en DataStore
        // tampoco resuelve a un contexto autorizado.
        expectThrows<IllegalStateException> { orgUC.selectActiveOrganization(actor, orgA.id) }
        orgRepo.selectActiveOrganization(actor.id, orgA.id)
        assertEquals(
            OrganizationAccess.MembershipMissing(orgA.id),
            orgUC.activeOrganizationContext(actor),
        )
    }

    @Test
    fun `varias organizaciones - solo las membresias activas son seleccionables`() = runTest {
        link()
        seedOrg(orgA)
        seedOrg(orgB, status = MembershipStatus.REVOKED)
        orgUC.selectActiveOrganization(actor, orgA.id)
        expectThrows<IllegalStateException> { orgUC.selectActiveOrganization(actor, orgB.id) }
        assertEquals(orgA.id, orgRepo.activeOrganizationId(actor.id))
        assertEquals(2, orgUC.memberships(actor).size)
    }
}
