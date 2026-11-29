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
import kotlinx.coroutines.launch

// ── Selección de perfil local (herramienta de desarrollo, NO auth) ──

@Composable
fun ProfileSelectScreen(vm: AppViewModel) {
    var profiles by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    LaunchedEffect(Unit) { profiles = vm.profilesRepo.profiles() }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("TuCambio", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Selector de perfil local (desarrollo/pruebas)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        profiles.forEach { p ->
            Card(
                onClick = { vm.selectProfile(p) },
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
    val pendingOps = operations.count { it.status == OperationStatus.PENDIENTE || it.status == OperationStatus.EN_VERIFICACION }
    val openInc = incidences.count { it.status == IncidenceStatus.ABIERTA || it.status == IncidenceStatus.EN_REVISION }
    val unassoc = movements.count { it.operationId == null && it.status != MovementStatus.NO_CONFIRMADO }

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
    val items = buildList {
        add("notifications" to "Notificaciones")
        add("incidences" to "Incidencias")
        add("reports" to "Reportes e historial")
        add("evidences" to "Evidencias")
        if (me.can(Capability.OPERAR)) {
            add("myDestinations" to "Mis destinos de pago")
        }
        if (me.can(Capability.ADMINISTRAR)) {
            add("admin" to "Administración")
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items) { (route, label) ->
            Card(onClick = { onNavigate(route) }, modifier = Modifier.fillMaxWidth()) {
                Text(label, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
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
