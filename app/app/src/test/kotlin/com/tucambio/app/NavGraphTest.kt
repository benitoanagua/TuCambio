package com.tucambio.app

import com.tucambio.app.domain.model.Role
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.ui.NavGraph
import org.junit.Assert.*
import org.junit.Test

/**
 * (UX.md §4, ADR-045) La barra inferior tiene máximo 5 destinos
 * (Inicio, Operaciones, Movimientos, Caja, Más); Tasas y Liquidaciones
 * viven en *Más* → Gestión. El guard de rutas redirige a Home cuando el
 * perfil no tiene acceso — incl. deep links y restauración de back-stack.
 */
class NavGraphTest {

    private fun profile(role: Role) = UserProfile(
        id = "usr-$role", displayName = role.label, role = role,
    )

    @Test
    fun `barra inferior tiene maximo 5 destinos y rates liquidations estan en mas`() {
        assertTrue("bottomBarRoutes no puede superar 5", NavGraph.bottomBarRoutes.size <= 5)
        assertEquals(
            listOf(NavGraph.HOME, "operations", "movements", "caja", NavGraph.MORE),
            NavGraph.bottomBarRoutes,
        )
        assertFalse("rates" in NavGraph.bottomBarRoutes)
        assertFalse("liquidations" in NavGraph.bottomBarRoutes)
        assertTrue("rates" in NavGraph.gestionRoutes)
        assertTrue("liquidations" in NavGraph.gestionRoutes)
        assertTrue("rates" in NavGraph.moreRoutes && "liquidations" in NavGraph.moreRoutes)
    }

    @Test
    fun `socio ve 4 destinos sin caja y gestion vacia en mas`() {
        val socio = profile(Role.SOCIO)
        val bottom = NavGraph.visibleBottomBar(socio)
        assertEquals(
            listOf(NavGraph.HOME, "operations", "movements", NavGraph.MORE),
            bottom,
        )

        val more = NavGraph.visibleMoreRoutes(socio)
        assertTrue("notifications" in more && "incidences" in more && "reports" in more && "evidences" in more)
        assertTrue("myDestinations" in more)
        assertTrue(NavGraph.visibleGestionRoutes(socio).isEmpty())
    }

    @Test
    fun `tasas ve rates en gestion pero no liquidaciones caja ni admin`() {
        val tasas = profile(Role.TASAS)
        val bottom = NavGraph.visibleBottomBar(tasas)
        assertEquals(
            listOf(NavGraph.HOME, "operations", "movements", NavGraph.MORE),
            bottom,
        )

        val gestion = NavGraph.visibleGestionRoutes(tasas)
        assertEquals(listOf("rates"), gestion)
        assertTrue("admin" !in NavGraph.visibleMoreRoutes(tasas))
        assertTrue("sync" !in NavGraph.visibleMoreRoutes(tasas))
    }

    @Test
    fun `operaciones ve caja liquidaciones y sync pero no rates ni admin`() {
        val ops = profile(Role.OPERACIONES)
        val bottom = NavGraph.visibleBottomBar(ops)
        assertEquals(NavGraph.bottomBarRoutes, bottom)
        assertTrue("caja" in bottom)

        val gestion = NavGraph.visibleGestionRoutes(ops)
        assertTrue("liquidations" in gestion && "sync" in gestion)
        assertFalse("rates" in gestion)
        assertFalse("admin" in gestion)
    }

    @Test
    fun `admin ve todos los destinos y gestion completa`() {
        val admin = profile(Role.ADMIN)
        assertEquals(NavGraph.bottomBarRoutes, NavGraph.visibleBottomBar(admin))
        assertEquals(NavGraph.moreRoutes, NavGraph.visibleMoreRoutes(admin))
        assertEquals(NavGraph.gestionRoutes, NavGraph.visibleGestionRoutes(admin))
    }

    @Test
    fun `toda ruta visible para un perfil esta en la barra o en mas`() {
        // Ninguna ruta de menú queda inalcanzable: cada ruta del grafo de
        // navegación accesible aparece en la barra inferior o en Más.
        Role.entries.forEach { role ->
            val p = profile(role)
            val reachable = (NavGraph.visibleBottomBar(p) + NavGraph.visibleMoreRoutes(p)).toSet()
            val menuRoutes = (NavGraph.bottomBarRoutes + NavGraph.moreRoutes).toSet()
            menuRoutes.filter { NavGraph.isAccessible(it, p) }.forEach { route ->
                assertTrue("rol $role no alcanza $route", route in reachable)
            }
        }
    }

    @Test
    fun `guard de rutas redirige a home sin capacidad y permite con ella`() {
        val socio = profile(Role.SOCIO)
        assertEquals(NavGraph.HOME, NavGraph.guardRedirect("rates", socio))
        assertEquals(NavGraph.HOME, NavGraph.guardRedirect("liquidations", socio))
        assertEquals(NavGraph.HOME, NavGraph.guardRedirect("caja", socio))
        assertEquals(NavGraph.HOME, NavGraph.guardRedirect("admin", socio))
        assertEquals(NavGraph.HOME, NavGraph.guardRedirect("sync", socio))
        assertNull(NavGraph.guardRedirect("home", socio))
        assertNull(NavGraph.guardRedirect("operations", socio))
        assertNull(NavGraph.guardRedirect("more", socio))

        val ops = profile(Role.OPERACIONES)
        assertNull(NavGraph.guardRedirect("liquidations", ops))
        assertNull(NavGraph.guardRedirect("sync", ops))
        assertNull(NavGraph.guardRedirect("caja", ops))
        assertEquals(NavGraph.HOME, NavGraph.guardRedirect("admin", ops))
        assertEquals(NavGraph.HOME, NavGraph.guardRedirect("rates", ops))
    }

    @Test
    fun `rutas parametrizadas y deep link evaluan la misma guardia`() {
        // El deep link tucambio://operation/{id} navega al patrón
        // "operation/{id}"; la guardia se evalúa sobre ese patrón.
        val socio = profile(Role.SOCIO)
        assertNull(NavGraph.guardRedirect("operation/{id}", socio))
        assertNull(NavGraph.guardRedirect("operation/new", socio))
        assertNull(NavGraph.guardRedirect("movement/{id}", socio))

        val tasas = profile(Role.TASAS)
        assertNull(NavGraph.guardRedirect("rates", tasas))
        assertEquals(NavGraph.HOME, NavGraph.guardRedirect("admin", tasas))
    }

    @Test
    fun `labels centralizados cubren todas las rutas registradas`() {
        val allRoutes = NavGraph.bottomBarRoutes + NavGraph.moreRoutes
        allRoutes.forEach { route ->
            assertNotNull("sin label para $route", NavGraph.labels[route])
        }
    }
}
