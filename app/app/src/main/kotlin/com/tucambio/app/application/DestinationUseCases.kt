package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow

/** Canales/destinos de pago: CRUD, vigencia y selección para liquidación. */
class DestinationUseCases(
    private val destinations: DestinationRepository,
    private val audit: AuditRepository,
    private val catalog: CatalogRepository,
    private val notifications: NotificationRepository? = null,
) {

    fun observeDestinations(): Flow<List<Destination>> = destinations.observeDestinations()
    suspend fun destinations() = destinations.destinations()
    suspend fun destination(id: String) = destinations.destination(id)
    suspend fun usableFor(
        currencyCode: String,
        instant: Long = System.currentTimeMillis(),
        direction: DestinationDirection? = null,
    ) = destinations.usableDestinationsFor(currencyCode, instant)
        .filter { direction == null || it.direction == direction }

    /**
     * Destinos de pago utilizables por una operación (G-LIQ-03): moneda y
     * vigencia, dirección PAGO, y del propietario de la operación o de la casa.
     * Ordenados: predeterminado del propietario primero.
     */
    suspend fun payoutDestinationsFor(
        ownerId: String,
        currencyCode: String,
        instant: Long = System.currentTimeMillis(),
    ): List<Destination> = usableFor(currencyCode, instant, DestinationDirection.PAGO)
        .filter { it.ownerId == null || it.ownerId == ownerId }
        .sortedWith(compareByDescending<Destination> { it.isDefault }.thenBy { it.label })

    /** Canales de depósito (los define la casa; el cliente solo los consulta). */
    suspend fun depositChannelsFor(
        currencyCode: String,
        instant: Long = System.currentTimeMillis(),
    ): List<Destination> = usableFor(currencyCode, instant, DestinationDirection.DEPOSITO)
        .filter { it.ownerId == null }
        .sortedWith(compareByDescending<Destination> { it.isDefault }.thenBy { it.label })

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
        direction: DestinationDirection = DestinationDirection.PAGO,
        ownerId: String? = null,
        isDefault: Boolean = false,
        thirdParty: Boolean = false,
        monthlyLimit: Money? = null,
    ): Destination {
        val isAdmin = actor.can(Capability.ADMINISTRAR)
        // Los canales de depósito son de la casa; los destinos de pago del
        // cliente (ownerId = actor) solo los crea el SOCIO. La administración
        // puede crear tanto canales de casa (ownerId = null) como destinos
        // asignados a un cliente.
        require(direction == DestinationDirection.PAGO || isAdmin) {
            "Solo la administración puede crear canales de depósito"
        }
        val effectiveOwner = if (isAdmin) ownerId else actor.id
        if (isAdmin) {
            actor.require(Capability.ADMINISTRAR)
        } else {
            require(actor.role == Role.SOCIO) {
                "Solo el cliente (SOCIO) gestiona sus destinos de pago"
            }
        }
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
            direction = direction,
            ownerId = effectiveOwner,
            isDefault = isDefault,
            active = true,
            validFrom = validFrom,
            validUntil = validUntil,
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
            thirdParty = thirdParty && direction == DestinationDirection.PAGO,
            monthlyLimit = monthlyLimit,
        )
        if (isDefault) clearOtherDefaults(dest)
        destinations.upsertDestination(dest)
        audit.audit("Destination", dest.id, "DESTINATION_CREATED", actor,
            "${dest.label} dir=${direction.name} owner=${effectiveOwner ?: "casa"} thirdParty=$thirdParty")
        return dest
    }

    /**
     * Rotación de canal (G-CTA-01): crea el sucesor con los mismos datos y
     * cierra la vigencia del anterior. Los snapshots históricos de operaciones
     * no cambian porque congelaan el destino en el momento del uso.
     */
    suspend fun replaceWith(
        actor: UserProfile,
        id: String,
        label: String? = null,
        institution: String? = null,
        accountNumber: String? = null,
        walletAddress: String? = null,
        qrPayload: String? = null,
        verificationMethod: VerificationMethod? = null,
        validUntil: Long? = null,
        isDefault: Boolean? = null,
    ): Destination {
        actor.require(Capability.ADMINISTRAR)
        val current = destinations.destination(id) ?: error("Destino inexistente")
        val now = System.currentTimeMillis()
        val closed = current.copy(validUntil = now.coerceAtMost(current.validUntil ?: Long.MAX_VALUE))
        destinations.upsertDestination(closed)
        val successor = current.copy(
            id = Ids.newId("dst"),
            label = label?.trim()?.takeIf { it.isNotBlank() } ?: current.label,
            institution = institution?.trim()?.takeIf { it.isNotBlank() } ?: current.institution,
            accountNumber = accountNumber?.trim()?.takeIf { it.isNotBlank() } ?: current.accountNumber,
            walletAddress = walletAddress?.trim()?.takeIf { it.isNotBlank() } ?: current.walletAddress,
            qrPayload = qrPayload?.trim()?.takeIf { it.isNotBlank() } ?: current.qrPayload,
            verificationMethod = verificationMethod ?: current.verificationMethod,
            isDefault = isDefault ?: current.isDefault,
            active = true,
            validFrom = now,
            validUntil = validUntil,
            createdBy = actor.id,
            createdAt = now,
        )
        validateDestination(successor.currencyCode, successor.channelType, successor.validFrom,
            successor.validUntil, successor.accountNumber, successor.walletAddress,
            successor.qrPayload)
        if (successor.isDefault) clearOtherDefaults(successor)
        destinations.upsertDestination(successor)
        audit.audit("Destination", successor.id, "DESTINATION_ROTATED", actor,
            "succeeds=$id (${current.label})")
        audit.audit("Destination", id, "DESTINATION_ROTATION_CLOSED", actor,
            "validUntil=$now")
        return successor
    }

    /** Un solo predeterminado por propietario+moneda+dirección. */
    private suspend fun clearOtherDefaults(dest: Destination) {
        destinations.destinations()
            .filter {
                it.id != dest.id && it.isDefault && it.ownerId == dest.ownerId &&
                    it.currencyCode == dest.currencyCode && it.direction == dest.direction
            }
            .forEach { destinations.upsertDestination(it.copy(isDefault = false)) }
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
        isDefault: Boolean? = null,
        thirdParty: Boolean? = null,
        /** Nuevo límite mensual; null conserva el vigente. */
        monthlyLimit: Money? = null,
        /** true elimina el límite mensual vigente (ADR-044). */
        clearMonthlyLimit: Boolean = false,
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
            isDefault = isDefault ?: current.isDefault,
            validFrom = validFrom,
            validUntil = validUntil,
            thirdParty = thirdParty ?: current.thirdParty,
            monthlyLimit = when {
                clearMonthlyLimit -> null
                monthlyLimit != null -> monthlyLimit
                else -> current.monthlyLimit
            },
        )
        if (updated.isDefault) clearOtherDefaults(updated)
        destinations.upsertDestination(updated)
        audit.audit("Destination", id, "DESTINATION_UPDATED", actor, updated.label)
        return updated
    }

    /**
     * El cliente edita sus propios destinos de pago (G-LIQ-03): etiqueta,
     * datos de cobro y predeterminado. No puede tocar dirección, moneda,
     * vigencia ni desactivar (eso lo hace la casa por rotación).
     */
    suspend fun updateOwn(
        actor: UserProfile,
        id: String,
        label: String,
        accountHolder: String?,
        accountNumber: String?,
        walletAddress: String?,
        qrPayload: String?,
        isDefault: Boolean?,
    ): Destination {
        actor.require(Capability.OPERAR)
        require(actor.role == Role.SOCIO) {
            "Solo el cliente (SOCIO) edita sus destinos de pago"
        }
        val current = destinations.destination(id) ?: error("Destino inexistente")
        require(current.ownerId == actor.id && current.direction == DestinationDirection.PAGO) {
            "Solo puedes editar tus propios destinos de pago"
        }
        require(current.isUsableAt(System.currentTimeMillis())) { "El destino no está vigente" }
        validateDestination(current.currencyCode, current.channelType, current.validFrom,
            current.validUntil, accountNumber, walletAddress, qrPayload)
        val updated = current.copy(
            label = label.trim(),
            accountHolder = accountHolder?.trim()?.takeIf { it.isNotBlank() },
            accountNumber = accountNumber?.trim()?.takeIf { it.isNotBlank() },
            walletAddress = walletAddress?.trim()?.takeIf { it.isNotBlank() },
            qrPayload = qrPayload?.trim()?.takeIf { it.isNotBlank() },
            isDefault = isDefault ?: current.isDefault,
        )
        if (updated.isDefault) clearOtherDefaults(updated)
        destinations.upsertDestination(updated)
        audit.audit("Destination", id, "DESTINATION_UPDATED", actor, updated.label)
        return updated
    }

    /** El cliente desactiva un destino propio que ya no usa. */
    suspend fun deactivateOwn(actor: UserProfile, id: String) {
        actor.require(Capability.OPERAR)
        require(actor.role == Role.SOCIO) {
            "Solo el cliente (SOCIO) desactiva sus destinos de pago"
        }
        val current = destinations.destination(id) ?: error("Destino inexistente")
        require(current.ownerId == actor.id && current.direction == DestinationDirection.PAGO) {
            "Solo puedes desactivar tus propios destinos de pago"
        }
        destinations.upsertDestination(current.copy(active = false, isDefault = false))
        audit.audit("Destination", id, "DESTINATION_DEACTIVATED", actor)
        notifications?.notify("Destino desactivado",
            "${current.label}: el cliente lo marcó como inactivo", "Destination", id)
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
        require(dest.active != active) { "El destino ya está ${if (active) "activo" else "inactivo"}" }
        destinations.upsertDestination(dest.copy(active = active))
        audit.audit("Destination", id, if (active) "DESTINATION_ACTIVATED" else "DESTINATION_DEACTIVATED", actor)
        // Evento local al cambiar el canal/destino activo (spec: aviso al
        // operador y al cliente cuando cambia la disponibilidad del canal).
        notifications?.notify(
            if (active) "Canal activado" else "Canal desactivado",
            "${dest.label} (${dest.currencyCode}): " +
                if (active) "vuelve a estar disponible" else "ya no admite operaciones nuevas",
            "Destination", id,
        )
    }
}
