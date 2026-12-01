package com.tucambio.app.ui

import com.tucambio.app.R
import com.tucambio.app.domain.model.Capability
import com.tucambio.app.domain.model.UserProfile

/**
 * Mapa central de navegación (UX.md §4): destinos de la barra
 * inferior, entradas de *Más*, labels y capacidad requerida por ruta.
 *
 * La UI decide **visibilidad** con `profile.can(...)` — nunca con
 * `role == …`. Esto no es autorización: las reglas reales siguen en los
 * casos de uso y en el servidor (RLS). Ocultar una opción no es una barrera.
 */
object NavGraph {

    const val HOME = "home"
    const val MORE = "more"

    /**
     * Destino de la barra inferior, en orden visual (ADR-045: máximo 5).
     * Tasas y Liquidaciones viven en *Más*, sección Gestión.
     */
    val bottomBarRoutes = listOf(
        HOME, "operations", "movements", "caja", MORE,
    )

    /**
     * Entradas de gestión dentro de *Más* (ADR-045): destinos que antes
     * ocupaban la barra y ahora cuelgan de la sección «Gestión».
     */
    val gestionRoutes = listOf("rates", "liquidations", "admin", "sync")

    /** Labels centralizados de destinos (barra inferior y *Más*). */
    val labels = mapOf<String, Int>(
        HOME to R.string.inicio,
        "operations" to R.string.operaciones,
        "movements" to R.string.movimientos,
        "rates" to R.string.tasas,
        "liquidations" to R.string.liquidaciones,
        "caja" to R.string.caja,
        MORE to R.string.mas,
        "admin" to R.string.administracion,
        "incidences" to R.string.incidencias,
        "reports" to R.string.reportes_e_historial,
        "notifications" to R.string.notificaciones,
        "evidences" to R.string.evidencias,
        "myDestinations" to R.string.mis_destinos_de_pago,
        "sync" to R.string.sincronizacion,
    )

    /**
     * Entradas de *Más* en orden visual. La apariencia no es una ruta:
     * vive dentro de la propia pantalla.
     */
    val moreRoutes = listOf(
        "notifications", "incidences", "reports", "evidences",
        "myDestinations",
    ) + gestionRoutes

    /**
     * Patrón de ruta (tal como lo registra Navigation) → capacidad mínima
     * para ver la pantalla. `null` = cualquier perfil autenticado.
     *
     * Criterio: la capacidad que define la función principal del área.
     * `OPERAR` la tienen todos los roles, por eso las rutas operativas
     * (operaciones, movimientos, evidencias…) quedan abiertas a todo
     * perfil autenticado; las de gestión se filtran por su capacidad.
     */
    private val requiredCapability = mapOf(
        "rates" to Capability.GESTIONAR_TASAS,
        "liquidations" to Capability.LIQUIDAR,
        "caja" to Capability.LIQUIDAR,
        "admin" to Capability.ADMINISTRAR,
        "sync" to Capability.VER_SINCRONIZACION,
    )

    /** Capacidad requerida por un patrón de ruta; null si es abierta. */
    fun requiredCapability(route: String): Capability? = requiredCapability[route]

    /** ¿El perfil puede ver esta ruta? (visibilidad, no autorización). */
    fun isAccessible(route: String, profile: UserProfile): Boolean =
        requiredCapability[route]?.let { profile.can(it) } ?: true

    /** Destinos de la barra inferior visibles para el perfil. */
    fun visibleBottomBar(profile: UserProfile): List<String> =
        bottomBarRoutes.filter { isAccessible(it, profile) }

    /** Entradas de *Más* visibles para el perfil, en orden. */
    fun visibleMoreRoutes(profile: UserProfile): List<String> =
        moreRoutes.filter { isAccessible(it, profile) }

    /** Entradas de la sección Gestión de *Más* visibles para el perfil. */
    fun visibleGestionRoutes(profile: UserProfile): List<String> =
        gestionRoutes.filter { isAccessible(it, profile) }

    /**
     * Guardia de rutas (UX.md §4 «Defensa de navegación»): si el perfil no
     * tiene la capacidad, la pantalla no se renderiza y se redirige a Home.
     * Devuelve la ruta destino de la redirección, o null si es accesible.
     * Cubre deep links y restauración de back-stack porque se evalúa en
     * cada destino al componerse.
     */
    fun guardRedirect(route: String, profile: UserProfile): String? =
        if (isAccessible(route, profile)) null else HOME
}
