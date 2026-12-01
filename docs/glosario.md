# Glosario

Términos del dominio TuCambio.

| Término | Definición |
|---|---|
| **Operación** | Transacción de cambio entre dos monedas (COMPRA/VENTA) con evidencia de ambos lados |
| **Movimiento** | Hecho financiero individual (ingreso/egreso) en una moneda; unidad de conciliación |
| **Evidencia** | Comprobante (imagen) que respalda un movimiento; puede venir de OCR |
| **Tasa vigente** | Cotización activa de un par moneda×dirección en una ventana temporal |
| **Par / CurrencyPair** | Par de monedas operable; `enabled` actúa como interruptor |
| **Destino / Canal** | Cuenta o medio de cobro/pago; tiene bandera `activo` y notifica al cambiar |
| **Contraparte** | Socio o cliente con el que se opera; puede tener límite de crédito por moneda |
| **Cuenta corriente** | Exposición neta de la contraparte; "en contra" = pagos a su favor menos cobros |
| **Incidencia** | Problema registrado sobre un hecho (duplicado, diferencia de monto, límite excedido…); no reemplaza el hecho |
| **Cierre de caja** | Agregado diario por organización con ventana de reapertura acotada |
| **Outbox** | Cola local de comandos pendientes de sincronizar; idempotente por clave |
| **Tarjeta de tasa** | Imagen compartible con tasa, vigencia y datos de depósito de un par/dirección |
| **Request-id** | Identificador de correlación HTTP propagado a logs y errores del backend |
| **Verificador de pagos** | Componente intercambiable que evalúa comprobantes de pago (manual por defecto) |
