package com.tucambio.app.domain.service

import com.tucambio.app.domain.model.*

/**
 * Evaluador de disponibilidad por dimensión (spec §28, G-MON-04/PR-10).
 *
 * No bloquea la creación: devuelve las razones por las que una operación
 * podría no poder tasarse o liquidarse. La política de bloqueo/aviso sigue
 * pendiente de decisión de negocio (D05/P19/P20); por defecto se avisa.
 */
object AvailabilityEvaluator {

    enum class Dimension(val label: String) {
        MONEDA("Moneda"),
        PAR("Par"),
        DIRECCION("Dirección"),
        MONTO("Monto"),
        TASA_VIGENTE("Tasa vigente"),
        DESTINO("Destino de pago"),
        VENTANA_DEPOSITO("Ventana de depósito"),
    }

    data class Issue(val dimension: Dimension, val reason: String)

    data class Input(
        val type: CommercialType,
        val sourceCurrency: Currency?,
        val targetCurrency: Currency?,
        val pair: CurrencyPair?,
        val pairConfiguration: PairConfiguration?,
        val rate: ExchangeRate?,
        val hasCompatibleDestination: Boolean,
        val requestedAmount: Money?,
        val now: Long,
    )

    /** Problemas encontrados; lista vacía = disponible en todas las dimensiones. */
    fun evaluate(input: Input): List<Issue> {
        val issues = mutableListOf<Issue>()

        if (input.sourceCurrency == null || !input.sourceCurrency.enabled) {
            issues += Issue(Dimension.MONEDA, "La moneda origen no existe o está deshabilitada")
        }
        if (input.targetCurrency == null || !input.targetCurrency.enabled) {
            issues += Issue(Dimension.MONEDA, "La moneda destino no existe o está deshabilitada")
        }

        val pair = input.pair
        if (pair == null) {
            issues += Issue(Dimension.PAR, "El par no existe")
        } else {
            if (!pair.enabled) issues += Issue(Dimension.PAR, "El par está deshabilitado")
            val cfg = input.pairConfiguration
            if (cfg != null && !cfg.enabled) {
                issues += Issue(Dimension.PAR, "La configuración del par está deshabilitada")
            }
            val directionEnabled = when (input.type) {
                CommercialType.COMPRA -> (cfg?.buyEnabled ?: pair.buyEnabled)
                CommercialType.VENTA -> (cfg?.sellEnabled ?: pair.sellEnabled)
            }
            if (!directionEnabled) {
                issues += Issue(Dimension.DIRECCION, "La dirección ${input.type.label} está deshabilitada")
            }
        }

        input.requestedAmount?.let { amount ->
            val cfg = input.pairConfiguration
            cfg?.minOperationAmount?.let {
                if (amount < it) issues += Issue(Dimension.MONTO,
                    "Por debajo del mínimo ${it.toPlainString()} ${it.currencyCode}")
            }
            cfg?.maxOperationAmount?.let {
                if (amount > it) issues += Issue(Dimension.MONTO,
                    "Por encima del máximo ${it.toPlainString()} ${it.currencyCode}")
            }
        }

        if (input.rate == null) {
            issues += Issue(Dimension.TASA_VIGENTE, "No hay tasa vigente para el par")
        }
        if (!input.hasCompatibleDestination) {
            issues += Issue(Dimension.DESTINO,
                "No hay un destino de pago activo compatible con la moneda destino")
        }
        input.pairConfiguration?.let { cfg ->
            if (!cfg.isWithinDepositWindow(input.now)) {
                issues += Issue(Dimension.VENTANA_DEPOSITO, "Fuera de la ventana de depósitos configurada")
            }
        }

        return issues
    }
}
