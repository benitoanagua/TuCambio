package com.tucambio.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.*
import com.tucambio.app.ui.components.*
import com.tucambio.app.ui.layout.*
import com.tucambio.app.ui.theme.*

// ── Selección de perfil con PIN local (G-IDP-01; libre solo en debug) ──

@Composable
fun ProfileSelectScreen(vm: AppViewModel) {
    val profiles by vm.profilesFlow.collectAsStateWithLifecycle()
    var pinTarget by remember { mutableStateOf<UserProfile?>(null) }
    var pin by remember { mutableStateOf("") }
    val active = profiles.filter { it.active }

    Box(
        Modifier.fillMaxSize().padding(TcScreenMargin()),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = TcSpacing.FormMaxWidth).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
        ) {
            Text("TuCambio", style = TcType.Heading05, color = TcColor.TextPrimary)
            Text(
                "Inicia sesión con tu perfil local",
                style = TcType.Body01,
                color = TcColor.TextSecondary,
            )
            active.forEach { p ->
                TcCard(
                    onClick = { pin = ""; pinTarget = p },
                    modifier = Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space02),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                        Text(p.displayName, style = TcType.Heading02, color = TcColor.TextPrimary)
                        Text(
                            "${p.role.label} — ${p.capabilities.joinToString { it.label }}",
                            style = TcType.Body01,
                            color = TcColor.TextSecondary,
                        )
                    }
                }
            }
        }
    }

    pinTarget?.let { p ->
        // Diálogo con campo de texto: TcConfirmationDialog no admite
        // contenido libre; se mantiene AlertDialog con tokens Tc*.
        AlertDialog(
            onDismissRequest = { pinTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = {
                Text("Entrar como ${p.displayName}", style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                        label = "PIN local",
                        singleLine = true,
                    )
                    if (com.tucambio.app.BuildConfig.DEBUG) {
                        Text(
                            "Debug: puedes dejar el PIN vacío para seleccionar libremente.",
                            style = TcTypography.LabelSmall,
                            color = TcColor.TextSecondary,
                        )
                    }
                }
            },
            confirmButton = {
                TcPrimaryButton(onClick = {
                    vm.selectProfile(p, pin.ifBlank { null })
                    pinTarget = null
                }) { Text("Entrar") }
            },
            dismissButton = {
                TcTextButton(onClick = { pinTarget = null }) { Text("Cancelar") }
            },
        )
    }
}

// ── Home ─────────────────────────────────────────────────────────────

@Composable
fun HomeScreen(vm: AppViewModel) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val operations by vm.operations.collectAsStateWithLifecycle()
    val movements by vm.movements.collectAsStateWithLifecycle()
    val incidences by vm.incidences.collectAsStateWithLifecycle()
    val notifications by vm.notificationsFlow.collectAsStateWithLifecycle()
    var balances by remember { mutableStateOf<Map<String, java.math.BigDecimal>>(emptyMap()) }
    LaunchedEffect(Unit) { balances = vm.balances() }

    val me = profile ?: return
    val myOps = if (me.role == Role.SOCIO) operations.filter { it.ownerId == me.id } else operations
    val pendingOps = myOps.count { it.status == OperationStatus.PENDIENTE || it.status == OperationStatus.EN_VERIFICACION }
    val openInc = incidences.count { it.status == IncidenceStatus.ABIERTA || it.status == IncidenceStatus.EN_REVISION }
    val unassoc = movements.count { it.operationId == null && it.status != MovementStatus.NO_CONFIRMADO }
    val declaredMovs = movements.count { it.status == MovementStatus.DECLARADO }
    val finalizadas = myOps.count { it.status == OperationStatus.FINALIZADA }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Hola, ${me.displayName}", style = TcType.Heading03, color = TcColor.TextPrimary)
                    Text(me.role.label, style = TcType.Body01, color = TcColor.TextSecondary)
                }
                IconButton(onClick = { vm.logout() }) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Cerrar sesión local")
                }
            }
        }
        item {
            TcSection(title = "Saldos de caja (movimientos confirmados)") {
                TcCard {
                    if (balances.isEmpty()) {
                        Text("Sin movimientos confirmados", style = TcType.Body01, color = TcColor.TextSecondary)
                    }
                    balances.forEach { (code, value) ->
                        TcKvRow(code, value.stripTrailingZeros().toPlainString())
                    }
                }
            }
        }
        item {
            TcSection(title = "Operación") {
                TcCard {
                    TcKvRow("Pendientes / en verificación", pendingOps.toString())
                    TcKvRow("Incidencias abiertas", openInc.toString())
                    TcKvRow("Movimientos sin asociar", unassoc.toString())
                    TcKvRow("Notificaciones", notifications.count { !it.read }.toString())
                }
            }
        }
        // Dashboard por rol (G-REP-02): cada rol ve lo que le compete.
        item {
            TcSection(title = "Panel ${me.role.label}") {
                TcCard {
                    when (me.role) {
                        Role.SOCIO -> {
                            TcKvRow("Mis operaciones pendientes", pendingOps.toString())
                            TcKvRow("Mis operaciones finalizadas", finalizadas.toString())
                        }
                        Role.OPERACIONES -> {
                            TcKvRow("Ops por verificar", pendingOps.toString())
                            TcKvRow("Movimientos declarados", declaredMovs.toString())
                            TcKvRow("Movimientos sin asociar", unassoc.toString())
                        }
                        Role.TASAS -> {
                            TcKvRow("Tasas vigentes", "ver pestaña Tasas")
                            TcKvRow("Operaciones en curso", pendingOps.toString())
                        }
                        Role.ADMIN -> {
                            TcKvRow("Incidencias abiertas", openInc.toString())
                            TcKvRow("Movimientos sin asociar", unassoc.toString())
                            TcKvRow("Notificaciones", notifications.count { !it.read }.toString())
                        }
                    }
                }
            }
        }
        if (me.can(Capability.VERIFICAR) || me.can(Capability.OPERAR)) {
            item {
                TcSection(title = "Acceso rápido") {
                    TcCard {
                        Text(
                            "Operaciones, movimientos, tasas, liquidaciones y caja están en la barra inferior.",
                            style = TcType.Body01,
                            color = TcColor.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

// ── Más ──────────────────────────────────────────────────────────────

@Composable
fun MoreScreen(vm: AppViewModel, onNavigate: (String) -> Unit) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    var showRemoteLink by remember { mutableStateOf(false) }
    var remoteEmail by remember { mutableStateOf("") }
    var remotePassword by remember { mutableStateOf("") }
    var linkedRemoteId by remember { mutableStateOf<String?>(null) }
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    LaunchedEffect(me.id) { linkedRemoteId = vm.remoteIdentityForCurrentProfile() }
    val items = NavGraph.visibleMoreRoutes(me)
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03),
    ) {
        item {
            TcSection(title = "Identidad y acceso") {
                TcCard {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                        Text("PIN local: acceso disponible sin conexión.", style = TcType.Body01, color = TcColor.TextSecondary)
                        if (linkedRemoteId != null) {
                            Text("Identidad Supabase vinculada", style = TcType.Body01, color = TcColor.TextPrimary)
                            Text(linkedRemoteId!!, style = TcType.Label01, color = TcColor.TextSecondary)
                        } else if (vm.container.authPort.remoteAuthAvailable) {
                            Text(
                                "La cuenta remota no reemplaza el PIN local ni concede permisos de tenant.",
                                style = TcType.Body01,
                                color = TcColor.TextSecondary,
                            )
                            TcSecondaryButton(onClick = { showRemoteLink = true }) {
                                Text("Vincular cuenta Supabase")
                            }
                        } else {
                            Text(
                                "Supabase Auth no está configurado en esta compilación. El acceso local sigue disponible.",
                                style = TcType.Body01,
                                color = TcColor.TextSecondary,
                            )
                        }
                    }
                }
            }
        }
        item {
            TcSection(title = "Apariencia") {
                TcCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        ThemeMode.entries.forEach { mode ->
                            TcFilterChip(
                                selected = themeMode == mode,
                                onClick = { vm.setThemeMode(mode) },
                                label = when (mode) {
                                    ThemeMode.LIGHT -> "Claro"
                                    ThemeMode.DARK -> "Oscuro"
                                    ThemeMode.SYSTEM -> "Sistema"
                                },
                            )
                        }
                    }
                }
            }
        }
        items(items) { route ->
            TcCard(onClick = { onNavigate(route) }, modifier = Modifier.fillMaxWidth()) {
                Text(NavGraph.labels.getValue(route), style = TcType.Heading02, color = TcColor.TextPrimary)
            }
        }
    }
    if (showRemoteLink) {
        // Diálogo con campos de texto: mismo criterio que el diálogo de PIN.
        AlertDialog(
            onDismissRequest = { showRemoteLink = false; remotePassword = "" },
            containerColor = TcColor.SuperficiePrimaria,
            title = {
                Text("Vincular identidad Supabase", style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text(
                        "Inicia sesión con tu cuenta remota. Se vinculará solo el UUID autenticado al perfil local actual.",
                        style = TcType.Body01,
                        color = TcColor.TextSecondary,
                    )
                    TcTextField(value = remoteEmail, onValueChange = { remoteEmail = it }, label = "Email", singleLine = true)
                    TcTextField(
                        value = remotePassword,
                        onValueChange = { remotePassword = it },
                        label = "Contraseña Supabase",
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                }
            },
            confirmButton = {
                TcPrimaryButton(
                    onClick = {
                        vm.linkRemoteAccount(remoteEmail, remotePassword) { linkedRemoteId = it }
                        remotePassword = ""
                        showRemoteLink = false
                    },
                    enabled = remoteEmail.isNotBlank() && remotePassword.isNotBlank(),
                ) { Text("Vincular") }
            },
            dismissButton = {
                TcTextButton(onClick = { showRemoteLink = false; remotePassword = "" }) { Text("Cancelar") }
            },
        )
    }
}

// ── Notificaciones ───────────────────────────────────────────────────

@Composable
fun NotificationsScreen(vm: AppViewModel) {
    val items by vm.notificationsFlow.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        contentPadding = PaddingValues(vertical = TcSpacing.Space06),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Notificaciones", style = TcType.Heading03, color = TcColor.TextPrimary)
                TcTextButton(onClick = {
                    vm.run { vm.notificationsRepo.markAllRead() }
                }) { Text("Marcar leídas") }
            }
        }
        items(items) { n ->
            TcCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                    Text(n.title, style = TcType.Heading02, color = TcColor.TextPrimary)
                    Text(n.body, style = TcType.Body01, color = TcColor.TextSecondary)
                    Text(formatInstant(n.createdAt), style = TcType.Label01, color = TcColor.TextSecondary)
                    if (!n.read) {
                        TcTextButton(onClick = { vm.run { vm.notificationsRepo.markRead(n.id) } }) {
                            Text("Marcar leída")
                        }
                    }
                }
            }
        }
    }
}
