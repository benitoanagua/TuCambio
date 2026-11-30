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
import com.tucambio.app.ui.theme.TcTheme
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
fun TuCambioApp(container: com.tucambio.app.di.AppContainer,
                initialDeepLink: Uri? = null,
                sharedImage: SharedImage? = null) {
    val vm = appViewModel()
    val themeMode by vm.themeMode.collectAsState()
    TcTheme(themeMode = themeMode) {
        val profile by vm.profile.collectAsState()
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()

        LaunchedEffect(vm) {
            vm.message.collect { scope.launch { snackbarHostState.showSnackbar(it) } }
        }

        if (profile == null) {
            ProfileSelectScreen(vm = vm)
            return@TcTheme
        }

        // G-EVI-02: imagen compartida → bandeja de evidencias.
        LaunchedEffect(sharedImage) {
            sharedImage?.let { vm.offerSharedImage(it) }
        }
        val navController = rememberNavController()
        LaunchedEffect(vm) {
            vm.sharedImage.collect {
                if (it != null) {
                    navController.navigate("evidences") { launchSingleTop = true }
                }
            }
        }
        LaunchedEffect(initialDeepLink) {
            DeepLinks.operationId(initialDeepLink)?.let { operationId ->
                navController.navigate("operation/$operationId") { launchSingleTop = true }
            }
        }
        // G-AUX-01: permiso de notificaciones del sistema (Android 13+).
        val context = androidx.compose.ui.platform.LocalContext.current
        val notifPermission = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
        ) { }
        LaunchedEffect(Unit) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.POST_NOTIFICATIONS,
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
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
                composable("sync") { SyncStatusScreen(vm) }
            }
        }
    }
}

private val MORE_ROUTES = setOf("more", "admin", "incidences", "reports", "notifications", "evidences", "myDestinations", "sync")
