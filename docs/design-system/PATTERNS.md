# PATTERNS.md

## Patrones de Interacción — TuCambio Design System

> **Versión:** 1.0  
> **Estado:** Canónico  
> **Referencia:** patrones productivos de IBM Carbon, implementados en los flujos de TuCambio (operación, movimiento, evidencia, liquidación, caja) según ADR-034.

Un patrón combina componentes, contenido, layout, estados y comportamiento para resolver una tarea recurrente.

## 1. Regla de nombres

Los patrones se nombran por la tarea que resuelven, nunca por el sistema visual de referencia.

Correcto: `SettlementFlow`, `MovementAssociation`, `LiveRatePulse`, `OperationList`, `SyncStatus`.  
Incorrecto: `CarbonPaymentPattern`, `CarbonTablePattern`.

## 2. Dashboard

`TcTileGrid` organiza accesos y métricas. Debe mantener alineación, densidad y una acción primaria clara por contexto. Las celdas de una misma fila comparten altura y gutter.

## 3. Tasas vigentes por par

Compra y Venta de un mismo par se presentan como cards independientes. Cada card contiene como mínimo: par y dirección de moneda (`ARS → BOB`), tasa, vigencia (`validFrom`/`validUntil`), publicación y estado textual.

Solo se muestran pares **habilitados**; agregar una moneda no habilita todas sus combinaciones (especificación §27). Una dirección no habilitada (`buyEnabled`/`sellEnabled` en `CurrencyPair`) no se muestra deshabilitada: no forma parte de la oferta.

## 4. Lista financiera

`TcOperationCard`, `TcMovementCard` o la tabla correspondiente muestran como mínimo:

- monto **con código de moneda**
- fecha/hora efectiva
- estado (etiqueta legible)
- identificador o referencia cuando exista
- estado de sincronización cuando esté pendiente, bloqueado o fallido
- acción disponible según capacidad

## 5. Formularios

Secuencia recomendada:

`label → input → helper/error → acción`.

Validar cerca del campo y evitar bloquear la acción antes de que el usuario tenga suficiente información para corregir.

### Selección exclusiva (ADR-046)

- **Selección exclusiva corta que alterna contexto** (p. ej. Compra/Venta, Ingreso/Egreso, rol Origen/Destino): `TcContentSwitcher` — control segmentado con borde inferior `interactive` en la opción activa.
- **Opción exclusiva con contexto** (par de monedas, moneda, destino de pago, contraparte): `TcSelectableTile` — fila completa, borde 2 dp `interactive` + check al seleccionar.
- `TcFilterChip` queda para **filtros y acciones auxiliares**, nunca para selección exclusiva del modelo del formulario.
- Las acciones primarias de lista ("Nueva operación", "Registrar movimiento") viven en el `actions` del `TcPageHeader`: **Carbon no tiene FAB**.

## 6. Confirmación crítica

Para cierre de caja, finalización de liquidación, rechazo, cancelación y otras acciones irreversibles:

1. resumir impacto;
2. identificar el objeto afectado;
3. pedir confirmación explícita;
4. ejecutar;
5. comunicar resultado y siguiente paso.

Acciones que exigen **motivo** (cierre forzado, reapertura, descarte de un comando de sincronización): el motivo es obligatorio y no vacío, se pide en la misma confirmación y queda auditado. Una acción con motivo nunca borra información: la conserva y la marca.

## 7. Loading

Preferir skeleton o estado contextual cuando el contenido ya sea conocido. Spinner aislado solo cuando no exista una representación útil del contenido.

El loading no debe borrar información útil que el usuario ya tiene.

## 8. Empty state

Debe explicar:

- qué está vacío;
- si es normal;
- qué puede hacer el usuario.

## 9. Error y recuperación

`Prevenir → Detectar → Explicar → Recuperar`.

Cada error recuperable debe exponer una acción concreta (`Reintentar`, `Editar`, `Volver`, etc.).

## 10. Asociación de movimiento a operación

La pantalla de asociación agrupa el movimiento y las operaciones candidatas, conserva filtros y permite comparar monto, moneda, fecha, referencia y estado antes de asociar. Distingue **intención** (operación), **hecho externo** (movimiento) y **demostración** (evidencia), como define la especificación; la UI no los fusiona en una sola entidad.

## 11. Live Rate Pulse

El cambio de tasa puede tener una señal visual breve. El valor nuevo debe permanecer visible y el estado no puede depender de la animación.

## 12. Navegación

La navegación es condicional a las **capacidades** del perfil (`Capability`), no al nombre del rol. Una sección no disponible no debe aparecer deshabilitada como si fuera una capacidad del usuario.

La barra inferior (`TcBottomNav`) tiene **máximo 5 destinos** (ADR-045): Inicio, Operaciones, Movimientos, Caja y Más. Los destinos de gestión que no quepan (Tasas, Liquidaciones, Administración, Sincronización) viven en **Más → Gestión**. La barra se filtra por perfil sin rellenar huecos, usa etiquetas de una sola línea, icono de 20 dp, indicador de selección de 3 dp y punto de insignia en Más cuando hay pendientes en sus entradas.

## 13. Estado de sincronización (offline-first)

Un cambio local se guarda primero y se envía después. La UI comunica `Pendiente → Enviado`, y solo `Fallido` o `Bloqueado` piden atención. Detalle de componentes y reglas en `UX.md` §11. Ningún patrón de este documento puede depender de conectividad para completarse.

## 14. Reglas

### MUST
- Reutilizar componentes existentes.
- Mantener contexto durante flujos multi-paso.
- Dar feedback después de acciones.
- Diseñar recovery desde el inicio.
- Mantener estados explícitos.

### MUST NOT
- Crear un patrón para una sola pantalla si no es reutilizable.
- Ocultar errores financieros.
- Hacer que el usuario dependa de memoria para datos críticos.
- Usar movimiento como único feedback.
