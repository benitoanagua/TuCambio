# ADR-040 — Tarjetas de tasa compartibles

## Contexto

El origen (Tu-Pago-App) permitía compartir una "tarjeta de cotización"
por operación con tasa, vigencia y datos de transferencia
(`TarjetaShareUtil`). TuCambio ya compartía la tarjeta QR de un destino
desde administración, pero el cliente no podía compartir la tasa vigente
con los datos necesarios para depositar — la UI textual era la única
fuente (M16/U5 del origen).

## Decisión

1. **`PublicRateCard`** (`app/.../share/RateCardShare.kt`): modelo
   público por dirección — `CommercialType` (COMPRA/VENTA), par de
   monedas, tasa de la dirección (`buy` en COMPRA, `sell` en VENTA),
   vigencia y el canal de depósito en la moneda que el cliente entrega
   (base en COMPRA, quote en VENTA), resuelto con
   `DestinationUseCases.depositChannelsFor`.
2. **Render en memoria**: `renderRateCard` dibuja un Bitmap 1200×1400 y
   lo escribe solo en `cacheDir/share/` (limpia tarjetas `rate-card-*`
   previas). Nunca se versiona ni persiste como artefacto del repo.
3. **Compartir**: `shareRateCard` usa `FileProvider` + `ACTION_SEND`
   chooser; el usuario elige cualquier app. La UI textual sigue siendo
   la fuente principal.
4. **UI**: cada `TcExchangeRateCard` del Home (por par y dirección)
   gana acción "Compartir tarjeta". Compra y Venta tienen acciones
   separadas (U5).

## Alternativas descartadas

- **Compartir solo texto**: el origen demostró que la imagen es el
  formato que el cliente reenvía; el texto queda como fallback en la UI.
- **Tarjeta única con ambas tasas**: mezclar direcciones confunde al
  que recibe; cada tarjeta declara su operación y su canal.
- **Guardar en galería/media store**: requiere permisos y ensucia el
  dispositivo; `cacheDir` + `FileProvider` es suficiente para compartir.

## Consecuencias

- El cliente puede difundir tasa+datos de depósito sin exponer nada que
  la UI no muestre ya.
- Si no hay canal de depósito vigente la tarjeta lo indica y omite los
  datos de cuenta (nunca inventa datos).
- Pruebas Robolectric verifican dirección/tasa por operación y que el
  PNG se genera y reemplaza en caché.
