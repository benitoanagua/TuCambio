package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tucambio.app.domain.model.CommercialType
import com.tucambio.app.domain.model.ExchangeRate
import com.tucambio.app.domain.model.Money
import com.tucambio.app.domain.model.Movement
import com.tucambio.app.domain.model.MovementDirection
import com.tucambio.app.domain.model.MovementOperationRole
import com.tucambio.app.domain.model.MovementStatus
import com.tucambio.app.domain.model.Operation
import com.tucambio.app.domain.model.OperationStatus
import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.model.OutboxStatus
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcTheme
import com.tucambio.app.ui.theme.ThemeMode
import com.tucambio.app.ui.theme.TcType
import com.tucambio.app.ui.layout.TcSection
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

// ── Datos de muestra ────────────────────────────────────────────────

private fun previewNow() = System.currentTimeMillis()

private fun previewOperation(status: OperationStatus = OperationStatus.EN_VERIFICACION) = Operation(
    id = "op-preview-0001",
    type = CommercialType.COMPRA,
    pairId = "pair-usd-bob",
    sourceCurrencyCode = "USD",
    targetCurrencyCode = "BOB",
    requestedAmount = Money("USD", BigDecimal("100.00")),
    estimatedTargetAmount = Money("BOB", BigDecimal("690.00")),
    estimateRateId = null,
    appliedRateId = null,
    appliedRateValue = null,
    appliedRateAt = null,
    sourceMovementId = null,
    destinationMovementId = null,
    destinationId = null,
    destinationSnapshot = null,
    finalTargetAmount = Money("BOB", BigDecimal("695.50")),
    status = status,
    ownerId = "user-preview",
    createdBy = "user-preview",
    createdAt = previewNow(),
    updatedAt = previewNow(),
    expiresAt = null,
    cancelReason = null,
    rejectReason = null,
    idempotencyKey = "preview-op-1",
)

private fun previewMovement(status: MovementStatus = MovementStatus.DECLARADO) = Movement(
    id = "mov-preview-0001",
    currencyCode = "USD",
    amount = Money("USD", BigDecimal("100.00")),
    direction = MovementDirection.INGRESO,
    effectiveAt = previewNow(),
    institution = "Banco de prueba",
    reference = "TRF-2024-001",
    accountLabel = null,
    operationId = "op-preview-0001",
    operationRole = MovementOperationRole.ORIGEN,
    status = status,
    verifiedAt = null,
    verifiedBy = null,
    notes = "Depósito en ventanilla",
    createdBy = "user-preview",
    createdAt = previewNow(),
    idempotencyKey = "preview-mov-1",
    counterpartyName = "Cliente ejemplo",
)

private fun previewRate() = ExchangeRate(
    id = "rate-preview-1",
    pairId = "pair-usd-bob",
    buy = BigDecimal("6.90"),
    sell = BigDecimal("7.10"),
    validFrom = previewNow() - TimeUnit.HOURS.toMillis(2),
    validUntil = null,
    publishedAt = previewNow() - TimeUnit.HOURS.toMillis(2),
    publishedBy = "admin-preview",
)

private fun previewOutbox(status: OutboxStatus) = OutboxEntry(
    id = "out-preview-1",
    commandType = "create-operation",
    endpoint = "/operations",
    payloadJson = "{}",
    idempotencyKey = "preview-out-1",
    organizationId = null,
    status = status,
    attempts = 1,
    lastError = if (status == OutboxStatus.FAILED) "HTTP 500" else null,
    createdAt = previewNow(),
    updatedAt = previewNow(),
)

@Composable
private fun PreviewBox(content: @Composable () -> Unit) {
    TcTheme(themeMode = ThemeMode.SYSTEM) {
        Column(
            Modifier.fillMaxWidth().padding(TcSpacing.Space05),
            verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
            content = { content() },
        )
    }
}

// ── Componentes base ────────────────────────────────────────────────

@Preview(name = "Botones (Light)", showBackground = true)
@Composable
private fun ButtonsLightPreview() = PreviewBox {
    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        TcPrimaryButton(onClick = {}) { Text("Acción primaria") }
        TcSecondaryButton(onClick = {}) { Text("Acción secundaria") }
        TcDangerButton(onClick = {}) { Text("Acción destructiva") }
        TcTextButton(onClick = {}) { Text("Enlace de texto") }
    }
}

@Preview(name = "Botones (Dark)", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ButtonsDarkPreview() = ButtonsLightPreview()

@Preview(name = "Campos y chips (Light)", showBackground = true)
@Composable
private fun FieldsChipsLightPreview() = PreviewBox {
    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
        TcTextField(value = "USD", onValueChange = {}, label = "Moneda")
        TcTextField(value = "100.50", onValueChange = {}, label = "Monto", isError = true)
        Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
            TcFilterChip(selected = true, onClick = {}, label = "Compra")
            TcFilterChip(selected = false, onClick = {}, label = "Venta")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
            TcStatusChip(label = "En verificación", color = com.tucambio.app.ui.theme.TcColor.Info)
            TcStatusChip(label = "Finalizada", color = com.tucambio.app.ui.theme.TcColor.Success)
        }
    }
}

@Preview(name = "Campos y chips (Dark)", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FieldsChipsDarkPreview() = FieldsChipsLightPreview()

@Preview(name = "Sección y KV (Light)", showBackground = true)
@Composable
private fun SectionKvLightPreview() = PreviewBox {
    TcSection(title = "Detalle") {
        com.tucambio.app.ui.components.TcCard {
            TcKvRow("Tipo", "Compra")
            TcKvRow("Origen", "USD (100.00)")
            TcKvRow("Destino", "BOB")
        }
    }
}

@Preview(name = "Sección y KV (Dark)", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SectionKvDarkPreview() = SectionKvLightPreview()

// ── Componentes de dominio ──────────────────────────────────────────

@Preview(name = "Tarjetas de dominio (Light)", showBackground = true)
@Composable
private fun DomainCardsLightPreview() = PreviewBox {
    TcOperationCard(previewOperation(), onClick = {})
    TcMovementCard(previewMovement(), onClick = {})
    TcRateCard(rate = previewRate(), pairLabel = "USD → BOB", vigente = true)
    Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
        TcSyncChip(status = OutboxStatus.PENDING)
        TcSyncChip(status = OutboxStatus.SENT)
        TcSyncChip(status = OutboxStatus.FAILED)
        TcSyncChip(status = OutboxStatus.BLOCKED)
        TcSyncChip(status = OutboxStatus.DISCARDED)
    }
}

@Preview(name = "Tarjetas de dominio (Dark)", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DomainCardsDarkPreview() = DomainCardsLightPreview()

@Preview(name = "Estado vacío (Light)", showBackground = true)
@Composable
private fun EmptyStateLightPreview() = PreviewBox {
    TcStatePanel(
        state = TcContentState.Empty,
        title = "Sin operaciones",
        message = "Todavía no hay operaciones registradas.",
    )
}

@Preview(name = "Estado vacío (Dark)", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EmptyStateDarkPreview() = EmptyStateLightPreview()
