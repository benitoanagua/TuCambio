# Plan UAT (aceptación de usuario)

Guía de aceptación funcional previa a producción. Cada escenario tiene
su E2E automatizado donde corresponde (docs/testing/e2e-flows.md).

## Flujos principales

| # | Escenario | Resultado esperado |
|---|---|---|
| 1 | Operación COMPRA completa: cotización vigente → depósito del socio → confirmación → pago | Tasas correctas, movimientos en ambas monedas, cierre con evidencia |
| 2 | Operación VENTA completa, simétrica | Ídem con sentidos invertidos |
| 3 | Depósito con monto distinto al esperado | Incidencia `DIFERENCIA_MONTO`, operación bloqueada hasta `acceptAmountDifference` |
| 4 | Comprobante subido | Notificación "comprobante recibido" al operador y cliente |
| 5 | Comprobante sin nombre de remitente (OCR) | Campo opcional visible con aviso condicional |
| 6 | Canal/destino deshabilitado | Operación rechazada con `CANAL_NO_DISPONIBLE`; al reactivar, notificación |
| 7 | Transferencia tardía (fuera de ventana) | Cotización correcta por fecha/hora del comprobante; incidencia si no aplica |
| 8 | Confirmación repetida del mismo pago | Idempotente: no duplica movimientos ni incidencias |
| 9 | Conciliación de depósito | Movimiento conciliado contra cuenta/destino correcto en su moneda |
| 10 | Liquidación de venta con QR de la moneda correcta | El QR declara moneda; el pago usa `monedaRecepcion` |

## Caja y auditoría

| # | Escenario | Resultado esperado |
|---|---|---|
| 11 | Cierre de caja preliminar y reapertura dentro de la ventana (30 min) | Reapertura solo por rol autorizado; siguiente cierre recalcula |
| 12 | Límite de crédito de contraparte excedido | Incidencia `LIMITE_CREDITO_EXCEDIDO` informativa, sin bloqueo |
| 13 | Compartir tarjeta de tasa | Imagen con tasa, vigencia y datos de depósito por dirección |

## No funcional

- Temas claro/oscuro legibles en todos los flujos.
- `qualityGate` verde: tests, cobertura, higiene, ADR.
- Asserts Supabase y concurrencia en verde sobre la base desechable.
