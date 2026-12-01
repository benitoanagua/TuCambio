package com.tucambio.app.ui.snapshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.components.*
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcTheme
import com.tucambio.app.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.Instant

/**
 * Regresión visual de componentes Tc* sin emulador: Robolectric +
 * Compose UI test + Roborazzi. Los golden files viven en
 * `app/build/roborazzi/goldens/`; se graban con `visualRecord` y se
 * verifican con `visualVerify` / `visualCompare` (nunca se versionan).
 *
 * `setContent` solo puede invocarse una vez por test, por eso cada
 * captura es un @Test independiente. Todos los fixtures son
 * deterministas: marcas de tiempo fijas, nombres estables y sin datos
 * aleatorios ni APIs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ComponentSnapshotsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    // Instante fijo: 2026-01-15T12:00:00Z — nunca la hora actual.
    private val fixedNow = Instant.parse("2026-01-15T12:00:00Z").toEpochMilli()

    private fun snap(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        composeTestRule.setContent {
            TcTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                Column(
                    Modifier.fillMaxWidth().padding(TcSpacing.Space05),
                    verticalArrangement = Arrangement.spacedBy(TcSpacing.Space05),
                ) { content() }
            }
        }
        composeTestRule.onRoot().captureRoboImage("$name.png")
    }

    // ── Fixtures deterministas ────────────────────────────────────────

    private fun operation(status: OperationStatus = OperationStatus.EN_VERIFICACION) = Operation(
        id = "op-snap-0001",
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
        ownerId = "user-demo",
        createdBy = "user-demo",
        createdAt = fixedNow - 3_600_000,
        updatedAt = fixedNow - 1_800_000,
        expiresAt = null,
        cancelReason = null,
        rejectReason = null,
        idempotencyKey = "snap-op-1",
    )

    private fun movement(status: MovementStatus = MovementStatus.DECLARADO) = Movement(
        id = "mov-snap-0001",
        currencyCode = "USD",
        amount = Money("USD", BigDecimal("100.00")),
        direction = MovementDirection.INGRESO,
        effectiveAt = fixedNow - 3_600_000,
        institution = "Banco Demo",
        reference = "TRF-2026-001",
        accountLabel = null,
        operationId = "op-snap-0001",
        operationRole = MovementOperationRole.ORIGEN,
        status = status,
        verifiedAt = null,
        verifiedBy = null,
        notes = "Depósito en ventanilla",
        createdBy = "user-demo",
        createdAt = fixedNow - 3_600_000,
        idempotencyKey = "snap-mov-1",
        counterpartyName = "Cliente Demo",
    )

    private fun rate() = ExchangeRate(
        id = "rate-snap-1",
        pairId = "pair-usd-bob",
        buy = BigDecimal("6.90"),
        sell = BigDecimal("7.10"),
        validFrom = fixedNow - 7_200_000,
        validUntil = null,
        publishedAt = fixedNow - 7_200_000,
        publishedBy = "admin-demo",
    )

    private val buttonsContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
            TcPrimaryButton(onClick = {}) { Text("Acción primaria") }
            TcSecondaryButton(onClick = {}) { Text("Acción secundaria") }
            TcDangerButton(onClick = {}) { Text("Acción destructiva") }
            TcTextButton(onClick = {}) { Text("Enlace de texto") }
        }
    }

    private val fieldsChipsContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
            TcTextField(value = "USD", onValueChange = {}, label = "Moneda")
            TcTextField(value = "100.50", onValueChange = {}, label = "Monto", isError = true)
            Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                TcFilterChip(selected = true, onClick = {}, label = "Compra")
                TcFilterChip(selected = false, onClick = {}, label = "Venta")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
                TcStatusChip(label = "En verificación", color = TcColor.Info)
                TcStatusChip(label = "Finalizada", color = TcColor.Success)
            }
        }
    }

    private val domainCardsContent: @Composable () -> Unit = {
        TcOperationCard(operation(), onClick = {})
        TcMovementCard(movement(), onClick = {})
        TcRateCard(rate = rate(), pairLabel = "USD → BOB", vigente = true)
        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
            OutboxStatus.entries.forEach { TcSyncChip(status = it) }
        }
    }

    // ── Capturas: botones ────────────────────────────────────────────

    @Test fun `buttons light`() = snap("components/buttons_light", content = buttonsContent)
    @Test fun `buttons dark`() = snap("components/buttons_dark", dark = true, content = buttonsContent)

    // ── Capturas: campos y chips ─────────────────────────────────────

    @Test fun `fields and chips light`() = snap("components/fields_chips_light", content = fieldsChipsContent)
    @Test fun `fields and chips dark`() = snap("components/fields_chips_dark", dark = true, content = fieldsChipsContent)

    // ── Capturas: tarjetas de dominio ────────────────────────────────

    @Test fun `domain cards light`() = snap("components/domain_cards_light", content = domainCardsContent)
    @Test fun `domain cards dark`() = snap("components/domain_cards_dark", dark = true, content = domainCardsContent)

    // ── Capturas: estados ────────────────────────────────────────────

    @Test fun `state empty light`() = snap("components/state_empty_light") {
        TcStatePanel(
            state = TcContentState.Empty,
            title = "Sin operaciones",
            message = "Todavía no hay operaciones registradas.",
        )
    }

    @Test fun `state empty dark`() = snap("components/state_empty_dark", dark = true) {
        TcStatePanel(
            state = TcContentState.Empty,
            title = "Sin operaciones",
            message = "Todavía no hay operaciones registradas.",
        )
    }

    @Test fun `state error light`() = snap("components/state_error_light") {
        TcStatePanel(
            state = TcContentState.Error,
            title = "Error de carga",
            message = "No se pudieron cargar las tasas. Reintenta.",
            action = { TcSecondaryButton(onClick = {}) { Text("Reintentar") } },
        )
    }

    @Test fun `state loading light`() = snap("components/state_loading_light") {
        TcStatePanel(state = TcContentState.Loading, title = "Cargando…")
    }

    // ── Capturas: banner offline ─────────────────────────────────────

    @Test fun `offline banner`() = snap("components/offline_banner") {
        TcOfflineBanner(visible = true)
    }
}
