package com.tucambio.app.domain.model

/**
 * Perfil de usuario local para desarrollo y pruebas (selector local, NO es
 * autenticación de producción). Los roles son agrupaciones de capacidades
 * configurables (spec §39); la matriz es la fuente única de verdad.
 */
data class UserProfile(
    val id: String,
    val displayName: String,
    val role: Role,
    /** Soft-delete: un perfil inactivo no puede iniciar sesión. */
    val active: Boolean = true,
    /** "salt$sha256" del PIN local; null = sin PIN configurado. */
    val pinHash: String? = null,
    /** Preferencia de agrupación de liquidaciones (D09/ADR-010). */
    val payoutPreference: PayoutPreference = PayoutPreference.POR_DEPOSITO,
    /**
     * ADR-041: la cuenta Supabase vinculada usa credencial inicial; el
     * primer ingreso remoto exige cambiar la contraseña antes de operar.
     */
    val passwordChangeRequired: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val capabilities: Set<Capability> get() = RoleCapabilities.of(role)

    fun can(capability: Capability): Boolean = capability in capabilities
}

/** Preferencia de liquidación del socio (D09): agrupación, nunca montos. */
enum class PayoutPreference(val label: String) {
    POR_DEPOSITO("Por depósito"),
    DIARIA("Diaria"),
}

enum class Role(val label: String) {
    ADMIN("Administrador"),
    OPERACIONES("Operaciones"),
    TASAS("Tasas"),
    SOCIO("Socio"),
}

enum class Capability(val label: String) {
    OPERAR("Operar"),
    VERIFICAR("Verificar"),
    LIQUIDAR("Liquidar"),
    GESTIONAR_TASAS("Gestionar tasas"),
    GESTIONAR_CONFIGURACION("Gestionar configuración"),
    ADMINISTRAR("Administrar"),
    /** Lectura del estado de sincronización (ADR-018): ADMIN y OPERACIONES. */
    VER_SINCRONIZACION("Ver sincronización"),
}

object RoleCapabilities {
    private val matrix: Map<Role, Set<Capability>> = mapOf(
        Role.ADMIN to Capability.entries.toSet(),
        Role.OPERACIONES to setOf(
            Capability.OPERAR, Capability.VERIFICAR, Capability.LIQUIDAR,
            Capability.VER_SINCRONIZACION,
        ),
        Role.TASAS to setOf(
            Capability.OPERAR, Capability.GESTIONAR_TASAS,
        ),
        Role.SOCIO to setOf(
            Capability.OPERAR,
        ),
    )

    fun of(role: Role): Set<Capability> = matrix[role] ?: emptySet()
}
