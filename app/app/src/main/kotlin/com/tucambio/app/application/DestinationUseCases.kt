package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow

/** Canales/destinos de pago: CRUD, vigencia y selección para liquidación. */
class DestinationUseCases(
    private val destinations: DestinationRepository,
    private val audit: AuditRepository,
    private val catalog: CatalogRepository,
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
        validateDestination(currencyCode, channelType, validFrom, validUntil,
            accountNumber, walletAddress, qrPayload)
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


    /**
     * Actualiza los datos operativos del destino. Las operaciones existentes
     * conservan el snapshot previo, por lo que esta edición no reescribe historia.
     */
    suspend fun update(
        actor: UserProfile,
        id: String,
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
        val current = destinations.destination(id) ?: error("Destino inexistente")
        validateDestination(currencyCode, channelType, validFrom, validUntil,
            accountNumber, walletAddress, qrPayload)
        val updated = current.copy(
            label = label.trim(),
            institution = institution.trim(),
            currencyCode = Currency.codeOf(currencyCode),
            channelType = channelType,
            accountHolder = accountHolder?.trim()?.takeIf { it.isNotBlank() },
            accountNumber = accountNumber?.trim()?.takeIf { it.isNotBlank() },
            walletAddress = walletAddress?.trim()?.takeIf { it.isNotBlank() },
            qrPayload = qrPayload?.trim()?.takeIf { it.isNotBlank() },
            verificationMethod = verificationMethod,
            validFrom = validFrom,
            validUntil = validUntil,
        )
        destinations.upsertDestination(updated)
        audit.audit("Destination", id, "DESTINATION_UPDATED", actor, updated.label)
        return updated
    }

    private suspend fun validateDestination(
        currencyCode: String,
        channelType: ChannelType,
        validFrom: Long,
        validUntil: Long?,
        accountNumber: String?,
        walletAddress: String?,
        qrPayload: String?,
    ) {
        val code = Currency.codeOf(currencyCode)
        val currency = catalog.currency(code) ?: error("Moneda inexistente: $code")
        require(currency.enabled) { "La moneda $code está deshabilitada" }
        require(validFrom > 0) { "Inicio de vigencia inválido" }
        require(validUntil == null || validUntil > validFrom) { "Vigencia inválida" }
        val hasDetails = listOf(accountNumber, walletAddress, qrPayload)
            .any { !it.isNullOrBlank() }
        when (channelType) {
            ChannelType.BANK_TRANSFER -> require(!accountNumber.isNullOrBlank()) {
                "Una transferencia bancaria requiere número o identificador de cuenta"
            }
            ChannelType.WALLET, ChannelType.OTHER -> require(hasDetails) {
                "El destino requiere cuenta, dirección o payload"
            }
            ChannelType.CASH -> Unit
        }
    }

    suspend fun setActive(actor: UserProfile, id: String, active: Boolean) {
        actor.require(Capability.ADMINISTRAR)
        val dest = destinations.destination(id) ?: error("Destino inexistente")
        destinations.upsertDestination(dest.copy(active = active))
        audit.audit("Destination", id, if (active) "DESTINATION_ACTIVATED" else "DESTINATION_DEACTIVATED", actor)
    }
}
