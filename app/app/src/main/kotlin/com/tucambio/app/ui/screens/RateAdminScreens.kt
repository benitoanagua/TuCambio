package com.tucambio.app.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.io.FileOutputStream
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.*
import com.tucambio.app.ui.components.*
import com.tucambio.app.ui.layout.*
import com.tucambio.app.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// ── Tasas ────────────────────────────────────────────────────────────

@Composable
fun RatesScreen(vm: AppViewModel) {
    val pairs by vm.pairs.collectAsStateWithLifecycle()
    val rates by vm.rates.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    var selectedPairId by remember { mutableStateOf<String?>(null) }
    var showPublish by remember { mutableStateOf(false) }

    val selectedPair = pairs.firstOrNull { it.id == selectedPairId } ?: pairs.firstOrNull()
    LaunchedEffect(selectedPair?.id) { selectedPair?.let { vm.loadRates(it.id) } }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()), verticalArrangement = Arrangement.spacedBy(TcSpacing.Space04)) {
        item { Text("Tasas", style = TcType.HeadingCompact02) }
        item {
            TcSection(title = "Par") {
                TcCard {

                pairs.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space01),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.baseCurrencyCode} → ${p.quoteCurrencyCode}", style = TcType.Body02)
                        Text(
                            if (p.enabled) "habilitado" else "deshabilitado",
                            style = TcType.Label01,
                            color = if (p.enabled) TcColor.PrimaryAction else TcColor.TextSecondary,
                        )
                        RadioButton(selected = selectedPair?.id == p.id, onClick = { selectedPairId = p.id })
                    }
                }
            
                }
            }
        }
        item {
            TcSection(title = "Historial de tasas (${rates.size})") {
                val now = System.currentTimeMillis()
                val pairLabel = selectedPair?.let { "${it.baseCurrencyCode} → ${it.quoteCurrencyCode}" } ?: ""
                rates.sortedByDescending { it.validFrom }.forEach { r ->
                    TcRateCard(rate = r, pairLabel = pairLabel, vigente = r.isValidAt(now))
                }
                if (rates.isEmpty()) Text("Sin tasas publicadas para este par", style = TcType.Label01)
            }
        }
        item {
            if (me.can(Capability.GESTIONAR_TASAS) && selectedPair?.enabled == true) {
                TcPrimaryButton(onClick = { showPublish = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Publicar nueva tasa")
                }
            }
        }
    }

    if (showPublish && selectedPair != null) {
        PublishRateDialog(vm, selectedPair, onDismiss = { showPublish = false })
    }
}

@Composable
private fun PublishRateDialog(vm: AppViewModel, pair: CurrencyPair, onDismiss: () -> Unit) {
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    var buy by remember { mutableStateOf("") }
    var sell by remember { mutableStateOf("") }
    var validFrom by remember { mutableStateOf(System.currentTimeMillis()) }
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TcColor.SuperficiePrimaria,
        title = { Text("Publicar tasa — ${pair.baseCurrencyCode}/${pair.quoteCurrencyCode}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                TcTextField(buy, { buy = it }, label = "Tasa compra (base→quote)", singleLine = true)
                TcTextField(sell, { sell = it }, label = "Tasa venta (quote→base)", singleLine = true)
                Text("Vigente desde: ${fmt.format(Date(validFrom))}", style = TcType.Label01)
                Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextButton(onClick = { validFrom -= 3_600_000L }) { Text("-1h") }
                    TcTextButton(onClick = { validFrom = System.currentTimeMillis() }) { Text("Ahora") }
                    TcTextButton(onClick = { validFrom += 3_600_000L }) { Text("+1h") }
                }
                Text("La publicación cierra la ventana abierta previa (historial inmutable).",
                    style = TcType.Label01,
                    color = TcColor.TextSecondary)
            }
        },
        confirmButton = {
            TcTextButton(
                enabled = buy.isNotBlank() && sell.isNotBlank(),
                onClick = {
                    vm.run {
                        rateUC.publishRate(me, pair.id, buy, sell, validFrom)
                        loadRates(pair.id)
                    }
                    onDismiss()
                },
            ) { Text("Publicar") }
        },
        dismissButton = { TcTextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ── Administración ───────────────────────────────────────────────────

@Composable
fun AdminScreen(vm: AppViewModel) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    if (!me.can(Capability.ADMINISTRAR)) {
        Box(Modifier.fillMaxSize().padding(TcSpacing.Space06), contentAlignment = Alignment.Center) {
            Text("Se requiere capacidad de administración")
        }
        return
    }

    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Monedas", "Pares", "Destinos", "Usuarios", "Organización", "Contrapartes", "Ajustes")

    Column(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin())) {
        Text("Administración", style = TcType.HeadingCompact02)
        Spacer(Modifier.height(TcSpacing.Space03))
        TabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
        }
        Spacer(Modifier.height(TcSpacing.Space03))
        when (tab) {
            0 -> CurrenciesAdmin(vm)
            1 -> PairsAdmin(vm)
            2 -> DestinationsAdmin(vm)
            3 -> UsersAdmin(vm)
            4 -> OrganizationAdmin(vm)
            5 -> CounterpartiesAdmin(vm)
            6 -> SettingsAdmin(vm)
        }
    }
}

// ── Usuarios (G-IDP-02) ──────────────────────────────────────────────

@Composable
private fun UsersAdmin(vm: AppViewModel) {
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    val profiles by vm.profilesFlow.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newRole by remember { mutableStateOf(Role.OPERACIONES) }
    var newPin by remember { mutableStateOf("") }
    var pinTarget by remember { mutableStateOf<UserProfile?>(null) }
    var pinValue by remember { mutableStateOf("") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item {
            TcPrimaryButton(onClick = { showCreate = true }) { Text("Nuevo usuario") }
        }
        items(profiles, key = { it.id }) { p ->
            TcCard(Modifier.fillMaxWidth()) {
                Column(Modifier) {
                    Row(Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.displayName, style = TcType.Heading01)
                            Text("${p.role.label}${if (p.id == me.id) " (tú)" else ""}",
                                style = TcType.Label01,
                                color = TcColor.TextSecondary)
                        }
                        Switch(
                            checked = p.active,
                            onCheckedChange = { vm.run { userUC.setActive(me, p.id, it) } },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        TcTextButton(onClick = { pinTarget = p; pinValue = "" }) { Text("PIN") }
                        if (p.id != me.id) {
                            TcTextButton(onClick = {
                                vm.run { userUC.deleteProfile(me, p.id) }
                            }) { Text("Eliminar") }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Nuevo usuario") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(newName, { newName = it },
                        label = "Nombre visible", singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                        Role.entries.forEach { r ->
                            TcFilterChip(selected = newRole == r, onClick = { newRole = r },
                                label = r.label)
                        }
                    }
                    TcTextField(newPin, { newPin = it.filter(Char::isDigit).take(8) },
                        label = "PIN (mín. 4)", singleLine = true)
                }
            },
            confirmButton = {
                TcTextButton(enabled = newName.isNotBlank() && newPin.length >= 4, onClick = {
                    vm.run { userUC.createProfile(me, newName, newRole, newPin) }
                    showCreate = false; newName = ""; newPin = ""
                }) { Text("Crear") }
            },
            dismissButton = { TcTextButton(onClick = { showCreate = false }) { Text("Cancelar") } },
        )
    }

    pinTarget?.let { p ->
        AlertDialog(
            onDismissRequest = { pinTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Cambiar PIN de ${p.displayName}") },
            text = {
                TcTextField(pinValue, { pinValue = it.filter(Char::isDigit).take(8) },
                    label = "Nuevo PIN (mín. 4)", singleLine = true)
            },
            confirmButton = {
                TcTextButton(enabled = pinValue.length >= 4, onClick = {
                    vm.run { userUC.setPin(me, p.id, pinValue) }
                    pinTarget = null
                }) { Text("Guardar") }
            },
            dismissButton = { TcTextButton(onClick = { pinTarget = null }) { Text("Cancelar") } },
        )
    }
}

// ── Organización remota (D02) ────────────────────────────────────────

/**
 * Sección D02: vínculo perfil↔identidad remota, membresías cacheadas y
 * selección de organización activa. Todo es preferencia/caché local — la
 * autorización real la decide el servidor; sin verificación remota las
 * operaciones compartidas permanecen cerradas (fail-closed).
 */
@Composable
private fun OrganizationAdmin(vm: AppViewModel) {
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    val orgs by vm.organizationsFlow.collectAsStateWithLifecycle()
    // La identidad remota canónica vive en ProfileRepository/AuthPort (ADR-005).
    val remoteUserId by vm.profilesRepo.observeRemoteIdentity(me.id)
        .collectAsStateWithLifecycle(null)
    val memberships by vm.membershipsFlow(remoteUserId ?: "")
        .collectAsStateWithLifecycle(emptyList())
    val activeOrgId by vm.activeOrgIdFlow(me.id).collectAsStateWithLifecycle(null)
    val access by produceState<OrganizationAccess?>(null, me.id, remoteUserId, memberships, activeOrgId) {
        value = vm.orgUC.activeOrganizationContext(me)
    }

    var showUnlink by remember { mutableStateOf(false) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item {
            TcSection(title = "Identidad remota") {
                TcCard {

                if (remoteUserId == null) {
                    Text("Este perfil no está vinculado a una identidad remota.",
                        style = TcType.Body01)
                    Text(
                        if (vm.container.authPort.remoteAuthAvailable)
                            "Vincula tu cuenta Supabase desde Más → Identidad y acceso. " +
                                "El vínculo requiere una sesión remota real."
                        else
                            "Supabase Auth no está configurado; el vínculo remoto no está disponible.",
                        style = TcType.Label01,
                        color = TcColor.TextSecondary,
                    )
                } else {
                    Text("Vinculado: $remoteUserId",
                        style = TcType.Body01)
                    TcTextButton(onClick = { showUnlink = true }) { Text("Desvincular") }
                }
            
                }
            }
        }

        item {
            TcSection(title = "Organización activa") {
                TcCard {

                val a = access
                Text(
                    when (a) {
                        is OrganizationAccess.Authorized ->
                            "Autorizada localmente: ${a.organization.name}" +
                                if (a.remoteVerified) " (verificada en servidor)"
                                else " (pendiente de verificación remota)"
                        OrganizationAccess.NoRemoteIdentity ->
                            "Sin identidad remota vinculada"
                        OrganizationAccess.NoSelection -> "Sin organización seleccionada"
                        is OrganizationAccess.MembershipMissing ->
                            "La organización seleccionada no tiene membresía asociada"
                        is OrganizationAccess.MembershipInactive ->
                            "Membresía ${a.membership.status.label.lowercase()} en ${a.organization.name}"
                        is OrganizationAccess.OrganizationInactive ->
                            "Organización ${a.organization.status.label.lowercase()}"
                        null -> "Resolviendo…"
                    },
                    style = TcType.Body01,
                )
                if (activeOrgId != null) {
                    TcTextButton(onClick = {
                        vm.run { orgUC.selectActiveOrganization(me, null) }
                    }) { Text("Quitar selección") }
                }
            
                }
            }
        }

        item {
            TcSection(title = "Membresías") {
                TcCard {

                if (remoteUserId == null) {
                    Text("Vincula una identidad remota para ver membresías.",
                        style = TcType.Label01,
                        color = TcColor.TextSecondary)
                } else if (memberships.isEmpty()) {
                    Text("Sin membresías conocidas (la sincronización remota aún no está habilitada).",
                        style = TcType.Label01,
                        color = TcColor.TextSecondary)
                } else {
                    memberships.forEach { m ->
                        val org = orgs.firstOrNull { it.id == m.organizationId }
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space01),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(org?.name ?: m.organizationId,
                                    style = TcType.Body02)
                                Text("Membresía: ${m.status.label} · Org: ${org?.status?.label ?: "?"}",
                                    style = TcType.Label01,
                                    color = TcColor.TextSecondary)
                            }
                            if (m.status == MembershipStatus.ACTIVE &&
                                org?.status == OrganizationStatus.ACTIVE) {
                                TcTextButton(onClick = {
                                    vm.run { orgUC.selectActiveOrganization(me, m.organizationId) }
                                }) { Text(if (activeOrgId == m.organizationId) "Activa" else "Seleccionar") }
                            }
                        }
                    }
                }
            
                }
            }
        }
    }

    if (showUnlink) {
        AlertDialog(
            onDismissRequest = { showUnlink = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Desvincular identidad remota") },
            text = { Text("El perfil dejará de poder resolver membresías remotas. Los datos locales se conservan.") },
            confirmButton = {
                TcTextButton(onClick = {
                    vm.run { profilesRepo.unlinkRemoteIdentity(me.id) }
                    showUnlink = false
                }) { Text("Desvincular") }
            },
            dismissButton = { TcTextButton(onClick = { showUnlink = false }) { Text("Cancelar") } },
        )
    }
}

// ── Contrapartes (ADR-007) ───────────────────────────────────────────

@Composable
private fun CounterpartiesAdmin(vm: AppViewModel) {
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    val counterparties by vm.counterpartiesFlow.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(CounterpartyKind.SUCURSAL) }
    var parentId by remember { mutableStateOf<String?>(null) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item {
            TcPrimaryButton(onClick = {
                name = ""; kind = CounterpartyKind.SUCURSAL; parentId = null
                showCreate = true
            }) { Text("Nueva contraparte") }
            Text("Las contrapartes clasifican movimientos y derivan saldos informativos; nunca se editan a mano.",
                style = TcType.Label01,
                color = TcColor.TextSecondary)
        }
        items(counterparties, key = { it.id }) { cp ->
            val parent = counterparties.firstOrNull { it.id == cp.parentId }
            TcCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(cp.name, style = TcType.Heading01)
                        Switch(checked = cp.active, onCheckedChange = {
                            vm.run { counterpartyUC.setActive(me, cp.id, it) }
                        })
                    }
                    Text("${cp.kind.label}" +
                        (parent?.let { " · bajo ${it.name}" } ?: ""),
                        style = TcType.Label01)
                }
            }
        }
        if (counterparties.isEmpty()) {
            item {
                Text("Sin contrapartes. Crea sucursales, casas o socios para clasificar movimientos.",
                    style = TcType.Label01,
                    color = TcColor.TextSecondary)
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Nueva contraparte") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(name, { name = it },
                        label = "Nombre", singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    Text("Tipo")
                    CounterpartyKind.entries.forEach { k ->
                        TcFilterChip(selected = kind == k, onClick = { kind = k },
                            label = k.label)
                    }
                    if (kind != CounterpartyKind.SUCURSAL && counterparties.any { it.kind == CounterpartyKind.SUCURSAL && it.active }) {
                        Text("Agrupar bajo sucursal (opcional)")
                        counterparties.filter { it.kind == CounterpartyKind.SUCURSAL && it.active }
                            .forEach { s ->
                                TcFilterChip(selected = parentId == s.id,
                                    onClick = { parentId = if (parentId == s.id) null else s.id },
                                    label = s.name)
                            }
                    }
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        vm.run {
                            counterpartyUC.upsert(me, Counterparty(
                                id = com.tucambio.app.application.Ids.newId("cp"),
                                organizationId = null,
                                name = name.trim(),
                                kind = kind,
                                parentId = parentId,
                                active = true,
                                createdBy = me.id,
                                createdAt = System.currentTimeMillis(),
                            ))
                        }
                        showCreate = false
                    },
                ) { Text("Crear") }
            },
            dismissButton = { TcTextButton(onClick = { showCreate = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun CurrenciesAdmin(vm: AppViewModel) {
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    var showCreate by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var decimals by remember { mutableStateOf("2") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item {
            TcPrimaryButton(onClick = { showCreate = true }) { Text("Nueva moneda") }
        }
        items(currencies, key = { it.code }) { c ->
            TcCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${c.code} — ${c.name}", style = TcType.Heading01)
                        Text("${c.decimalPlaces} decimales · ${c.symbol}",
                            style = TcType.Label01)
                    }
                    Switch(
                        checked = c.enabled,
                        onCheckedChange = { vm.run { catalogUC.setCurrencyEnabled(me, c.code, it) } },
                    )
                }
            }
        }
    }



    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Nueva moneda") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(code, { code = it.uppercase().take(12) }, label = "Código (ej. GBP)", singleLine = true)
                    TcTextField(name, { name = it }, label = "Nombre", singleLine = true)
                    TcTextField(decimals, { decimals = it.filter { ch -> ch.isDigit() } }, label = "Decimales", singleLine = true)
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = code.length >= 3 && name.isNotBlank() && decimals.toIntOrNull() != null,
                    onClick = {
                        vm.run {
                            catalogUC.createCurrency(me, com.tucambio.app.domain.model.Currency(code, name, "", decimals.toInt()))
                        }
                        showCreate = false
                    },
                ) { Text("Crear") }
            },
            dismissButton = { TcTextButton(onClick = { showCreate = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun PairsAdmin(vm: AppViewModel) {
    val pairs by vm.pairs.collectAsStateWithLifecycle()
    val configs by vm.pairConfigs.collectAsStateWithLifecycle()
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    var showCreate by remember { mutableStateOf(false) }
    var base by remember { mutableStateOf("") }
    var quote by remember { mutableStateOf("") }
    var windowPair by remember { mutableStateOf<CurrencyPair?>(null) }
    var windowStart by remember { mutableStateOf("09:00") }
    var windowEnd by remember { mutableStateOf("17:00") }
    var windowZone by remember { mutableStateOf(java.time.ZoneId.systemDefault().id) }
    val currencies by vm.currencies.collectAsStateWithLifecycle()

    LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item { TcPrimaryButton(onClick = { showCreate = true }) { Text("Nuevo par") } }
        items(pairs, key = { it.id }) { p ->
            val cfg = configs.firstOrNull { it.pairId == p.id }
            TcCard(Modifier.fillMaxWidth()) {
                Column(Modifier) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.baseCurrencyCode} → ${p.quoteCurrencyCode}", style = TcType.Heading01)
                        Switch(checked = p.enabled, onCheckedChange = {
                            vm.run { catalogUC.setPairEnabled(me, p.id, it) }
                        })
                    }
                    cfg?.let {
                        Text("Compra ${if (it.buyEnabled) "on" else "off"} · Venta ${if (it.sellEnabled) "on" else "off"} · intervalo ${it.rateIntervalMinutes}min",
                            style = TcType.Label01)
                    }
                    TcTextButton(onClick = {
                        val current = cfg ?: PairConfiguration(pairId = p.id)
                        windowPair = p
                        windowStart = current.depositWindowStartMinute?.let { formatMinuteOfDay(it) } ?: "09:00"
                        windowEnd = current.depositWindowEndMinute?.let { formatMinuteOfDay(it) } ?: "17:00"
                        windowZone = current.depositWindowTimeZone ?: java.time.ZoneId.systemDefault().id
                    }) { Text("Ventana de depósitos") }
                }
            }
        }
    }

    if (windowPair != null) {
        val startMinute = parseMinuteOfDay(windowStart)
        val endMinute = parseMinuteOfDay(windowEnd)
        val zoneValid = runCatching { java.time.ZoneId.of(windowZone) }.isSuccess
        AlertDialog(
            onDismissRequest = { windowPair = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Ventana de depósitos") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text("Se valida la fecha/hora efectiva del movimiento. Sin ventana, el par no tiene restricción horaria.")
                    TcTextField(windowStart, { windowStart = it.take(5) }, label = "Desde HH:mm", singleLine = true)
                    TcTextField(windowEnd, { windowEnd = it.take(5) }, label = "Hasta HH:mm", singleLine = true)
                    TcTextField(windowZone, { windowZone = it }, label = "Zona horaria IANA", singleLine = true)
                    Text("Una hora final menor que la inicial indica una ventana que cruza medianoche.",
                        style = TcType.Label01)
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = startMinute != null && endMinute != null && zoneValid,
                    onClick = {
                        val pair = windowPair ?: return@TcTextButton
                        val current = configs.firstOrNull { it.pairId == pair.id } ?: PairConfiguration(pairId = pair.id)
                        vm.run {
                            catalogUC.updatePairConfiguration(me, current.copy(
                                depositWindowStartMinute = startMinute,
                                depositWindowEndMinute = endMinute,
                                depositWindowTimeZone = windowZone.trim(),
                            ))
                        }
                        windowPair = null
                    },
                ) { Text("Guardar") }
            },
            dismissButton = {
                Row {
                    TcTextButton(onClick = {
                        val pair = windowPair
                        if (pair != null) {
                            val current = configs.firstOrNull { it.pairId == pair.id } ?: PairConfiguration(pairId = pair.id)
                            vm.run {
                                catalogUC.updatePairConfiguration(me, current.copy(
                                    depositWindowStartMinute = null,
                                    depositWindowEndMinute = null,
                                    depositWindowTimeZone = null,
                                ))
                            }
                        }
                        windowPair = null
                    }) { Text("Sin restricción") }
                    TcTextButton(onClick = { windowPair = null }) { Text("Cancelar") }
                }
            },
        )
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("Nuevo par") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Base: ${c.code}")
                            TcTextButton(onClick = { base = c.code }) { Text("elegir") }
                        }
                    }
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Quote: ${c.code}")
                            TcTextButton(onClick = { quote = c.code }) { Text("elegir") }
                        }
                    }
                    Text("Base: $base · Quote: $quote", style = TcType.Label01)
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = base.isNotBlank() && quote.isNotBlank() && base != quote,
                    onClick = {
                        vm.run { catalogUC.createPair(me, base, quote) }
                        showCreate = false
                    },
                ) { Text("Crear") }
            },
            dismissButton = { TcTextButton(onClick = { showCreate = false }) { Text("Cancelar") } },
        )
    }
}


private fun parseMinuteOfDay(raw: String): Int? {
    val parts = raw.split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

private fun formatMinuteOfDay(value: Int): String =
    "%02d:%02d".format(value / 60, value % 60)

@Composable
private fun DestinationsAdmin(vm: AppViewModel) {
    val destinations by vm.destinations.collectAsStateWithLifecycle()
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Destination?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    var institution by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("USD") }
    var channel by remember { mutableStateOf(ChannelType.BANK_TRANSFER) }
    var holder by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    var wallet by remember { mutableStateOf("") }
    var qr by remember { mutableStateOf("") }
    var verification by remember { mutableStateOf(VerificationMethod.MANUAL) }
    var direction by remember { mutableStateOf(DestinationDirection.PAGO) }
    var thirdParty by remember { mutableStateOf(false) }
    var validUntilRaw by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun openEditor(destination: Destination?) {
        editing = destination
        label = destination?.label.orEmpty()
        institution = destination?.institution.orEmpty()
        currency = destination?.currencyCode ?: currencies.firstOrNull { it.enabled }?.code ?: "USD"
        channel = destination?.channelType ?: ChannelType.BANK_TRANSFER
        holder = destination?.accountHolder.orEmpty()
        account = destination?.accountNumber.orEmpty()
        wallet = destination?.walletAddress.orEmpty()
        qr = destination?.qrPayload.orEmpty()
        verification = destination?.verificationMethod ?: VerificationMethod.MANUAL
        direction = destination?.direction ?: DestinationDirection.PAGO
        thirdParty = destination?.thirdParty ?: false
        validUntilRaw = destination?.validUntil?.toString().orEmpty()
        showEditor = true
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item {
            TcPrimaryButton(onClick = { openEditor(null) }) { Text("Nuevo destino") }
            Text("Los destinos se desactivan en lugar de borrarse para preservar snapshots históricos.",
                style = TcType.Label01,
                color = TcColor.TextSecondary)
        }
        items(destinations, key = { it.id }) { d ->
            TcCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(d.label, style = TcType.Heading01)
                        Switch(checked = d.active, onCheckedChange = {
                            vm.run { destUC.setActive(me, d.id, it) }
                        })
                    }
                    Text("${d.direction.label} · ${d.institution} · ${d.currencyCode} · ${d.channelType.label}" +
                        (d.ownerId?.let { " · cliente" } ?: " · casa") +
                        if (d.thirdParty) " · cuenta de terceros" else "",
                        style = TcType.Label01)
                    d.accountNumber?.let { Text("Cuenta: $it", style = TcType.Label01) }
                    d.walletAddress?.let { Text("Billetera: $it", style = TcType.Label01) }
                    d.qrPayload?.let { Text("QR: $it", style = TcType.Label01) }
                    d.qrPayload?.takeIf { it.isNotBlank() }?.let { DestinationQrPreview(it) }
                    TcTextButton(onClick = {
                        scope.launch {
                            val rateText = vm.rateSummaryForCurrency(d.currencyCode)
                            runCatching {
                                val imageUri = createDestinationShareCard(context, d, rateText)
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/png"
                                    putExtra(Intent.EXTRA_STREAM, imageUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Compartir destino"))
                            }.onFailure { vm.notify("No se pudo compartir: ${it.message}") }
                        }
                    }) { Text("Compartir tarjeta") }
                    TcTextButton(onClick = { openEditor(d) }) { Text("Editar") }
                    TcTextButton(onClick = {
                        vm.run { destUC.replaceWith(me, d.id) }
                    }) { Text("Rotar (cierra vigencia y crea sucesor)") }
                }
            }
        }
    }

    if (showEditor) {
        AlertDialog(
            onDismissRequest = { showEditor = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(if (editing == null) "Nuevo destino" else "Editar destino") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(label, { label = it }, label = "Etiqueta", singleLine = true)
                    TcTextField(institution, { institution = it }, label = "Institución", singleLine = true)
                    Text("Moneda")
                    currencies.filter { it.enabled }.forEach { curr ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = currency == curr.code, onClick = { currency = curr.code })
                            Text(curr.code)
                        }
                    }
                    Text("Canal")
                    ChannelType.entries.forEach { type ->
                        TcFilterChip(selected = channel == type, onClick = { channel = type }, label = type.label)
                    }
                    TcTextField(holder, { holder = it }, label = "Titular (opcional)", singleLine = true)
                    TcTextField(account, { account = it }, label = "Cuenta bancaria", singleLine = true)
                    TcTextField(wallet, { wallet = it }, label = "Dirección de billetera", singleLine = true)
                    TcTextField(qr, { qr = it }, label = "Payload QR", singleLine = true)
                    Text("Verificación")
                    VerificationMethod.entries.forEach { method ->
                        TcFilterChip(selected = verification == method, onClick = { verification = method },
                            label = method.label)
                    }
                    Text("Sentido del canal")
                    DestinationDirection.entries.forEach { dir ->
                        TcFilterChip(selected = direction == dir, onClick = { direction = dir },
                            label = dir.label)
                    }
                    if (direction == DestinationDirection.PAGO) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = thirdParty, onCheckedChange = { thirdParty = it })
                            Text("Cuenta de terceros (exige autorización por operación)",
                                style = TcType.Label01)
                        }
                    }
                    TcTextField(validUntilRaw, { validUntilRaw = it.filter(Char::isDigit) },
                        label = "Vence (epoch ms, opcional)", singleLine = true)
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = label.isNotBlank() && institution.isNotBlank() &&
                        currencies.any { it.enabled && it.code == currency } &&
                        (validUntilRaw.isBlank() || (validUntilRaw.toLongOrNull() ?: 0L) > System.currentTimeMillis()),
                    onClick = {
                        val validUntil = validUntilRaw.toLongOrNull()
                        vm.run {
                            val existing = editing
                            if (existing == null) {
                                destUC.create(
                                    actor = me, label = label, institution = institution,
                                    currencyCode = currency, channelType = channel,
                                    accountHolder = holder, accountNumber = account,
                                    walletAddress = wallet, qrPayload = qr,
                                    verificationMethod = verification,
                                    validFrom = System.currentTimeMillis(), validUntil = validUntil,
                                    direction = direction,
                                    thirdParty = thirdParty,
                                )
                            } else {
                                destUC.update(
                                    actor = me, id = existing.id, label = label, institution = institution,
                                    currencyCode = currency, channelType = channel,
                                    accountHolder = holder, accountNumber = account,
                                    walletAddress = wallet, qrPayload = qr,
                                    verificationMethod = verification,
                                    validFrom = existing.validFrom, validUntil = validUntil,
                                    isDefault = null,
                                    thirdParty = thirdParty,
                                )
                            }
                        }
                        showEditor = false
                    },
                ) { Text("Guardar") }
            },
            dismissButton = { TcTextButton(onClick = { showEditor = false }) { Text("Cancelar") } },
        )
    }
}


private fun generateQrBitmap(payload: String, size: Int): Bitmap {
    val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
    return Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until matrix.width) {
            for (y in 0 until matrix.height) {
                setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
    }
}

@Composable
private fun DestinationQrPreview(payload: String) {
    val bitmap = remember(payload) { runCatching { generateQrBitmap(payload, 320) }.getOrNull() }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = "Código QR del destino",
            modifier = Modifier.size(TcSpacing.Space12 + TcSpacing.Space07),
        )
    }
}

private fun createDestinationShareCard(
    context: Context,
    destination: Destination,
    rateText: String? = null,
): Uri {
    val payload = destination.qrPayload?.takeIf { it.isNotBlank() }
        ?: destination.walletAddress?.takeIf { it.isNotBlank() }
        ?: destination.accountNumber?.takeIf { it.isNotBlank() }
        ?: error("El destino no tiene datos para generar QR")
    val card = Bitmap.createBitmap(720, 900, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(card)
    canvas.drawColor(AndroidColor.WHITE)
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.BLACK
        textSize = 42f
        isFakeBoldText = true
    }
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.DKGRAY
        textSize = 30f
    }
    canvas.drawText(destination.label.take(28), 48f, 80f, titlePaint)
    canvas.drawText(destination.institution.take(34), 48f, 132f, bodyPaint)
    canvas.drawText("Moneda: " + destination.currencyCode, 48f, 180f, bodyPaint)
    destination.accountHolder?.let { canvas.drawText("Titular: " + it.take(28), 48f, 222f, bodyPaint) }
    // Vigencia del canal y tasa vigente (G-CTA-04).
    val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    val vigencia = "Vigente desde " + fmt.format(Date(destination.validFrom)) +
        (destination.validUntil?.let { " hasta " + fmt.format(Date(it)) } ?: " (abierta)")
    canvas.drawText(vigencia.take(46), 48f, 264f, bodyPaint)
    rateText?.let { canvas.drawText(it.take(46), 48f, 306f, bodyPaint) }
    val qr = generateQrBitmap(payload, 420)
    canvas.drawBitmap(qr, 150f, 340f, Paint(Paint.ANTI_ALIAS_FLAG))
    destination.accountNumber?.let { canvas.drawText("Cuenta: " + it.take(30), 48f, 760f, bodyPaint) }
    destination.walletAddress?.let { canvas.drawText("Billetera: " + it.take(30), 48f, 810f, bodyPaint) }
    canvas.drawText("TuCambio", 48f, 860f, bodyPaint)
    val directory = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(directory, "destination-" + destination.id + ".png")
    FileOutputStream(file).use { card.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
}


@Composable
private fun SettingsAdmin(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    var hours by remember { mutableStateOf(settings.operationExpirationHours?.toString() ?: "") }
    var rounding by remember { mutableStateOf(settings.roundingModeName) }
    var closingTime by remember {
        mutableStateOf(settings.cajaClosingTimeMinutes?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "")
    }

    TcSection(title = "Parámetros") {
                TcCard {

        TcTextField(hours, { hours = it.filter { c -> c.isDigit() } },
            label = "Expiración de operación (horas, vacío = sin expiración)",
            singleLine = true, modifier = Modifier.fillMaxWidth())
        TcTextField(closingTime, { closingTime = it.take(5) },
            label = "Cierre de caja HH:MM UTC (vacío = sin programar)",
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Modo de redondeo:", style = TcType.Label01)
        listOf("HALF_EVEN", "HALF_UP", "DOWN").forEach { mode ->
            Row {
                RadioButton(selected = rounding == mode, onClick = { rounding = mode })
                Text(mode)
            }
        }
        TcPrimaryButton(onClick = {
            vm.run {
                catalogUC.updateSettings(me) {
                    it.copy(
                        operationExpirationHours = hours.trim().toLongOrNull(),
                        roundingModeName = rounding,
                        cajaClosingTimeMinutes = closingTime.trim()
                            .takeIf { t -> t.isNotEmpty() }
                            ?.let { t ->
                                val parts = t.split(":")
                                if (parts.size == 2) {
                                    val h = parts[0].toIntOrNull()
                                    val m = parts[1].toIntOrNull()
                                    if (h != null && m != null && h in 0..23 && m in 0..59) {
                                        h * 60 + m
                                    } else null
                                } else null
                            },
                    )
                }
            }
        }) { Text("Guardar") }
    
                }
            }
}

// ── Mis destinos de pago (cliente) ───────────────────────────────────

/**
 * Destinos de pago propios del cliente (G-LIQ-03): crea, edita y desactiva
 * sus cuentas de cobro. Los canales de la casa y de depósito no se tocan.
 */
@Composable
fun MyDestinationsScreen(vm: AppViewModel) {
    val destinations by vm.destinations.collectAsStateWithLifecycle()
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    val mine = destinations.filter {
        it.ownerId == me.id && it.direction == DestinationDirection.PAGO
    }

    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Destination?>(null) }
    var label by remember { mutableStateOf("") }
    var institution by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("BOB") }
    var channel by remember { mutableStateOf(ChannelType.BANK_TRANSFER) }
    var holder by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    var wallet by remember { mutableStateOf("") }
    var qr by remember { mutableStateOf("") }
    var isDefault by remember { mutableStateOf(false) }

    fun openEditor(d: Destination?) {
        editing = d
        label = d?.label.orEmpty()
        institution = d?.institution.orEmpty()
        currency = d?.currencyCode ?: "BOB"
        channel = d?.channelType ?: ChannelType.BANK_TRANSFER
        holder = d?.accountHolder.orEmpty()
        account = d?.accountNumber.orEmpty()
        wallet = d?.walletAddress.orEmpty()
        qr = d?.qrPayload.orEmpty()
        isDefault = d?.isDefault ?: false
        showEditor = true
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin()),
        verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item {
            Text("Mis destinos de pago", style = TcType.HeadingCompact02)
            Text("Cuentas donde la casa te deposita el dinero de tus operaciones.",
                style = TcType.Label01,
                color = TcColor.TextSecondary)
            Spacer(Modifier.height(TcSpacing.Space02))
            TcPrimaryButton(onClick = { openEditor(null) }) { Text("Agregar destino de pago") }
        }
        if (mine.isEmpty()) {
            item {
                Text("Aún no tienes destinos propios; puedes usar los de la casa.",
                    style = TcType.Label01)
            }
        }
        items(mine, key = { it.id }) { d ->
            TcCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(d.label + if (d.isDefault) " ★" else "",
                            style = TcType.Heading01)
                        TcStatusChip(
                            label = if (d.active) "Activo" else "Inactivo",
                            color = if (d.active) TcColor.Success else TcColor.TextSecondary,
                        )
                    }
                    Text("${d.institution} · ${d.currencyCode} · ${d.channelType.label}",
                        style = TcType.Label01)
                    d.accountNumber?.let { Text("Cuenta: $it", style = TcType.Label01) }
                    d.walletAddress?.let { Text("Billetera: $it", style = TcType.Label01) }
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        TcTextButton(onClick = { openEditor(d) }) { Text("Editar") }
                        if (d.active) {
                            TcTextButton(onClick = {
                                vm.run { destUC.deactivateOwn(me, d.id) }
                            }) { Text("Desactivar") }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        AlertDialog(
            onDismissRequest = { showEditor = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(if (editing == null) "Nuevo destino de pago" else "Editar destino") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(label, { label = it }, label = "Etiqueta", singleLine = true)
                    TcTextField(institution, { institution = it },
                        label = "Tu banco o billetera", singleLine = true)
                    Text("Moneda")
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = currency == c.code, onClick = { currency = c.code })
                            Text(c.code)
                        }
                    }
                    Text("Canal")
                    ChannelType.entries.forEach { t ->
                        TcFilterChip(selected = channel == t, onClick = { channel = t },
                            label = t.label)
                    }
                    TcTextField(holder, { holder = it }, label = "Titular", singleLine = true)
                    TcTextField(account, { account = it }, label = "Cuenta bancaria", singleLine = true)
                    TcTextField(wallet, { wallet = it }, label = "Dirección de billetera", singleLine = true)
                    TcTextField(qr, { qr = it }, label = "Payload QR", singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isDefault, onCheckedChange = { isDefault = it })
                        Text("Usar como destino predeterminado")
                    }
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = label.isNotBlank() && institution.isNotBlank() &&
                        currencies.any { it.enabled && it.code == currency },
                    onClick = {
                        vm.run {
                            val existing = editing
                            if (existing == null) {
                                destUC.create(
                                    actor = me, label = label, institution = institution,
                                    currencyCode = currency, channelType = channel,
                                    accountHolder = holder, accountNumber = account,
                                    walletAddress = wallet, qrPayload = qr,
                                    verificationMethod = VerificationMethod.MANUAL,
                                    validFrom = System.currentTimeMillis(), validUntil = null,
                                    direction = DestinationDirection.PAGO,
                                    isDefault = isDefault,
                                )
                            } else {
                                destUC.updateOwn(
                                    actor = me, id = existing.id, label = label,
                                    accountHolder = holder, accountNumber = account,
                                    walletAddress = wallet, qrPayload = qr,
                                    isDefault = if (isDefault) true else null,
                                )
                            }
                        }
                        showEditor = false
                    },
                ) { Text("Guardar") }
            },
            dismissButton = { TcTextButton(onClick = { showEditor = false }) { Text("Cancelar") } },
        )
    }
}
