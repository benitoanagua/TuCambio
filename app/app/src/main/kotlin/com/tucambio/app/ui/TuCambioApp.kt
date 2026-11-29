package com.tucambio.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.ui.screens.*
import kotlinx.coroutines.launch

private data class NavItem(val route: String, val label: String, val icon: ImageVector)

private val navItems = listOf(
    NavItem("home", "Inicio", Icons.Default.Home),
    NavItem("operations", "Operaciones", Icons.Default.SwapHoriz),
    NavItem("movements", "Movimientos", Icons.Default.AccountBalance),
    NavItem("rates", "Tasas", Icons.AutoMirrored.Filled.TrendingUp),
    NavItem("liquidations", "Liquidaciones", Icons.Default.Payments),
    NavItem("caja", "Caja", Icons.Default.Savings),
    NavItem("more", "Más", Icons.Default.Menu),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuCambioApp(container: com.tucambio.app.di.AppContainer, initialDeepLink: Uri? = null) {
    MaterialTheme {
        val vm = appViewModel()
        val profile by vm.profile.collectAsState()
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()

        LaunchedEffect(vm) {
            vm.message.collect { scope.launch { snackbarHostState.showSnackbar(it) } }
        }

        if (profile == null) {
            ProfileSelectScreen(vm = vm)
            return@MaterialTheme
        }

        val navController = rememberNavController()
        LaunchedEffect(initialDeepLink) {
            val uri = initialDeepLink
            val operationId = uri?.takeIf { it.scheme == "tucambio" && it.host == "operation" }
                ?.lastPathSegment
            if (!operationId.isNullOrBlank()) {
                navController.navigate("operation/${operationId}") { launchSingleTop = true }
            }
        }
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    val backStack by navController.currentBackStackEntryAsState()
                    val currentRoute = backStack?.destination?.route
                    navItems.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route ||
                                (item.route == "more" && currentRoute in MORE_ROUTES),
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                        )
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = "home",
                modifier = Modifier.padding(padding),
            ) {
                composable("home") { HomeScreen(vm) }
                composable("operations") { OperationsScreen(vm, onOpen = { navController.navigate("operation/$it") }, onCreate = { navController.navigate("operation/new") }) }
                composable("operation/new") { OperationCreateScreen(vm, onDone = { navController.popBackStack() }) }
                composable(
                    "operation/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    deepLinks = listOf(navDeepLink { uriPattern = "tucambio://operation/{id}" }),
                ) { entry ->
                    OperationDetailScreen(vm, entry.arguments?.getString("id") ?: "")
                }
                composable("movements") { MovementsScreen(vm, onOpen = { navController.navigate("movement/$it") }, onCreate = { navController.navigate("movement/new") }) }
                composable("movement/new") { RegisterMovementScreen(vm, onDone = { navController.popBackStack() }) }
                composable(
                    "movement/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry ->
                    MovementDetailScreen(vm, entry.arguments?.getString("id") ?: "", onOpenOperation = { navController.navigate("operation/$it") })
                }
                composable("rates") { RatesScreen(vm) }
                composable("liquidations") { LiquidationsScreen(vm) }
                composable("caja") { CajaScreen(vm) }
                composable("more") { MoreScreen(vm, onNavigate = { navController.navigate(it) }) }
                composable("admin") { AdminScreen(vm) }
                composable("incidences") { IncidencesScreen(vm) }
                composable("reports") { ReportsScreen(vm) }
                composable("notifications") { NotificationsScreen(vm) }
                composable("evidences") { EvidencesScreen(vm) }
                composable("myDestinations") { MyDestinationsScreen(vm) }
            }
        }
    }
}

private val MORE_ROUTES = setOf("more", "admin", "incidences", "reports", "notifications", "evidences", "myDestinations")
