package com.tucambio.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.tucambio.app.R
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.ui.components.TcBottomNav
import com.tucambio.app.ui.components.TcBottomNavItem
import com.tucambio.app.ui.components.TcTopBar
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcIcons
import com.tucambio.app.ui.theme.TcTheme
import com.tucambio.app.ui.screens.*
import kotlinx.coroutines.launch

private data class NavItem(
    @param:androidx.annotation.StringRes val label: Int,
    val route: String,
    val icon: ImageVector,
)

private val navIcons = mapOf(
    "home" to TcIcons.Home,
    "operations" to TcIcons.ArrowsHorizontal,
    "movements" to TcIcons.Finance,
    "caja" to TcIcons.Wallet,
    "more" to TcIcons.Menu,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuCambioApp(container: com.tucambio.app.di.AppContainer,
                initialDeepLink: Uri? = null,
                sharedImage: SharedImage? = null,
                viewModel: AppViewModel? = null) {
    val vm = viewModel ?: appViewModel()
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
        val me = profile ?: return@TcTheme

        // imagen compartida → bandeja de evidencias.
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
        // permiso de notificaciones del sistema (Android 13+).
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
        // (UX.md §4) La barra inferior solo muestra destinos que el
        // perfil puede ver; «Más» siempre está disponible.
        val navItems = NavGraph.visibleBottomBar(me).map { route ->
            NavItem(NavGraph.labels.getValue(route), route, navIcons.getValue(route))
        }
        // top bar global con título de ruta, badge de rol y
        // campana con contador de no leídas.
        val notifications by vm.notificationsFlow.collectAsStateWithLifecycle()
        val unreadNotifications = notifications.count { !it.read }
        // ADR-045: insignia de «Más» cuando sus entradas tienen pendientes
        // (notificaciones sin leer o incidencias abiertas/en revisión).
        val incidences by vm.incidences.collectAsStateWithLifecycle()
        val pendingIncidences = incidences.count {
            it.status == com.tucambio.app.domain.model.IncidenceStatus.ABIERTA ||
                it.status == com.tucambio.app.domain.model.IncidenceStatus.EN_REVISION
        }
        val moreBadge = unreadNotifications > 0 || pendingIncidences > 0
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route
                val titleRes = when (currentRoute) {
                    "operation/new" -> R.string.nueva_operacion
                    "operation/{id}" -> R.string.operacion
                    "movement/new" -> R.string.registrar_movimiento
                    "movement/{id}" -> R.string.movimiento
                    else -> currentRoute?.let { NavGraph.labels[it] } ?: R.string.inicio
                }
                // Botón atrás solo cuando hay destino previo en el back-stack
                // (detalles y formularios); las rutas raíz no lo muestran.
                val canGoBack = navController.previousBackStackEntry != null
                TcTopBar(
                    title = stringResource(titleRes),
                    roleLabel = me.role.label,
                    unreadNotifications = unreadNotifications,
                    onNotifications = { navController.navigate("notifications") { launchSingleTop = true } },
                    navigationIcon = if (canGoBack) {
                        {
                            IconButton(onClick = { navController.popBackStack() }) {
                                Icon(
                                    TcIcons.ChevronLeft,
                                    contentDescription = stringResource(R.string.volver),
                                    tint = TcColor.TextPrimary,
                                    modifier = Modifier.size(TcIcons.Lg),
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
            },
            bottomBar = {
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route
                val selectedRoute = when {
                    currentRoute == "more" || currentRoute in MORE_ROUTES -> "more"
                    currentRoute != null -> currentRoute
                    else -> "home"
                }
                TcBottomNav(
                    items = navItems.map {
                        TcBottomNavItem(
                            label = stringResource(it.label),
                            route = it.route,
                            icon = it.icon,
                            badge = it.route == NavGraph.MORE && moreBadge,
                        )
                    },
                    selectedRoute = selectedRoute,
                    onSelect = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = "home",
                modifier = Modifier.padding(padding),
            ) {
                composable("home") { HomeScreen(vm, onNavigate = { navController.navigate(it) }, onOpenOperation = { navController.navigate("operation/$it") }) }
                composable("operations") { GuardedDestination("operations", me, navController) { OperationsScreen(vm, onOpen = { navController.navigate("operation/$it") }, onCreate = { navController.navigate("operation/new") }) } }
                composable("operation/new") { GuardedDestination("operation/new", me, navController) { OperationCreateScreen(vm, onDone = { navController.popBackStack() }) } }
                composable(
                    "operation/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    deepLinks = listOf(navDeepLink { uriPattern = "tucambio://operation/{id}" }),
                ) { entry ->
                    GuardedDestination("operation/{id}", me, navController) {
                        OperationDetailScreen(vm, entry.arguments?.getString("id") ?: "",
                            onNavigate = { navController.navigate(it) { launchSingleTop = true } })
                    }
                }
                composable("movements") { GuardedDestination("movements", me, navController) { MovementsScreen(vm, onOpen = { navController.navigate("movement/$it") }, onCreate = { navController.navigate("movement/new") }) } }
                composable("movement/new") { GuardedDestination("movement/new", me, navController) { RegisterMovementScreen(vm, onDone = { navController.popBackStack() }) } }
                composable(
                    "movement/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry ->
                    GuardedDestination("movement/{id}", me, navController) {
                        MovementDetailScreen(vm, entry.arguments?.getString("id") ?: "", onOpenOperation = { navController.navigate("operation/$it") })
                    }
                }
                composable("rates") { GuardedDestination("rates", me, navController) { RatesScreen(vm) } }
                composable("liquidations") { GuardedDestination("liquidations", me, navController) { LiquidationsScreen(vm) } }
                composable("caja") { GuardedDestination("caja", me, navController) { CajaScreen(vm) } }
                composable("more") { MoreScreen(vm, onNavigate = { navController.navigate(it) }) }
                composable("admin") { GuardedDestination("admin", me, navController) { AdminScreen(vm) } }
                composable("incidences") { GuardedDestination("incidences", me, navController) { IncidencesScreen(vm) } }
                composable("reports") { GuardedDestination("reports", me, navController) { ReportsScreen(vm) } }
                composable("notifications") { GuardedDestination("notifications", me, navController) { NotificationsScreen(vm) } }
                composable("evidences") { GuardedDestination("evidences", me, navController) { EvidencesScreen(vm) } }
                composable("myDestinations") { GuardedDestination("myDestinations", me, navController) { MyDestinationsScreen(vm) } }
                composable("sync") { GuardedDestination("sync", me, navController) { SyncStatusScreen(vm) } }
            }
        }
    }
}

private val MORE_ROUTES = (listOf(NavGraph.MORE) + NavGraph.moreRoutes).toSet()

/**
 * Guardia de rutas: si el perfil no tiene la capacidad del
 * destino, la pantalla no se renderiza y se redirige a Home. Se evalúa al
 * componer cada destino, así que cubre deep links (`tucambio://…`),
 * restauración de back-stack y navegación programática.
 */
@Composable
private fun GuardedDestination(
    route: String,
    profile: UserProfile,
    navController: NavHostController,
    content: @Composable () -> Unit,
) {
    val redirect = NavGraph.guardRedirect(route, profile)
    if (redirect == null) {
        content()
    } else {
        LaunchedEffect(route, profile.id) {
            navController.navigate(redirect) {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                launchSingleTop = true
            }
        }
    }
}
