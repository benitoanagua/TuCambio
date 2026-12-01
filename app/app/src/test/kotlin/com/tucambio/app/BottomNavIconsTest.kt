package com.tucambio.app

import androidx.compose.ui.graphics.vector.ImageVector
import com.tucambio.app.domain.model.Role
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.ui.NavGraph
import com.tucambio.app.ui.theme.TcIconVectors
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * (ADR-045/046) Cada icono de la barra inferior proviene de `TcIcons`:
 * `navIcons` en TuCambioApp solo puede referenciar vectores generados por
 * `syncCarbonIcons` (`TcIconVectors`). Se verifica por reflexión porque el
 * mapa es privado del archivo de la app.
 */
class BottomNavIconsTest {

    private fun tcIconSet(): Set<ImageVector> =
        TcIconVectors::class.java.declaredFields
            .filter { ImageVector::class.java.isAssignableFrom(it.type) }
            .onEach { it.isAccessible = true }
            .map { it.get(TcIconVectors) as ImageVector }
            .toSet()

    @Suppress("UNCHECKED_CAST")
    private fun navIcons(): Map<String, ImageVector> {
        val field = Class.forName("com.tucambio.app.ui.TuCambioAppKt")
            .getDeclaredField("navIcons")
        field.isAccessible = true
        return field.get(null) as Map<String, ImageVector>
    }

    @Test
    fun `cada icono de navegacion es un vector TcIcons`() {
        val allowed = tcIconSet()
        val icons = navIcons()
        assertTrue("navIcons vacío", icons.isNotEmpty())
        icons.forEach { (route, icon) ->
            assertTrue(
                "El icono de '$route' no proviene de TcIcons/TcIconVectors",
                allowed.any { it === icon },
            )
        }
    }

    @Test
    fun `toda ruta visible de la barra tiene icono asignado`() {
        val icons = navIcons()
        Role.entries.forEach { role ->
            val profile = UserProfile(id = "u", displayName = role.label, role = role)
            NavGraph.visibleBottomBar(profile).forEach { route ->
                assertTrue(
                    "Sin icono para '$route' (rol ${role.name})",
                    route in icons,
                )
            }
        }
    }
}
