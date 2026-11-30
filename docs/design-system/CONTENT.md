# CONTENT.md

## Microcopy y Content Design — TuCambio Design System

> **Versión:** 1.0
> **Estado:** Canónico
> **Referencia:** principios de lenguaje claro y productivo de IBM Carbon, adaptados al español de TuCambio.
> **Lenguaje:** se priorizan roles y descripciones funcionales sobre nombres propios. La simplicidad se describe como claridad y baja carga cognitiva, nunca como una valoración de la capacidad de la persona usuaria.

## 1. Voz

Clara, profesional, directa, calmada y confiable.

## 2. Reglas

- sentence case
- verbos en acciones
- una idea por mensaje
- información importante primero
- consecuencias explícitas antes de acciones irreversibles
- nunca mostrar códigos técnicos al usuario (`FINALIZADA`, `BLOCKED`, `SYNC_RETRY`): mostrar siempre la etiqueta legible (`OperationStatus.label`, `OutboxStatus.label`)

## 3. Acciones

Preferir:

- `Publicar tasa`
- `Confirmar movimiento`
- `Verificar evidencia`
- `Finalizar liquidación`
- `Confirmar cierre de caja`
- `Reintentar`

Evitar: `OK`, `Continuar`, `Siguiente`, `Aceptar`.

## 4. Errores

Estructura: **qué pasó → causa conocida → qué hacer**.

Ejemplo:

> No pudimos asociar este movimiento a la operación. El monto no coincide con lo esperado. Revisa el monto o asócialo a otra operación.

## 5. Estados

Éxito debe confirmar resultado. Loading debe describir proceso cuando aporte valor. Empty state debe explicar qué significa estar vacío y qué acción puede realizarse.

TuCambio es **offline-first**: estar sin conexión no es un error. Se comunica como estado informativo (`TcOfflineBanner`), y un cambio pendiente de sincronizar se muestra como pendiente, nunca como fallido (ver `UX.md` §11).

## 6. Datos financieros

Montos, tasas, fechas y estados usan formatos consistentes. Los importes usan los estilos `Money*` y siempre llevan el **código de moneda** (`1.250,00 BOB`): TuCambio es multimoneda y un monto sin moneda es ambiguo. No mezclar estilos numéricos dentro de una misma tabla o tarjeta.

## 7. Glosario

La **especificación funcional** (`especificacion/`) es la autoridad de dominio. La UI usa exactamente estos términos y no inventa sinónimos:

| Término | Uso en UI |
|---|---|
| Operación | Intención de cambio del usuario (Compra / Venta). Compra y Venta son terminología de usuario, no dos modelos. |
| Movimiento | Hecho económico externo (declarado, en verificación, confirmado, no confirmado). |
| Evidencia | Comprobante que demuestra un movimiento o liquidación. |
| Tasa | Valor de cambio de un par de monedas, con vigencia. |
| Par | Combinación habilitada de monedas (`ARS/BOB`). Agregar una moneda no habilita todos sus pares. |
| Destino | Cuenta o QR donde se liquida. |
| Liquidación / Lote de liquidación | Pago al destino; el lote agrupa varias. |
| Caja / Cierre de caja | Snapshot de saldos por moneda y día. |
| Incidencia | Problema registrado sobre una operación. |
| Sincronización | Estado del envío de cambios locales al servidor. |
| Socio | Rol de usuario que opera sus propias operaciones. |

Estados de operación (etiquetas visibles): Borrador, Pendiente, En verificación, Pendiente de liquidación, En liquidación, Finalizada, Cancelada, Expirada, Rechazada.

## 8. Accesibilidad de contenido

No usar mayúsculas sostenidas para enfatizar. No depender de color. Las etiquetas deben ser descriptivas y los botones deben anunciar su acción.

## 9. Idioma y regionalismos

Español neutro con tuteo (`Revisa`, `Intenta`), sin voseo. Formato numérico y de fecha según `Locale` del dispositivo; las fechas de negocio se muestran `dd/MM/yyyy HH:mm`.
