# 33. Incidencias

La **Incidencia** se consolida como mecanismo transversal.

Puede representar:

- diferencia de monto;
- comprobante incorrecto;
- comprobante duplicado;
- movimiento inesperado;
- pago duplicado;
- pago insuficiente;
- pago excesivo;
- canal no disponible;
- problema de verificación;
- problema posterior a la finalización.

La incidencia **no reemplaza el hecho original**.

Registra el problema y su resolución.

---

---

# Tipos adicionales

- **Límite de crédito excedido**: la exposición "en contra" de una
  contraparte (pagos confirmados a su favor menos cobros recibidos) supera
  el límite configurado por moneda. Es informativa: no bloquea el
  movimiento ni revierte el hecho; OPERACIONES la resuelve con motivo.
  Una sola incidencia abierta por contraparte.
- **Límite mensual de canal excedido**: el acumulado mensual (mes natural
  UTC del instante efectivo) de los movimientos origen confirmados de un
  canal de depósito supera su `monthlyLimit` en la moneda del canal
  (ADR-044). Es informativa y nunca bloquea; una sola incidencia abierta
  por canal y mes.
