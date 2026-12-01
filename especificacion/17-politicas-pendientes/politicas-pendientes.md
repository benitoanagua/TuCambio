# 44. Políticas todavía abiertas

Y aquí hacemos una separación muy importante: **no debemos inventarlas todavía**.

Quedan pendientes de decisión:

| IDPolítica pendiente |                                            |
| -------------------- | ------------------------------------------ |
| ~~P01~~              | ~~Diferencia por depósito inferior~~ → resuelta por ADR-035: incidencia y bloqueo; avance solo por VERIFICAR con motivo aplicando la tasa al monto verificado |
| ~~P02~~              | ~~Diferencia por depósito superior~~ → idem P01 (ADR-035) |
| P03                  | Quién absorbe comisiones                   |
| P04                  | Redondeo exacto                            |
| P05                  | Mínimo por operación                       |
| P06                  | Máximo por operación                       |
| P07                  | Límites acumulados                         |
| P08                  | Período de límites acumulados              |
| P09                  | Tiempo de expiración                       |
| P10                  | Existencia de tasas especiales             |
| P11                  | Jerarquía de tasas especiales              |
| P12                  | Movimientos externos no asociados          |
| P13                  | Pago de destino insuficiente               |
| P14                  | Pago de destino excesivo                   |
| P15                  | Cancelación después del depósito           |
| P16                  | Devolución/corrección después del depósito |
| P17                  | Formatos de comprobante aceptados          |
| P18                  | Datos obligatorios del comprobante         |
| ~~P19~~              | ~~Depósito durante suspensión~~ → resuelta por ADR-035: incidencia CANAL_NO_DISPONIBLE, sin avance |
| ~~P20~~              | ~~Depósito durante ausencia de tasa~~ → resuelta por ADR-035: incidencia SIN_TASA_APLICABLE, la operación no avanza |
| ~~P21~~              | ~~Existencia de huecos entre tasas~~ → resuelta por ADR-035: hueco = ausencia de tasa (P20), nunca se interpola |
| P22                  | Expiración de la etapa de liquidación      |

---
