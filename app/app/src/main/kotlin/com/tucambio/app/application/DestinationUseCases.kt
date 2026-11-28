package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow

/** Canales/destinos de pago: CRUD, vigencia y selección para liquidación. */
class DestinationUseCases(
    private val destinations: DestinationRepository,
    private val audit: AuditRepository,
) {

    fun observeDestinations(): Flow<List<Destination>> = destinations.observeDestinations()
    suspend fun destinations() = destinations.destinations()
    suspend fun destination(id: String) = destinations.destination(id)
    suspend fun usableFor(currencyCode: String, instant: Long = System.currentTimeMillis()) =
        destinations.usableDestinationsFor(currencyCode, instant)

    suspend fun create(
        actor: UserProfile,
        label: String,
        institution: String,
        currencyCode: String,
        channelType: ChannelType,
        accountHolder: String?,
        accountNumber: String?,
        walletAddress: String?,
        qrPayload: String?,
        verificationMethod: VerificationMethod?,
        validFrom: Long,
        validUntil: Long?,
    ): Destination {
        actor.require(Capability.ADMINISTRAR)
        val dest = Destination(
            id = Ids.newId("dst"),
            label = label.trim(),
            institution = institution.trim(),
            currencyCode = Currency.codeOf(currencyCode),
            channelType = channelType,
            accountHolder = accountHolder?.takeIf { it.isNotBlank() },
            accountNumber = accountNumber?.takeIf { it.isNotBlank() },
            walletAddress = walletAddress?.takeIf { it.isNotBlank() },
            qrPayload = qrPayload?.takeIf { it.isNotBlank() },
            verificationMethod = verificationMethod,
            active = true,
            validFrom = validFrom,
            validUntil = validUntil,
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
        )
        destinations.upsertDestination(dest)
        audit.audit("Destination", dest.id, "DESTINATION_CREATED", actor, dest.label)
        return dest
    }

    suspend fun setActive(actor: UserProfile, id: String, active: Boolean) {
        actor.require(Capability.ADMINISTRAR)
        val dest = destinations.destination(id) ?: error("Destino inexistente")
        destinations.upsertDestination(dest.copy(active = active))
        audit.audit("Destination", id, if (active) "DESTINATION_ACTIVATED" else "DESTINATION_DEACTIVATED", actor)
    }
}
