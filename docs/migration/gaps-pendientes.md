# Gaps pendientes — limpieza UI TuCambio

Lo que no se corrigió, por qué y qué decisión se necesita. Complementa
`informe-final.md` y `tupago-hallazgos.md`.

## Decisiones de producto requeridas (parada obligatoria)

### G-01 — Reversión de depósito en carril equivocado
- **Qué falta:** Tu-Pago-App sufría correcciones de depósito aplicadas al
  carril/cuenta equivocada. En TuCambio no existe una operación de
  "reversión de depósito": los movimientos `EXTERNO`/`ORIGEN` no se
  revierten; solo los `AJUSTE` tienen `reverseAdjustment`
  (`CajaUseCases`, idempotente, auditado, con test en `FlowTest`).
- **Por qué no se hizo:** la especificación no define reversión de
  depósitos ni movimientos compensatorios como flujo de producto; la
  cancelación de operación no revierte el movimiento de origen
  confirmado y `reopen` lo prohíbe explícitamente (ADR-015).
- **Decisión necesaria:** ¿la corrección de un depósito mal registrado
  es (a) un movimiento compensatorio manual, (b) una reversión de
  primera clase ligada al movimiento original, o (c) fuera de alcance?

### G-02 — Reportes de deuda por carril
- **Qué falta:** Tu-Pago-App pedía deuda por carril/casa. TuCambio ya
  tiene saldos por contraparte (Organización → Sucursal → CASA/SOCIO)
  con pendiente y límite de crédito (`counterpartySummary`,
  `LIMITE_CREDITO_EXCEDIDO`), pero la deuda NO se segmenta por canal de
  depósito (`Destination.channelType`) ni por cuenta de cobro.
- **Por qué no se hizo:** "carril" en Tu-Pago-App ≈ cuenta/canal de
  cobro; en TuCambio el concepto equivalente de contraparte ya existe.
  Añadir deuda por canal de destino sería un modelo nuevo no especificado.
- **Decisión necesaria:** confirmar si la unidad de deuda debe ser la
  contraparte (ya cubierto) o también el canal/cuenta de depósito.

### G-03 — Adjuntos en notas
- **Qué falta:** Tu-Pago-App permitía (o se pedía) adjuntar archivos a
  notas. En TuCambio `OperationNote` está definido como **solo texto,
  append-only, sin adjuntos** (decisión D12 del modelo).
- **Por qué no se hizo:** cambiarlo alteraría la especificación vigente;
  las evidencias (`Evidence`) ya se vinculan a operación y movimiento,
  que cubre el caso de uso documental.
- **Decisión necesaria:** confirmar que notas-sin-adjuntos + evidencias
  vinculadas es el diseño final, o enmendar D12.

## Verificación pendiente (no es gap de producto)

### G-04 — OCR real en dispositivo
- El flujo OCR está corregido y probado hasta donde Robolectric llega
  (fixture inválido → campo editable + aviso de remitente). La
  extracción real con ML Kit solo puede verificarse en dispositivo con
  Play Services: job `instrumented-tests` o prueba manual.

### G-05 — CI en GitHub Actions
- `ci.yml` consolidado usa `dorny/paths-filter@v3` y se validó
  sintácticamente (YAML) pero no se ejecutó en GitHub. En el primer PR
  conviene revisar que los jobs `android-app`/`backend` se activen según
  rutas. En `workflow_dispatch` todo corre.
- Decisión implícita: cambios solo de docs/tests fuera de `app/**`,
  `backend/**`, `supabase/**` ya no ejecutan jobs de código (antes
  `ci.yml` corría siempre). Si se quiere CI incondicional, quitar el
  job `changes`.

### G-06 — Goldens Roborazzi
- Los goldens viven solo en `build/` (por diseño, no versionados). Se
  re-grabaron en esta rama por estar obsoletos. Cada desarrollador debe
  ejecutar `visualRecord` una vez tras cambios de UI intencionales;
  `visualVerify` falla si no existen.

## Entorno

- **`.wslconfig`:** no aplica. WSL reportó 8,7 GiB RAM / 8 CPUs, dentro
  del objetivo recomendado; se trabajó con paralelismo reducido a 2
  procesos pesados. Si en el futuro se quiere el objetivo exacto de 9
  GiB, el usuario puede crear `C:\Users\benito.anagua\.wslconfig` con
  `memory=9GB`, `swap=4GB`, `processors=8`,
  `autoMemoryReclaim=gradual`, `sparseVhd=true` y `wsl --shutdown`.
