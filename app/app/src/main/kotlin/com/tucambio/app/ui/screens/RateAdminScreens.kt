package com.tucambio.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.*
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

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Tasas", style = MaterialTheme.typography.headlineSmall) }
        item {
            SectionCard("Par") {
                pairs.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.baseCurrencyCode} → ${p.quoteCurrencyCode}", style = MaterialTheme.typography.bodyLarge)
                        if (p.enabled) Text("habilitado", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                        RadioButton(selected = selectedPair?.id == p.id, onClick = { selectedPairId = p.id })
                    }
                }
            }
        }
        item {
            SectionCard("Historial de tasas (${rates.size})") {
                val now = System.currentTimeMillis()
                rates.sortedByDescending { it.validFrom }.forEach { r ->
                    val vigente = r.isValidAt(now)
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Compra ${r.buy.toPlainString()} · Venta ${r.sell.toPlainString()}",
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${formatInstant(r.validFrom)} → ${r.validUntil?.let { formatInstant(it) } ?: "abierta"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (vigente) StatusChip("ACTIVA", "Vigente")
                    }
                }
                if (rates.isEmpty()) Text("Sin tasas publicadas para este par", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            if (me.can(Capability.GESTIONAR_TASAS) && selectedPair != null) {
                Button(onClick = { showPublish = true }, modifier = Modifier.fillMaxWidth()) {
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
        title = { Text("Publicar tasa — ${pair.baseCurrencyCode}/${pair.quoteCurrencyCode}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(buy, { buy = it }, label = { Text("Tasa compra (base→quote)") }, singleLine = true)
                OutlinedTextField(sell, { sell = it }, label = { Text("Tasa venta (quote→base)") }, singleLine = true)
                Text("Vigente desde: ${fmt.format(Date(validFrom))}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { validFrom -= 3_600_000L }) { Text("-1h") }
                    TextButton(onClick = { validFrom = System.currentTimeMillis() }) { Text("Ahora") }
                    TextButton(onClick = { validFrom += 3_600_000L }) { Text("+1h") }
                }
                Text("La publicación cierra la ventana abierta previa (historial inmutable).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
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
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ── Administración ───────────────────────────────────────────────────

@Composable
fun AdminScreen(vm: AppViewModel) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val me = profile ?: return
    if (!me.can(Capability.ADMINISTRAR)) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Se requiere capacidad de administración")
        }
        return
    }

    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Monedas", "Pares", "Destinos", "Ajustes")

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Administración", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        TabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
        }
        Spacer(Modifier.height(8.dp))
        when (tab) {
            0 -> CurrenciesAdmin(vm)
            1 -> PairsAdmin(vm)
            2 -> DestinationsAdmin(vm)
            3 -> SettingsAdmin(vm)
        }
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

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = { showCreate = true }) { Text("Nueva moneda") }
        }
        items(currencies, key = { it.code }) { c ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${c.code} — ${c.name}", style = MaterialTheme.typography.titleSmall)
                        Text("${c.decimalPlaces} decimales · ${c.symbol}",
                            style = MaterialTheme.typography.bodySmall)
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
            title = { Text("Nueva moneda") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(code, { code = it.uppercase().take(12) }, label = { Text("Código (ej. GBP)") }, singleLine = true)
                    OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true)
                    OutlinedTextField(decimals, { decimals = it.filter { ch -> ch.isDigit() } }, label = { Text("Decimales") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = code.length >= 3 && name.isNotBlank() && decimals.toIntOrNull() != null,
                    onClick = {
                        vm.run {
                            catalogUC.createCurrency(me, com.tucambio.app.domain.model.Currency(code, name, "", decimals.toInt()))
                        }
                        showCreate = false
                    },
                ) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancelar") } },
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
    val currencies by vm.currencies.collectAsStateWithLifecycle()

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { showCreate = true }) { Text("Nuevo par") } }
        items(pairs, key = { it.id }) { p ->
            val cfg = configs.firstOrNull { it.pairId == p.id }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.baseCurrencyCode} → ${p.quoteCurrencyCode}", style = MaterialTheme.typography.titleSmall)
                        Switch(checked = p.enabled, onCheckedChange = {
                            vm.run { catalogUC.setPairEnabled(me, p.id, it) }
                        })
                    }
                    cfg?.let {
                        Text("Compra ${if (it.buyEnabled) "on" else "off"} · Venta ${if (it.sellEnabled) "on" else "off"} · intervalo ${it.rateIntervalMinutes}min",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Nuevo par") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Base: ${c.code}")
                            TextButton(onClick = { base = c.code }) { Text("elegir") }
                        }
                    }
                    currencies.filter { it.enabled }.forEach { c ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Quote: ${c.code}")
                            TextButton(onClick = { quote = c.code }) { Text("elegir") }
                        }
                    }
                    Text("Base: $base · Quote: $quote", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = base.isNotBlank() && quote.isNotBlank() && base != quote,
                    onClick = {
                        vm.run { catalogUC.createPair(me, base, quote) }
                        showCreate = false
                    },
                ) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun DestinationsAdmin(vm: AppViewModel) {
    val destinations by vm.destinations.collectAsStateWithLifecycle()
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    var showCreate by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    var institution by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("USD") }
    var account by remember { mutableStateOf("") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Button(onClick = { showCreate = true }) { Text("Nuevo destino") } }
        items(destinations, key = { it.id }) { d ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(d.label, style = MaterialTheme.typography.titleSmall)
                        Switch(checked = d.active, onCheckedChange = {
                            vm.run { destUC.setActive(me, d.id, it) }
                        })
                    }
                    Text("${d.institution} · ${d.currencyCode} · ${d.channelType.label}",
                        style = MaterialTheme.typography.bodySmall)
                    d.accountNumber?.let { Text("Cuenta: $it", style = MaterialTheme.typography.bodySmall) }
                    d.walletAddress?.let { Text("Billetera: $it", style = MaterialTheme.typography.bodySmall) }
                    d.qrPayload?.let { Text("QR: $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Nuevo destino") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(label, { label = it }, label = { Text("Etiqueta") }, singleLine = true)
                    OutlinedTextField(institution, { institution = it }, label = { Text("Institución") }, singleLine = true)
                    OutlinedTextField(account, { account = it }, label = { Text("N° cuenta / billetera / QR") }, singleLine = true)
                    Text("Moneda:", style = MaterialTheme.typography.bodySmall)
                    currencies.filter { it.enabled }.forEach { c ->
                        Row {
                            RadioButton(selected = currency == c.code, onClick = { currency = c.code })
                            Text(c.code)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = label.isNotBlank() && institution.isNotBlank(),
                    onClick = {
                        vm.run {
                            destUC.create(
                                actor = me, label = label, institution = institution,
                                currencyCode = currency, channelType = ChannelType.BANK_TRANSFER,
                                accountHolder = null, accountNumber = account,
                                walletAddress = null, qrPayload = null,
                                verificationMethod = VerificationMethod.MANUAL,
                                validFrom = System.currentTimeMillis(), validUntil = null,
                            )
                        }
                        showCreate = false
                    },
                ) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SettingsAdmin(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val me = vm.profile.collectAsStateWithLifecycle().value ?: return
    var hours by remember { mutableStateOf(settings.operationExpirationHours.toString()) }
    var rounding by remember { mutableStateOf(settings.roundingModeName) }

    SectionCard("Parámetros") {
        OutlinedTextField(hours, { hours = it.filter { c -> c.isDigit() } },
            label = { Text("Expiración de operación (horas)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Text("Modo de redondeo:", style = MaterialTheme.typography.bodySmall)
        listOf("HALF_EVEN", "HALF_UP", "DOWN").forEach { mode ->
            Row {
                RadioButton(selected = rounding == mode, onClick = { rounding = mode })
                Text(mode)
            }
        }
        Button(onClick = {
            vm.run {
                catalogUC.updateSettings(me) {
                    it.copy(
                        operationExpirationHours = hours.toLongOrNull() ?: it.operationExpirationHours,
                        roundingModeName = rounding,
                    )
                }
            }
        }) { Text("Guardar") }
    }
}
