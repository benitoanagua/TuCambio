# 38. Configuración histórica

La configuración actual nunca debe reescribir el pasado.

Por ejemplo:

```text
Hoy:
QR A
```

mañana:

```text
QR B
```

Una operación realizada ayer conserva:

```text
QR A
```

Esto aplica también a:

- tasas;
- canales;
- instituciones;
- parámetros;
- condiciones relevantes.

---

---

# 39. Cierre de caja con ventana de gracia

El cierre de caja es **preliminar y reabrible** dentro de una ventana de
gracia configurable (`cajaReopenWindowMinutes`, defecto 30 minutos,
configurable solo por ADMIN; 0 deshabilita la reapertura).

- La ventana se congela al cerrar (`reopenWindowEndsAt`): cambiar la
  configuración después no altera cierres ya emitidos.
- La reapertura no exige motivo y queda auditada (`CAJA_REOPENED`); el
  snapshot del cierre reabierto se conserva como historial.
- El siguiente cierre **recalcula** saldos y totales y sustituye al
  reabierto como cierre vigente; nunca se borra el registro anterior.
- Vencida la ventana, el cierre es definitivo para ese día.
