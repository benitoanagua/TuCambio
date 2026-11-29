package com.tucambio.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.OrganizationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.organizationPreferences by preferencesDataStore(name = "organizations")

/**
 * Caché local de organizaciones/membresías + preferencia de organización
 * activa por perfil. Nada de esto concede acceso remoto: es una copia de
 * lectura y una preferencia de navegación. La autorización real la decide
 * el servidor (RLS + resolve_tenant_access).
 */
class OrganizationRepositoryImpl(
    private val context: Context,
    private val organizationDao: OrganizationDao,
    private val membershipDao: OrganizationMembershipDao,
    private val remoteIdentityDao: RemoteIdentityDao,
) : OrganizationRepository {

    private fun key(profileId: String) = stringPreferencesKey("active_org_$profileId")

    override fun observeOrganizations(): Flow<List<Organization>> =
        organizationDao.observeAll().map { list -> list.map { it.toDomain() } }
    override suspend fun organizations(): List<Organization> =
        organizationDao.all().map { it.toDomain() }
    override suspend fun organization(id: String): Organization? =
        organizationDao.byId(id)?.toDomain()
    override suspend fun upsertOrganization(organization: Organization) =
        organizationDao.upsert(organization.toEntity())

    override fun observeMemberships(remoteUserId: String): Flow<List<OrganizationMembership>> =
        membershipDao.observeForUser(remoteUserId).map { list -> list.map { it.toDomain() } }
    override suspend fun membershipsFor(remoteUserId: String): List<OrganizationMembership> =
        membershipDao.forUser(remoteUserId).map { it.toDomain() }
    override suspend fun membership(
        organizationId: String,
        remoteUserId: String,
    ): OrganizationMembership? = membershipDao.forOrgAndUser(organizationId, remoteUserId)?.toDomain()
    override suspend fun upsertMembership(membership: OrganizationMembership) =
        membershipDao.upsert(membership.toEntity())
    override suspend fun deleteMembership(id: String) = membershipDao.delete(id)

    override suspend fun remoteIdentityFor(profileId: String): RemoteIdentity? =
        remoteIdentityDao.byProfile(profileId)?.toDomain()
    override fun observeRemoteIdentities(): Flow<List<RemoteIdentity>> =
        remoteIdentityDao.observeAll().map { list -> list.map { it.toDomain() } }
    override suspend fun upsertRemoteIdentity(identity: RemoteIdentity) =
        remoteIdentityDao.upsert(identity.toEntity())
    override suspend fun deleteRemoteIdentity(profileId: String) =
        remoteIdentityDao.delete(profileId)

    override fun observeActiveOrganizationId(profileId: String): Flow<String?> =
        context.organizationPreferences.data.map { it[key(profileId)] }
    override suspend fun activeOrganizationId(profileId: String): String? =
        context.organizationPreferences.data.first()[key(profileId)]
    override suspend fun selectActiveOrganization(profileId: String, organizationId: String?) {
        context.organizationPreferences.edit { prefs ->
            val k = key(profileId)
            if (organizationId == null) prefs.remove(k) else prefs[k] = organizationId
        }
    }
}
