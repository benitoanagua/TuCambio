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
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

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
            Text(stringResource(R.string.app_name), style = TcType.Heading05, color = TcColor.TextPrimary)
            Text(
                stringResource(R.string.inicia_sesion_con_tu_perfil_local),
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
                        label = stringResource(R.string.pin_local),
                        singleLine = true,
                    )
                    if (com.tucambio.app.BuildConfig.DEBUG) {
                        Text(
                            stringResource(R.string.debug_puedes_dejar_el_pin_vacio_para_seleccionar),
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
                }) { Text(stringResource(R.string.entrar)) }
            },
            dismissButton = {
                TcTextButton(onClick = { pinTarget = null }) { Text(stringResource(R.string.cancelar)) }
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
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = stringResource(R.string.cerrar_sesion_local))
                }
            }
        }
        item {
            TcSection(title = stringResource(R.string.saldos_de_caja_movimientos_confirmados)) {
                TcCard {
                    if (balances.isEmpty()) {
                        Text(stringResource(R.string.sin_movimientos_confirmados), style = TcType.Body01, color = TcColor.TextSecondary)
                    }
                    balances.forEach { (code, value) ->
                        TcKvRow(code, value.stripTrailingZeros().toPlainString())
                    }
                }
            }
        }
        item {
            TcSection(title = stringResource(R.string.operacion)) {
                TcCard {
                    TcKvRow("Pendientes / en verificación", pendingOps.toString())
                    TcKvRow(stringResource(R.string.incidencias_abiertas), openInc.toString())
                    TcKvRow(stringResource(R.string.movimientos_sin_asociar), unassoc.toString())
                    TcKvRow(stringResource(R.string.notificaciones), notifications.count { !it.read }.toString())
                }
            }
        }
        // Dashboard por rol (G-REP-02): cada rol ve lo que le compete.
        item {
            TcSection(title = "Panel ${me.role.label}") {
                TcCard {
                    when (me.role) {
                        Role.SOCIO -> {
                            TcKvRow(stringResource(R.string.mis_operaciones_pendientes), pendingOps.toString())
                            TcKvRow(stringResource(R.string.mis_operaciones_finalizadas), finalizadas.toString())
                        }
                        Role.OPERACIONES -> {
                            TcKvRow(stringResource(R.string.ops_por_verificar), pendingOps.toString())
                            TcKvRow(stringResource(R.string.movimientos_declarados), declaredMovs.toString())
                            TcKvRow(stringResource(R.string.movimientos_sin_asociar), unassoc.toString())
                        }
                        Role.TASAS -> {
                            TcKvRow(stringResource(R.string.tasas_vigentes), stringResource(R.string.ver_pestana_tasas))
                            TcKvRow(stringResource(R.string.operaciones_en_curso), pendingOps.toString())
                        }
                        Role.ADMIN -> {
                            TcKvRow(stringResource(R.string.incidencias_abiertas), openInc.toString())
                            TcKvRow(stringResource(R.string.movimientos_sin_asociar), unassoc.toString())
                            TcKvRow(stringResource(R.string.notificaciones), notifications.count { !it.read }.toString())
                        }
                    }
                }
            }
        }
        if (me.can(Capability.VERIFICAR) || me.can(Capability.OPERAR)) {
            item {
                TcSection(title = stringResource(R.string.acceso_rapido)) {
                    TcCard {
                        Text(
                            stringResource(R.string.operaciones_movimientos_tasas_liquidaciones_y_ca),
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
            TcSection(title = stringResource(R.string.identidad_y_acceso)) {
                TcCard {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                        Text(stringResource(R.string.pin_local_acceso_disponible_sin_conexion), style = TcType.Body01, color = TcColor.TextSecondary)
                        if (linkedRemoteId != null) {
                            Text(stringResource(R.string.identidad_supabase_vinculada), style = TcType.Body01, color = TcColor.TextPrimary)
                            Text(linkedRemoteId!!, style = TcType.Label01, color = TcColor.TextSecondary)
                        } else if (vm.container.authPort.remoteAuthAvailable) {
                            Text(
                                stringResource(R.string.la_cuenta_remota_no_reemplaza_el_pin_local_ni_co),
                                style = TcType.Body01,
                                color = TcColor.TextSecondary,
                            )
                            TcSecondaryButton(onClick = { showRemoteLink = true }) {
                                Text(stringResource(R.string.vincular_cuenta_supabase))
                            }
                        } else {
                            Text(
                                stringResource(R.string.supabase_auth_no_esta_configurado_en_esta_compil),
                                style = TcType.Body01,
                                color = TcColor.TextSecondary,
                            )
                        }
                    }
                }
            }
        }
        item {
            TcSection(title = stringResource(R.string.apariencia)) {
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
                Text(stringResource(NavGraph.labels.getValue(route)), style = TcType.Heading02, color = TcColor.TextPrimary)
            }
        }
    }
    if (showRemoteLink) {
        // Diálogo con campos de texto: mismo criterio que el diálogo de PIN.
        AlertDialog(
            onDismissRequest = { showRemoteLink = false; remotePassword = "" },
            containerColor = TcColor.SuperficiePrimaria,
            title = {
                Text(stringResource(R.string.vincular_identidad_supabase), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text(
                        stringResource(R.string.inicia_sesion_con_tu_cuenta_remota_se_vinculara),
                        style = TcType.Body01,
                        color = TcColor.TextSecondary,
                    )
                    TcTextField(value = remoteEmail, onValueChange = { remoteEmail = it }, label = stringResource(R.string.email), singleLine = true)
                    TcTextField(
                        value = remotePassword,
                        onValueChange = { remotePassword = it },
                        label = stringResource(R.string.contrasena_supabase),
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
                ) { Text(stringResource(R.string.vincular)) }
            },
            dismissButton = {
                TcTextButton(onClick = { showRemoteLink = false; remotePassword = "" }) { Text(stringResource(R.string.cancelar)) }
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
                Text(stringResource(R.string.notificaciones), style = TcType.Heading03, color = TcColor.TextPrimary)
                TcTextButton(onClick = {
                    vm.run { vm.notificationsRepo.markAllRead() }
                }) { Text(stringResource(R.string.marcar_leidas)) }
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
                            Text(stringResource(R.string.marcar_leida))
                        }
                    }
                }
            }
        }
    }
}

