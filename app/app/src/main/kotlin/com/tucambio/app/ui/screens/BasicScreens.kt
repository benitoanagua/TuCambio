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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.*
import com.tucambio.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch

// ── Selección de perfil con PIN local (G-IDP-01; libre solo en debug) ──

@Composable
fun ProfileSelectScreen(vm: AppViewModel) {
    val profiles by vm.profilesFlow.collectAsStateWithLifecycle()
    var pinTarget by remember { mutableStateOf<UserProfile?>(null) }
    var pin by remember { mutableStateOf("") }
    val active = profiles.filter { it.active }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("TuCambio", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Inicia sesión con tu perfil local",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        active.forEach { p ->
            Card(
                onClick = { pin = ""; pinTarget = p },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(p.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${p.role.label} — ${p.capabilities.joinToString { it.label }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    pinTarget?.let { p ->
        AlertDialog(
            onDismissRequest = { pinTarget = null },
            title = { Text("Entrar como ${p.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                        label = { Text("PIN local") },
                        singleLine = true,
                    )
                    if (com.tucambio.app.BuildConfig.DEBUG) {
                        Text("Debug: puedes dejar el PIN vacío para seleccionar libremente.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.selectProfile(p, pin.ifBlank { null })
                    pinTarget = null
                }) { Text("Entrar") }
            },
            dismissButton = { TextButton(onClick = { pinTarget = null }) { Text("Cancelar") } },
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
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Hola, ${me.displayName}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(me.role.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { vm.logout() }) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Cerrar sesión local")
                }
            }
        }
        item {
            SectionCard("Saldos de caja (movimientos confirmados)") {
                if (balances.isEmpty()) Text("Sin movimientos confirmados")
                balances.forEach { (code, value) ->
                    KvRow(code, value.stripTrailingZeros().toPlainString())
                }
            }
        }
        item {
            SectionCard("Operación") {
                KvRow("Pendientes / en verificación", pendingOps.toString())
                KvRow("Incidencias abiertas", openInc.toString())
                KvRow("Movimientos sin asociar", unassoc.toString())
                KvRow("Notificaciones", notifications.count { !it.read }.toString())
            }
        }
        // Dashboard por rol (G-REP-02): cada rol ve lo que le compete.
        item {
            SectionCard("Panel ${me.role.label}") {
                when (me.role) {
                    Role.SOCIO -> {
                        KvRow("Mis operaciones pendientes", pendingOps.toString())
                        KvRow("Mis operaciones finalizadas", finalizadas.toString())
                    }
                    Role.OPERACIONES -> {
                        KvRow("Ops por verificar", pendingOps.toString())
                        KvRow("Movimientos declarados", declaredMovs.toString())
                        KvRow("Movimientos sin asociar", unassoc.toString())
                    }
                    Role.TASAS -> {
                        KvRow("Tasas vigentes", "ver pestaña Tasas")
                        KvRow("Operaciones en curso", pendingOps.toString())
                    }
                    Role.ADMIN -> {
                        KvRow("Incidencias abiertas", openInc.toString())
                        KvRow("Movimientos sin asociar", unassoc.toString())
                        KvRow("Notificaciones", notifications.count { !it.read }.toString())
                    }
                }
            }
        }
        if (me.can(Capability.VERIFICAR) || me.can(Capability.OPERAR)) {
            item {
                SectionCard("Acceso rápido") {
                    Text("Operaciones, movimientos, tasas, liquidaciones y caja están en la barra inferior.",
                        style = MaterialTheme.typography.bodySmall)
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
    val items = buildList {
        add("notifications" to "Notificaciones")
        add("incidences" to "Incidencias")
        add("reports" to "Reportes e historial")
        add("evidences" to "Evidencias")
        if (me.can(Capability.VER_SINCRONIZACION)) {
            add("sync" to "Sincronización")
        }
        if (me.can(Capability.OPERAR)) {
            add("myDestinations" to "Mis destinos de pago")
        }
        if (me.can(Capability.ADMINISTRAR)) {
            add("admin" to "Administración")
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            SectionCard("Identidad y acceso") {
                Text("PIN local: acceso disponible sin conexión.", style = MaterialTheme.typography.bodySmall)
                if (linkedRemoteId != null) {
                    Text("Identidad Supabase vinculada", style = MaterialTheme.typography.bodyMedium)
                    Text(linkedRemoteId!!, style = MaterialTheme.typography.labelSmall)
                } else if (vm.container.authPort.remoteAuthAvailable) {
                    Text("La cuenta remota no reemplaza el PIN local ni concede permisos de tenant.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { showRemoteLink = true }) { Text("Vincular cuenta Supabase") }
                } else {
                    Text("Supabase Auth no está configurado en esta compilación. El acceso local sigue disponible.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            SectionCard("Apariencia") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { vm.setThemeMode(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        ThemeMode.LIGHT -> "Claro"
                                        ThemeMode.DARK -> "Oscuro"
                                        ThemeMode.SYSTEM -> "Sistema"
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }
        items(items) { (route, label) ->
            Card(onClick = { onNavigate(route) }, modifier = Modifier.fillMaxWidth()) {
                Text(label, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    if (showRemoteLink) {
        AlertDialog(
            onDismissRequest = { showRemoteLink = false; remotePassword = "" },
            title = { Text("Vincular identidad Supabase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Inicia sesión con tu cuenta remota. Se vinculará solo el UUID autenticado al perfil local actual.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = remoteEmail, onValueChange = { remoteEmail = it }, label = { Text("Email") }, singleLine = true)
                    OutlinedTextField(value = remotePassword, onValueChange = { remotePassword = it }, label = { Text("Contraseña Supabase") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.linkRemoteAccount(remoteEmail, remotePassword) { linkedRemoteId = it }
                    remotePassword = ""
                    showRemoteLink = false
                }, enabled = remoteEmail.isNotBlank() && remotePassword.isNotBlank()) { Text("Vincular") }
            },
            dismissButton = { TextButton(onClick = { showRemoteLink = false; remotePassword = "" }) { Text("Cancelar") } },
        )
    }
}

// ── Notificaciones ───────────────────────────────────────────────────

@Composable
fun NotificationsScreen(vm: AppViewModel) {
    val items by vm.notificationsFlow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Notificaciones", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = {
                    vm.run { vm.notificationsRepo.markAllRead() }
                }) { Text("Marcar leídas") }
            }
        }
        items(items) { n ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(n.title, fontWeight = FontWeight.SemiBold)
                    Text(n.body, style = MaterialTheme.typography.bodySmall)
                    Text(formatInstant(n.createdAt), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!n.read) {
                        TextButton(onClick = { vm.run { vm.notificationsRepo.markRead(n.id) } }) {
                            Text("Marcar leída")
                        }
                    }
                }
            }
        }
    }
}
