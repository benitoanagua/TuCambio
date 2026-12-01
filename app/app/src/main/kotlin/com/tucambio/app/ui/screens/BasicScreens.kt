package com.tucambio.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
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

// ── Selección de perfil con PIN local (libre solo en debug) ──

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
            Modifier
                .widthIn(max = TcSpacing.FormMaxWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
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
                        Text(p.role.label, style = TcType.Body01, color = TcColor.TextSecondary)
                        // Capacidades como chips cortos en vez de una línea
                        // larga de texto.
                        Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.XS)) {
                            p.capabilities.take(4).forEach { cap ->
                                Box(
                                    Modifier.border(
                                        BorderStroke(TcBorders.BorderThin, TcColor.BorderSubtle),
                                        TcShapes.Tag,
                                    ).padding(horizontal = TcSpacing.SM, vertical = TcSpacing.XXS),
                                ) {
                                    Text(cap.label, style = TcTypography.LabelSmall,
                                        color = TcColor.TextSecondary, maxLines = 1)
                                }
                            }
                            if (p.capabilities.size > 4) {
                                Text("+${p.capabilities.size - 4}", style = TcTypography.LabelSmall,
                                    color = TcColor.TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }

    pinTarget?.let { p ->
        // Diálogo con campo de texto: se mantiene AlertDialog con tokens Tc*.
        TcAlertDialog(
            onDismissRequest = { pinTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = {
                Text(stringResource(R.string.entrar_como, p.displayName), style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary)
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
// La Home por rol vive en HomeScreens.kt.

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
    val allItems = NavGraph.visibleMoreRoutes(me)
    // ADR-045: las entradas de gestión cuelgan de su propia sección.
    val gestionItems = NavGraph.visibleGestionRoutes(me)
    val otherItems = allItems - gestionItems.toSet()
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
                    TcContentSwitcher(
                        options = ThemeMode.entries.map { mode ->
                            TcSwitcherOption(
                                value = mode,
                                label = when (mode) {
                                    ThemeMode.LIGHT -> stringResource(R.string.claro)
                                    ThemeMode.DARK -> stringResource(R.string.oscuro)
                                    ThemeMode.SYSTEM -> stringResource(R.string.sistema)
                                },
                            )
                        },
                        selected = themeMode,
                        onSelect = { vm.setThemeMode(it) },
                    )
                }
            }
        }
        if (gestionItems.isNotEmpty()) {
            item {
                TcSection(title = stringResource(R.string.gestion)) {
                    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        gestionItems.forEach { route ->
                            TcCard(onClick = { onNavigate(route) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(NavGraph.labels.getValue(route)), style = TcType.Heading02, color = TcColor.TextPrimary)
                            }
                        }
                    }
                }
            }
        }
        items(otherItems) { route ->
            TcCard(onClick = { onNavigate(route) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(NavGraph.labels.getValue(route)), style = TcType.Heading02, color = TcColor.TextPrimary)
            }
        }
    }
    if (showRemoteLink) {
        // Diálogo con campos de texto: mismo criterio que el diálogo de PIN.
        TcAlertDialog(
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

    // ADR-041: la credencial recién vinculada es inicial; el cambio de
    // contraseña es obligatorio y el diálogo no se puede descartar.
    if (me.passwordChangeRequired && vm.container.authPort.remoteAuthAvailable) {
        var newPass by remember { mutableStateOf("") }
        var confirmPass by remember { mutableStateOf("") }
        TcAlertDialog(
            onDismissRequest = { },
            containerColor = TcColor.SuperficiePrimaria,
            title = {
                Text(stringResource(R.string.cambio_contrasena_obligatorio),
                    style = TcTypography.HeadlineMedium, color = TcColor.TextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text(stringResource(R.string.tu_cuenta_recien_vinculada_usa_una_contrasena_inicial_deb),
                        style = TcType.Body01, color = TcColor.TextSecondary)
                    TcTextField(value = newPass, onValueChange = { newPass = it },
                        label = stringResource(R.string.nueva_contrasena), singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                    TcTextField(value = confirmPass, onValueChange = { confirmPass = it },
                        label = stringResource(R.string.repetir_contrasena), singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TcPrimaryButton(
                    onClick = {
                        vm.changeRemotePassword(newPass, confirmPass) {
                            newPass = ""; confirmPass = ""
                        }
                    },
                    enabled = newPass.length >= 8 && newPass == confirmPass,
                ) { Text(stringResource(R.string.cambiar_contrasena)) }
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
            // El título de la pantalla ya lo muestra la barra superior;
            // aquí queda la acción "marcar leídas".
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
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

