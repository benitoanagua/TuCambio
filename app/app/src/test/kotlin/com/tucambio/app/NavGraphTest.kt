package com.tucambio.app

import com.tucambio.app.domain.model.Role
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.ui.NavGraph
import org.junit.Assert.*
import org.junit.Test

/**
 * Fase 3 (UX.md §4): la barra inferior y *Más* se filtran por capacidad, y
 * el guard de rutas redirige a Home cuando el perfil no tiene acceso —
 * incl. deep links y restauración de back-stack (mismo código de ruta).
 */
class NavGraphTest {

    private fun profile(role: Role) = UserProfile(
        id = "usr-$role", displayName = role.label, role = role,
    )

    @Test
    fun `socio no ve tasas liquidaciones caja ni entradas de gestion en mas`() {
        val socio = profile(Role.SOCIO)
        val bottom = NavGraph.visibleBottomBar(socio)
        assertFalse("rates" in bottom)
        assertFalse("liquidations" in bottom)
        assertFalse("caja" in bottom)
        assertTrue("home" in bottom && "operations" in bottom && "movements" in bottom && "more" in bottom)

        val more = NavGraph.visibleMoreRoutes(socio)
        assertFalse("admin" in more)
        assertFalse("sync" in more)
        assertTrue("notifications" in more && "incidences" in more && "reports" in more && "evidences" in more)
    }

    @Test
    fun `tasas ve rates pero no liquidaciones caja ni admin`() {
        val tasas = profile(Role.TASAS)
        val bottom = NavGraph.visibleBottomBar(tasas)
        assertTrue("rates" in bottom)
        assertFalse("liquidations" in bottom)
        assertFalse("caja" in bottom)

        val more = NavGraph.visibleMoreRoutes(tasas)
        assertFalse("admin" in more)
        assertFalse("sync" in more)
    }

    @Test
    fun `operaciones ve liquidaciones caja y sync pero no rates ni admin`() {
        val ops = profile(Role.OPERACIONES)
        val bottom = NavGraph.visibleBottomBar(ops)
        assertFalse("rates" in bottom)
        assertTrue("liquidations" in bottom && "caja" in bottom)

        val more = NavGraph.visibleMoreRoutes(ops)
        assertTrue("sync" in more)
        assertFalse("admin" in more)
    }

    @Test
    fun `admin ve todos los destinos`() {
        val admin = profile(Role.ADMIN)
        assertEquals(NavGraph.bottomBarRoutes, NavGraph.visibleBottomBar(admin))
        assertEquals(NavGraph.moreRoutes, NavGraph.visibleMoreRoutes(admin))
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
