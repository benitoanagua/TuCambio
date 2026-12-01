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
import java.util.concurrent.TimeUnit
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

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
        item {
            TcSection(title = stringResource(R.string.par)) {
                TcCard {

                pairs.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = TcSpacing.Space01),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.baseCurrencyCode} → ${p.quoteCurrencyCode}", style = TcType.Body02)
                        Text(
                            if (p.enabled) stringResource(R.string.habilitado) else stringResource(R.string.deshabilitado),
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
            TcSection(title = stringResource(R.string.historial_tasas, rates.size)) {
                val now = System.currentTimeMillis()
                val pairLabel = selectedPair?.let { "${it.baseCurrencyCode} → ${it.quoteCurrencyCode}" } ?: ""
                rates.sortedByDescending { it.validFrom }.forEach { r ->
                    TcRateCard(rate = r, pairLabel = pairLabel, vigente = r.isValidAt(now))
                }
                if (rates.isEmpty()) Text(stringResource(R.string.sin_tasas_publicadas_para_este_par), style = TcType.Label01)
            }
        }
        item {
            if (me.can(Capability.GESTIONAR_TASAS) && selectedPair?.enabled == true) {
                TcPrimaryButton(onClick = { showPublish = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.publicar_nueva_tasa))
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

    TcAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TcColor.SuperficiePrimaria,
        title = { Text(stringResource(R.string.publicar_tasa_par,
            pair.baseCurrencyCode, pair.quoteCurrencyCode)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                TcTextField(buy, { buy = it }, label = stringResource(R.string.tasa_compra_base_quote), singleLine = true)
                TcTextField(sell, { sell = it }, label = stringResource(R.string.tasa_venta_quote_base), singleLine = true)
                Text(stringResource(R.string.vigente_desde_fecha, fmt.format(Date(validFrom))), style = TcType.Label01)
                Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextButton(onClick = { validFrom -= TimeUnit.HOURS.toMillis(1) }) { Text(stringResource(R.string.str_1h)) }
                    TcTextButton(onClick = { validFrom = System.currentTimeMillis() }) { Text(stringResource(R.string.ahora)) }
                    TcTextButton(onClick = { validFrom += TimeUnit.HOURS.toMillis(1) }) { Text(stringResource(R.string.str_1h_2)) }
                }
                Text(stringResource(R.string.la_publicacion_cierra_la_ventana_abierta_previa),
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
            ) { Text(stringResource(R.string.publicar)) }
        },
        dismissButton = { TcTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancelar)) } },
    )
}

// ── Administración ───────────────────────────────────────────────────

@Composable
fun AdminScreen(vm: AppViewModel) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    if (!me.can(Capability.ADMINISTRAR)) {
        Box(Modifier.fillMaxSize().padding(TcSpacing.Space06), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.se_requiere_capacidad_de_administracion))
        }
        return
    }

    var tab by remember { mutableStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.tab_monedas), stringResource(R.string.tab_pares),
        stringResource(R.string.tab_destinos), stringResource(R.string.tab_usuarios),
        stringResource(R.string.tab_organizacion), stringResource(R.string.tab_contrapartes),
        stringResource(R.string.tab_ajustes),
    )

    Column(Modifier.fillMaxSize().padding(horizontal = TcScreenMargin())) {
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

// ── Usuarios ──────────────────────────────────────────────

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
            TcPrimaryButton(onClick = { showCreate = true }) { Text(stringResource(R.string.nuevo_usuario)) }
        }
        items(profiles, key = { it.id }) { p ->
            TcCard(Modifier.fillMaxWidth()) {
                Column(Modifier) {
                    Row(Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.displayName, style = TcType.Heading01)
                            Text("${p.role.label}" +
                                (if (p.id == me.id) " (${stringResource(R.string.tu)})" else ""),
                                style = TcType.Label01,
                                color = TcColor.TextSecondary)
                        }
                        Switch(
                            checked = p.active,
                            onCheckedChange = { vm.run { userUC.setActive(me, p.id, it) } },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        TcTextButton(onClick = { pinTarget = p; pinValue = "" }) { Text(stringResource(R.string.pin)) }
                        if (p.id != me.id) {
                            TcTextButton(onClick = {
                                vm.run { userUC.deleteProfile(me, p.id) }
                            }) { Text(stringResource(R.string.eliminar)) }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        TcAlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.nuevo_usuario)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(newName, { newName = it },
                        label = stringResource(R.string.nombre_visible), singleLine = true)
                    TcContentSwitcher(
                        options = Role.entries.map { r -> TcSwitcherOption(r, r.label) },
                        selected = newRole,
                        onSelect = { newRole = it },
                    )
                    TcTextField(newPin, { newPin = it.filter(Char::isDigit).take(8) },
                        label = stringResource(R.string.pin_min_4), singleLine = true)
                }
            },
            confirmButton = {
                TcTextButton(enabled = newName.isNotBlank() && newPin.length >= 4, onClick = {
                    vm.run { userUC.createProfile(me, newName, newRole, newPin) }
                    showCreate = false; newName = ""; newPin = ""
                }) { Text(stringResource(R.string.crear)) }
            },
            dismissButton = { TcTextButton(onClick = { showCreate = false }) { Text(stringResource(R.string.cancelar)) } },
        )
    }

    pinTarget?.let { p ->
        TcAlertDialog(
            onDismissRequest = { pinTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.cambiar_pin_de, p.displayName)) },
            text = {
                TcTextField(pinValue, { pinValue = it.filter(Char::isDigit).take(8) },
                    label = stringResource(R.string.nuevo_pin_min_4), singleLine = true)
            },
            confirmButton = {
                TcTextButton(enabled = pinValue.length >= 4, onClick = {
                    vm.run { userUC.setPin(me, p.id, pinValue) }
                    pinTarget = null
                }) { Text(stringResource(R.string.guardar)) }
            },
            dismissButton = { TcTextButton(onClick = { pinTarget = null }) { Text(stringResource(R.string.cancelar)) } },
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
            TcSection(title = stringResource(R.string.identidad_remota)) {
                TcCard {

                if (remoteUserId == null) {
                    Text(stringResource(R.string.este_perfil_no_esta_vinculado_a_una_identidad_re),
                        style = TcType.Body01)
                    Text(
                        if (vm.container.authPort.remoteAuthAvailable)
                            stringResource(R.string.vincula_supabase_remoto)
                        else
                            stringResource(R.string.supabase_auth_no_disponible),
                        style = TcType.Label01,
                        color = TcColor.TextSecondary,
                    )
                } else {
                    Text(stringResource(R.string.vinculado_a, remoteUserId ?: ""),
                        style = TcType.Body01)
                    TcTextButton(onClick = { showUnlink = true }) { Text(stringResource(R.string.desvincular)) }
                }
            
                }
            }
        }

        item {
            TcSection(title = stringResource(R.string.organizacion_activa)) {
                TcCard {

                val a = access
                Text(
                    when (a) {
                        is OrganizationAccess.Authorized ->
                            stringResource(R.string.org_autorizada_local, a.organization.name) +
                                if (a.remoteVerified) stringResource(R.string.org_verificada_servidor)
                                else stringResource(R.string.org_pendiente_verificacion)
                        OrganizationAccess.NoRemoteIdentity ->
                            stringResource(R.string.org_sin_identidad)
                        OrganizationAccess.NoSelection -> stringResource(R.string.org_sin_seleccion)
                        is OrganizationAccess.MembershipMissing ->
                            stringResource(R.string.org_sin_membresia)
                        is OrganizationAccess.MembershipInactive ->
                            stringResource(R.string.org_membresia_inactiva,
                                a.membership.status.label.lowercase(), a.organization.name)
                        is OrganizationAccess.OrganizationInactive ->
                            stringResource(R.string.org_inactiva, a.organization.status.label.lowercase())
                        null -> stringResource(R.string.resolviendo)
                    },
                    style = TcType.Body01,
                )
                if (activeOrgId != null) {
                    TcTextButton(onClick = {
                        vm.run { orgUC.selectActiveOrganization(me, null) }
                    }) { Text(stringResource(R.string.quitar_seleccion)) }
                }
            
                }
            }
        }

        item {
            TcSection(title = stringResource(R.string.membresias)) {
                TcCard {

                if (remoteUserId == null) {
                    Text(stringResource(R.string.vincula_una_identidad_remota_para_ver_membresias),
                        style = TcType.Label01,
                        color = TcColor.TextSecondary)
                } else if (memberships.isEmpty()) {
                    Text(stringResource(R.string.sin_membresias_conocidas_la_sincronizacion_remot),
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
                                Text(stringResource(R.string.membresia_org_estado,
                                    m.status.label, org?.status?.label ?: "?"),
                                    style = TcType.Label01,
                                    color = TcColor.TextSecondary)
                            }
                            if (m.status == MembershipStatus.ACTIVE &&
                                org?.status == OrganizationStatus.ACTIVE) {
                                TcTextButton(onClick = {
                                    vm.run { orgUC.selectActiveOrganization(me, m.organizationId) }
                                }) { Text(if (activeOrgId == m.organizationId) stringResource(R.string.activa) else stringResource(R.string.seleccionar)) }
                            }
                        }
                    }
                }
            
                }
            }
        }
    }

    if (showUnlink) {
        TcAlertDialog(
            onDismissRequest = { showUnlink = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.desvincular_identidad_remota)) },
            text = { Text(stringResource(R.string.el_perfil_dejara_de_poder_resolver_membresias_re)) },
            confirmButton = {
                TcTextButton(onClick = {
                    vm.run { profilesRepo.unlinkRemoteIdentity(me.id) }
                    showUnlink = false
                }) { Text(stringResource(R.string.desvincular)) }
            },
            dismissButton = { TcTextButton(onClick = { showUnlink = false }) { Text(stringResource(R.string.cancelar)) } },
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
    // ADR-038: límites de crédito por contraparte y moneda.
    var creditLimits by remember { mutableStateOf<List<CounterpartyCreditLimit>>(emptyList()) }
    var limitTarget by remember { mutableStateOf<Pair<Counterparty, String>?>(null) }
    var limitAmount by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        creditLimits = vm.container.counterpartyUseCases.creditLimits()
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item {
            TcPrimaryButton(onClick = {
                name = ""; kind = CounterpartyKind.SUCURSAL; parentId = null
                showCreate = true
            }) { Text(stringResource(R.string.nueva_contraparte)) }
            Text(stringResource(R.string.las_contrapartes_clasifican_movimientos_y_deriva),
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
                    Text(cp.kind.label +
                        (parent?.let { " · ${stringResource(R.string.bajo_nombre, it.name)}" } ?: ""),
                        style = TcType.Label01)
                    // ADR-038: límite de crédito por moneda (SOCIO/cualquier
                    // contraparte con límite configurado).
                    val limits = creditLimits.filter { it.counterpartyId == cp.id }
                    if (limits.isNotEmpty()) {
                        limits.forEach { l ->
                            Text(stringResource(R.string.limite_moneda, l.currencyCode, l.limitAmount.toPlainString()),
                                style = TcType.Label01,
                                color = TcColor.TextSecondary)
                        }
                    }
                    TcTextButton(onClick = {
                        limitTarget = cp to (limits.firstOrNull()?.currencyCode ?: "USD")
                        limitAmount = limits.firstOrNull()?.limitAmount?.toPlainString() ?: ""
                    }) { Text(stringResource(R.string.limite_de_credito)) }
                }
            }
        }
        if (counterparties.isEmpty()) {
            item {
                Text(stringResource(R.string.sin_contrapartes_crea_sucursales_casas_o_socios),
                    style = TcType.Label01,
                    color = TcColor.TextSecondary)
            }
        }
    }

    if (showCreate) {
        TcAlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.nueva_contraparte)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(name, { name = it },
                        label = stringResource(R.string.nombre), singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.tipo))
                    TcContentSwitcher(
                        options = CounterpartyKind.entries.map { k -> TcSwitcherOption(k, k.label) },
                        selected = kind,
                        onSelect = { kind = it },
                    )
                    if (kind != CounterpartyKind.SUCURSAL && counterparties.any { it.kind == CounterpartyKind.SUCURSAL && it.active }) {
                        Text(stringResource(R.string.agrupar_bajo_sucursal_opcional))
                        counterparties.filter { it.kind == CounterpartyKind.SUCURSAL && it.active }
                            .forEach { s ->
                                TcSelectableTile(
                                    label = s.name,
                                    selected = parentId == s.id,
                                    onClick = { parentId = if (parentId == s.id) null else s.id },
                                )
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
                ) { Text(stringResource(R.string.crear)) }
            },
            dismissButton = { TcTextButton(onClick = { showCreate = false }) { Text(stringResource(R.string.cancelar)) } },
        )
    }

    // ADR-038: editor del límite de crédito por moneda.
    limitTarget?.let { (cp, currency) ->
        TcAlertDialog(
            onDismissRequest = { limitTarget = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text("${stringResource(R.string.limite_de_credito)} — ${cp.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text(currency, style = TcType.Label01,
                        color = TcColor.TextSecondary)
                    TcTextField(limitAmount, { limitAmount = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                        label = stringResource(R.string.monto_limite_vacio_quita),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TcTextButton(onClick = {
                    vm.run {
                        val m = limitAmount.trim().replace(',', '.')
                            .takeIf { it.isNotBlank() }
                            ?.let { Money.of(currency, it) }
                        counterpartyUC.setCreditLimit(me, cp.id, currency, m)
                        creditLimits = counterpartyUC.creditLimits()
                    }
                    limitTarget = null
                }) { Text(stringResource(R.string.guardar)) }
            },
            dismissButton = { TcTextButton(onClick = { limitTarget = null }) { Text(stringResource(R.string.cancelar)) } },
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
            TcPrimaryButton(onClick = { showCreate = true }) { Text(stringResource(R.string.nueva_moneda)) }
        }
        items(currencies, key = { it.code }) { c ->
            TcCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${c.code} — ${c.name}", style = TcType.Heading01)
                        Text(stringResource(R.string.decimales_simbolo, c.decimalPlaces, c.symbol),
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
        TcAlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.nueva_moneda)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(code, { code = it.uppercase().take(12) }, label = stringResource(R.string.codigo_ej_gbp), singleLine = true)
                    TcTextField(name, { name = it }, label = stringResource(R.string.nombre), singleLine = true)
                    TcTextField(decimals, { decimals = it.filter { ch -> ch.isDigit() } }, label = stringResource(R.string.decimales), singleLine = true)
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
                ) { Text(stringResource(R.string.crear)) }
            },
            dismissButton = { TcTextButton(onClick = { showCreate = false }) { Text(stringResource(R.string.cancelar)) } },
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
        item { TcPrimaryButton(onClick = { showCreate = true }) { Text(stringResource(R.string.nuevo_par)) } }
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
                        Text(stringResource(R.string.resumen_par_config,
                            if (it.buyEnabled) stringResource(R.string.habilitado) else stringResource(R.string.deshabilitado),
                            if (it.sellEnabled) stringResource(R.string.habilitado) else stringResource(R.string.deshabilitado),
                            it.rateIntervalMinutes),
                            style = TcType.Label01)
                    }
                    TcTextButton(onClick = {
                        val current = cfg ?: PairConfiguration(pairId = p.id)
                        windowPair = p
                        windowStart = current.depositWindowStartMinute?.let { formatMinuteOfDay(it) } ?: "09:00"
                        windowEnd = current.depositWindowEndMinute?.let { formatMinuteOfDay(it) } ?: "17:00"
                        windowZone = current.depositWindowTimeZone ?: java.time.ZoneId.systemDefault().id
                    }) { Text(stringResource(R.string.ventana_de_depositos)) }
                }
            }
        }
    }

    if (windowPair != null) {
        val startMinute = parseMinuteOfDay(windowStart)
        val endMinute = parseMinuteOfDay(windowEnd)
        val zoneValid = runCatching { java.time.ZoneId.of(windowZone) }.isSuccess
        TcAlertDialog(
            onDismissRequest = { windowPair = null },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.ventana_de_depositos)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    Text(stringResource(R.string.se_valida_la_fecha_hora_efectiva_del_movimiento))
                    TcTextField(windowStart, { windowStart = it.take(5) }, label = stringResource(R.string.desde_hh_mm), singleLine = true)
                    TcTextField(windowEnd, { windowEnd = it.take(5) }, label = stringResource(R.string.hasta_hh_mm), singleLine = true)
                    TcTextField(windowZone, { windowZone = it }, label = stringResource(R.string.zona_horaria_iana), singleLine = true)
                    Text(stringResource(R.string.una_hora_final_menor_que_la_inicial_indica_una_v),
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
                ) { Text(stringResource(R.string.guardar)) }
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
                    }) { Text(stringResource(R.string.sin_restriccion)) }
                    TcTextButton(onClick = { windowPair = null }) { Text(stringResource(R.string.cancelar)) }
                }
            },
        )
    }

    if (showCreate) {
        TcAlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.nuevo_par)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${stringResource(R.string.base_label)}: ${c.code}")
                            TcTextButton(onClick = { base = c.code }) { Text(stringResource(R.string.elegir)) }
                        }
                    }
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${stringResource(R.string.quote_label)}: ${c.code}")
                            TcTextButton(onClick = { quote = c.code }) { Text(stringResource(R.string.elegir)) }
                        }
                    }
                    Text("${stringResource(R.string.base_label)}: $base · ${stringResource(R.string.quote_label)}: $quote", style = TcType.Label01)
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = base.isNotBlank() && quote.isNotBlank() && base != quote,
                    onClick = {
                        vm.run { catalogUC.createPair(me, base, quote) }
                        showCreate = false
                    },
                ) { Text(stringResource(R.string.crear)) }
            },
            dismissButton = { TcTextButton(onClick = { showCreate = false }) { Text(stringResource(R.string.cancelar)) } },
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
    var monthlyLimitRaw by remember { mutableStateOf("") }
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
        monthlyLimitRaw = destination?.monthlyLimit?.amount?.toPlainString().orEmpty()
        showEditor = true
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        item {
            TcPrimaryButton(onClick = { openEditor(null) }) { Text(stringResource(R.string.nuevo_destino)) }
            Text(stringResource(R.string.los_destinos_se_desactivan_en_lugar_de_borrarse),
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
                    Text(listOfNotNull(
                        d.direction.label, d.institution, d.currencyCode, d.channelType.label,
                        if (d.ownerId != null) stringResource(R.string.cliente) else stringResource(R.string.casa),
                        if (d.thirdParty) stringResource(R.string.cuenta_terceros_corta) else null,
                        d.monthlyLimit?.let { stringResource(R.string.limite_mensual_mes, it.toPlainString()) },
                    ).joinToString(" · "),
                        style = TcType.Label01)
                    d.accountNumber?.let { Text("${stringResource(R.string.cuenta_label)}: $it", style = TcType.Label01) }
                    d.walletAddress?.let { Text("${stringResource(R.string.billetera_label)}: $it", style = TcType.Label01) }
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
                                context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.compartir_destino)))
                            }.onFailure { vm.notify(context.getString(R.string.no_se_pudo_compartir, it.message ?: "")) }
                        }
                    }) { Text(stringResource(R.string.compartir_tarjeta)) }
                    TcTextButton(onClick = { openEditor(d) }) { Text(stringResource(R.string.editar)) }
                    TcTextButton(onClick = {
                        vm.run { destUC.replaceWith(me, d.id) }
                    }) { Text(stringResource(R.string.rotar_cierra_vigencia_y_crea_sucesor)) }
                }
            }
        }
    }

    if (showEditor) {
        TcAlertDialog(
            onDismissRequest = { showEditor = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(if (editing == null) stringResource(R.string.nuevo_destino) else stringResource(R.string.editar_destino)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(label, { label = it }, label = stringResource(R.string.etiqueta), singleLine = true)
                    TcTextField(institution, { institution = it }, label = stringResource(R.string.institucion), singleLine = true)
                    Text(stringResource(R.string.moneda))
                    currencies.filter { it.enabled }.forEach { curr ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = currency == curr.code, onClick = { currency = curr.code })
                            Text(curr.code)
                        }
                    }
                    Text(stringResource(R.string.canal))
                    TcContentSwitcher(
                        options = ChannelType.entries.map { t -> TcSwitcherOption(t, t.label) },
                        selected = channel,
                        onSelect = { channel = it },
                    )
                    TcTextField(holder, { holder = it }, label = stringResource(R.string.titular_opcional), singleLine = true)
                    TcTextField(account, { account = it }, label = stringResource(R.string.cuenta_bancaria), singleLine = true)
                    TcTextField(wallet, { wallet = it }, label = stringResource(R.string.direccion_de_billetera), singleLine = true)
                    TcTextField(qr, { qr = it }, label = stringResource(R.string.payload_qr), singleLine = true)
                    Text(stringResource(R.string.verificacion))
                    TcContentSwitcher(
                        options = VerificationMethod.entries.map { m -> TcSwitcherOption(m, m.label) },
                        selected = verification,
                        onSelect = { verification = it },
                    )
                    Text(stringResource(R.string.sentido_del_canal))
                    TcContentSwitcher(
                        options = DestinationDirection.entries.map { d -> TcSwitcherOption(d, d.label) },
                        selected = direction,
                        onSelect = { direction = it },
                    )
                    if (direction == DestinationDirection.PAGO) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TcCheckbox(checked = thirdParty, onCheckedChange = { thirdParty = it })
                            Text(stringResource(R.string.cuenta_de_terceros_exige_autorizacion_por_operac),
                                style = TcType.Label01)
                        }
                    }
                    TcTextField(validUntilRaw, { validUntilRaw = it.filter(Char::isDigit) },
                        label = stringResource(R.string.vence_epoch_ms_opcional), singleLine = true)
                    TcTextField(monthlyLimitRaw, {
                        monthlyLimitRaw = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }
                    }, label = stringResource(R.string.limite_mensual_moneda, currency), singleLine = true)
                }
            },
            confirmButton = {
                TcTextButton(
                    enabled = label.isNotBlank() && institution.isNotBlank() &&
                        currencies.any { it.enabled && it.code == currency } &&
                        (validUntilRaw.isBlank() || (validUntilRaw.toLongOrNull() ?: 0L) > System.currentTimeMillis()) &&
                        (monthlyLimitRaw.isBlank() ||
                            Money.parseOrNull(currency, monthlyLimitRaw.replace(',', '.')) != null),
                    onClick = {
                        val validUntil = validUntilRaw.toLongOrNull()
                        val parsedLimit = monthlyLimitRaw.trim().takeIf { it.isNotBlank() }
                            ?.let { Money.parseOrNull(currency, it.replace(',', '.')) }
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
                                    monthlyLimit = parsedLimit,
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
                                    monthlyLimit = parsedLimit,
                                    clearMonthlyLimit = parsedLimit == null,
                                )
                            }
                        }
                        showEditor = false
                    },
                ) { Text(stringResource(R.string.guardar)) }
            },
            dismissButton = { TcTextButton(onClick = { showEditor = false }) { Text(stringResource(R.string.cancelar)) } },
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
            contentDescription = stringResource(R.string.codigo_qr_del_destino),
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
        ?: error(context.getString(R.string.destino_sin_datos_qr))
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
    canvas.drawText(context.getString(R.string.moneda) + ": " + destination.currencyCode, 48f, 180f, bodyPaint)
    destination.accountHolder?.let {
        canvas.drawText(context.getString(R.string.titular_2) + ": " + it.take(28), 48f, 222f, bodyPaint)
    }
    // Vigencia del canal y tasa vigente.
    val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    val vigencia = context.getString(R.string.vigente_desde_fecha, fmt.format(Date(destination.validFrom))) +
        " · " + (destination.validUntil?.let {
            context.getString(R.string.hasta_fecha, fmt.format(Date(it)))
        } ?: context.getString(R.string.vigencia_abierta))
    canvas.drawText(vigencia.take(46), 48f, 264f, bodyPaint)
    rateText?.let { canvas.drawText(it.take(46), 48f, 306f, bodyPaint) }
    val qr = generateQrBitmap(payload, 420)
    canvas.drawBitmap(qr, 150f, 340f, Paint(Paint.ANTI_ALIAS_FLAG))
    destination.accountNumber?.let {
        canvas.drawText(context.getString(R.string.cuenta_label) + ": " + it.take(30), 48f, 760f, bodyPaint)
    }
    destination.walletAddress?.let {
        canvas.drawText(context.getString(R.string.billetera_label) + ": " + it.take(30), 48f, 810f, bodyPaint)
    }
    canvas.drawText(context.getString(R.string.app_name), 48f, 860f, bodyPaint)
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

    TcSection(title = stringResource(R.string.parametros)) {
                TcCard {

        TcTextField(hours, { hours = it.filter { c -> c.isDigit() } },
            label = stringResource(R.string.expiracion_de_operacion_horas_vacio_sin_expiraci),
            singleLine = true, modifier = Modifier.fillMaxWidth())
        TcTextField(closingTime, { closingTime = it.take(5) },
            label = stringResource(R.string.cierre_de_caja_hh_mm_utc_vacio_sin_programar),
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.modo_de_redondeo), style = TcType.Label01)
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
        }) { Text(stringResource(R.string.guardar)) }
    
                }
            }
}

// ── Mis destinos de pago (cliente) ───────────────────────────────────

/**
 * Destinos de pago propios del cliente: crea, edita y desactiva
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
        // El título de la pantalla ya lo muestra la barra superior.
        item {
            Text(stringResource(R.string.cuentas_donde_la_casa_te_deposita_el_dinero_de_t),
                style = TcType.Label01,
                color = TcColor.TextSecondary)
            Spacer(Modifier.height(TcSpacing.Space02))
            TcPrimaryButton(onClick = { openEditor(null) }) { Text(stringResource(R.string.agregar_destino_de_pago)) }
        }
        if (mine.isEmpty()) {
            item {
                Text(stringResource(R.string.aun_no_tienes_destinos_propios_puedes_usar_los_d),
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
                            label = if (d.active) stringResource(R.string.activo) else stringResource(R.string.inactivo),
                            color = if (d.active) TcColor.Success else TcColor.TextSecondary,
                        )
                    }
                    Text("${d.institution} · ${d.currencyCode} · ${d.channelType.label}",
                        style = TcType.Label01)
                    d.accountNumber?.let { Text("${stringResource(R.string.cuenta_label)}: $it", style = TcType.Label01) }
                    d.walletAddress?.let { Text("${stringResource(R.string.billetera_label)}: $it", style = TcType.Label01) }
                    Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                        TcTextButton(onClick = { openEditor(d) }) { Text(stringResource(R.string.editar)) }
                        if (d.active) {
                            TcTextButton(onClick = {
                                vm.run { destUC.deactivateOwn(me, d.id) }
                            }) { Text(stringResource(R.string.desactivar)) }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        TcAlertDialog(
            onDismissRequest = { showEditor = false },
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(if (editing == null) stringResource(R.string.nuevo_destino_de_pago) else stringResource(R.string.editar_destino)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcTextField(label, { label = it }, label = stringResource(R.string.etiqueta), singleLine = true)
                    TcTextField(institution, { institution = it },
                        label = stringResource(R.string.tu_banco_o_billetera), singleLine = true)
                    Text(stringResource(R.string.moneda))
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = currency == c.code, onClick = { currency = c.code })
                            Text(c.code)
                        }
                    }
                    Text(stringResource(R.string.canal))
                    TcContentSwitcher(
                        options = ChannelType.entries.map { t -> TcSwitcherOption(t, t.label) },
                        selected = channel,
                        onSelect = { channel = it },
                    )
                    TcTextField(holder, { holder = it }, label = stringResource(R.string.titular_2), singleLine = true)
                    TcTextField(account, { account = it }, label = stringResource(R.string.cuenta_bancaria), singleLine = true)
                    TcTextField(wallet, { wallet = it }, label = stringResource(R.string.direccion_de_billetera), singleLine = true)
                    TcTextField(qr, { qr = it }, label = stringResource(R.string.payload_qr), singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TcCheckbox(checked = isDefault, onCheckedChange = { isDefault = it })
                        Text(stringResource(R.string.usar_como_destino_predeterminado))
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
                ) { Text(stringResource(R.string.guardar)) }
            },
            dismissButton = { TcTextButton(onClick = { showEditor = false }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

