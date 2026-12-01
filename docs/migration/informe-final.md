# Informe final — limpieza y corrección UI de TuCambio

**Rama:** `chore/ui-cleanup-2026-12-01` · **Fecha:** 2026-12-01
**Alcance:** TuCambio (`/home/mamaya/Code/TuCambio`). Tu-Pago-App solo lectura.

> Informe transitorio de migración (política ADR-032): revisar y retirar
> tras aceptar los cambios; el estado vigente vive en spec/ADRs/código.

## 1. Resumen ejecutivo

Se ejecutaron las 6 fases del encargo sobre la rama `chore/ui-cleanup-2026-12-01`:

- **Limpieza:** 69 archivos de comentarios purgados de IDs de proceso
  (`G-*`, `PR-*`) y referencias al origen; 2 archivos de componentes sin
  uso eliminados (240 líneas); filas tachadas resueltas de
  `especificacion/17`; estado puntual de `testing-strategy.md` corregido.
- **UI:** 13 correcciones (A.1–A.11, A.13) verificadas con volcado
  semántico E2E; ~150 literales pasados a `strings.xml` (335 → 487).
- **E2E:** cada captura lleva ahora un `.txt` con el árbol semántico
  (`useUnmergedTree`); 6 evidencias que no mostraban lo afirmado fueron
  corregidas (scroll previo + aserción antes de captura; causa real del
  fallo OCR arreglada en la UI).
- **Tu-Pago-App:** análisis de gaps (ver `tupago-hallazgos.md`); ningún
  gap técnico definido por la especificación quedó sin implementar —
  los pendientes son decisiones de producto (`gaps-pendientes.md`).
- **CI:** 3 workflows consolidados en `ci.yml` sin perder gates;
  `ParityVectorsTest`/`ExchangeParityVectorTest` renombrados a
  `ContractVectorsTest`/`ExchangeContractVectorsTest` (app y backend).

## 2. Paso 0 — Entorno (detalle en `.work/paso0.md`, `.work/baseline.md`)

- WSL: 8,7 GiB RAM / 8 CPUs / swap 4 GiB. Suficiente; **no se requirió
  `.wslconfig`**.
- `TMPDIR=$HOME/.cache/tmp` (nada en `/tmp`); `.work/` gitignored.
- `~/.gradle/gradle.properties` fusionado sin sobrescribir
  (`-Xmx2g`, workers=6, caching, kotlin daemon 1536m). Wrapper único:
  Gradle 8.13.
- Herramientas presentes: rg, fd, jq, magick, git, java 17, tesseract+spa.
- **Línea base:** `assembleDebug + unitTests + e2eTests + lintDebug +
  repoHygiene + adrCheck` → BUILD SUCCESSFUL 2m30s, sin fallos
  preexistentes. Nota: la línea base no ejecutó `visualVerify`; los
  goldens Roborazzi estaban obsoletos (ver §5).

## 3. Cambios por fase

| Fase | Commit | Archivos | Evidencia / test |
|---|---|---|---|
| 0 | `2123df8` | `.gitignore` | `.work/paso0.md`, `.work/baseline.md` |
| 1 | `e5cda3b` | 69 archivos (solo comentarios/docs) | `git diff` comentario-only; build verde |
| 2 | `560646d` | 7 archivos | Búsqueda global sin referencias + build+tests verdes; docs design-system actualizados |
| 3 | `4c868af` | 17 archivos | Volcados semánticos `.txt` (48) — ver §4 |
| 4 | `c2193a4` | 7 archivos | `e2eTests` verde; dumps verifican cada aserción |
| 5 | — (docs) | `docs/migration/` | `tupago-hallazgos.md`, `gaps-pendientes.md` |
| 6 | `8a9c5a0` | 8 archivos | Tests renombrados ejecutados en app y backend (verde); YAML validado |

## 4. Correcciones UI (A.1–A.11, A.13) — método de verificación

**Método:** volcado semántico (`onRoot(useUnmergedTree=true).printToString()`)
generado por `FlowRecorder` junto a cada PNG en
`app/app/build/outputs/e2e-screens/**` y analizado con `rg`. No se usó
visión ni OCR sobre las capturas.

| ID | Corrección | Evidencia en volcado semántico |
|---|---|---|
| A.1 | Título por ruta con parámetros en `TcTopBar` (`operation/{id}`→"Operación", `movement/{id}`→"Movimiento", formularios propios) | `ciclo-operacion/admin/19`: topBar "Movimiento"; `operacion-expirada/02`: "Operación" |
| A.2 | Botón atrás (ChevronLeft, `contentDescription="Volver"`) cuando hay back-stack | presente en detalles/formularios; ausente en rutas raíz |
| A.3 | Títulos/rol/chips una línea + ellipsis; bottom nav ≤5 con etiqueta de una línea | dumps muestran textos completos sin corte en 320 dp |
| A.4 | Título duplicado barra+H1 eliminado (title de `TcPageHeader` ahora opcional) | listas muestran solo el título de la barra + secciones |
| A.5 | Detalle de operación: "Compra · USD→BOB · 100 USD" + `op-xxxxxxxx` secundario | `operacion-expirada/02`: `Compra · USD→BOB · 80 USD` + `op-…` |
| A.6 | "Acciones" en estados terminales → "Sin acciones disponibles" | `operacion-expirada/02` |
| A.7 | `TcStatusChip`/`TcChipBase`: `maxLines=1, softWrap=false` | chips "Confirmado"/"Declarado" íntegros |
| A.8 | Sync: motivo legible, detalle técnico colapsable, `skippedReason` traducido, sin nombres de variables de entorno | `sync-offline/01`: "Inactiva: Sincronización no configurada" + "Detalle técnico" |
| A.9 | ~150 literales → `strings.xml` (335→487), incl. `AppViewModel` (ahora recibe `Resources`) | compilación + tests verdes; sin `Text("…")` literales en pantallas |
| A.10 | Selector de perfil: capacidades como chips (máx. 4 + "+N") | `socio-operacion/socio/01`: chips "Operar/Verificar/Liquidar/…/+3" |
| A.11 | Copy saldo negativo: signo "a favor"/"en contra" + importe absoluto (cálculo intacto) | ya implementado; verificado en `SettlementCajaScreens` |
| A.13 | Revisión de `contentDescription`: los ~20 `null` son iconos decorativos junto a etiqueta (correcto); `IconButton` del topBar con descripción; test `InteractiveIconAccessibilityTest` verde | test unitario verde |

**Antes/después (evidencia):** 48 PNG regenerados; 45/48 difieren del
antes (los 3 idénticos son diálogos sin cambios de layout). Los `.txt`
semánticos adjuntos documentan el contenido real de cada captura.

## 5. E2E — calidad de evidencia (A.12)

- `FlowRecorder` escribe `<paso>.txt` con el árbol semántico no fusionado
  por cada PNG (48 txt para 48 png).
- Capturas corregidas (antes el elemento afirmado podía quedar fuera del
  recorte o no ser el de la pantalla):
  - `canal-inhabilitado`, `transferencia-tardia`: ahora navegan al
    detalle de la operación y hacen scroll hasta la incidencia antes de
    capturar.
  - `evidencia-observada`: scroll a "Observada" antes de capturar.
  - `ciclo-operacion` paso 19 "Pago registrado": la captura muestra el
    movimiento de destino en **DECLARADO** en su detalle (antes era la
    lista de liquidaciones, que no evidencia la afirmación).
  - `confirmaciones-repetidas`: captura del detalle EN_VERIFICACION.
- **OCR sin remitente (causa real):** el fixture es una imagen
  realmente inválida (cabecera PNG de 9 bytes — verificado) y Robolectric
  no tiene ML Kit. La UI quedaba bloqueada en "Procesando OCR…" para
  siempre: se corrigió para dejar el campo editable y vacío tras el
  fallo (decode nulo → aviso; excepcion del reconocedor → aviso) y el
  test escribe el texto reconocido y espera a que el snackbar de error
  desaparezca antes de capturar. El volcado confirma el aviso
  "El comprobante no declara remitente…".
- Regresión visual (Roborazzi): los goldens en `build/` estaban
  obsoletos respecto al código previo a esta rama (diff en componentes
  no tocados ⇒ fallo **preexistente**, la línea base no corría
  `visualVerify`). Se re-grabaron con `visualRecord` (flujo documentado:
  los goldens no se versionan) y `visualVerify` queda verde.

## 6. Métricas

| Métrica | Valor |
|---|---|
| Commits en la rama | 6 |
| Archivos tocados (diff main..HEAD) | 93 |
| Líneas | +950 / −814 |
| Componentes eliminados | 2 archivos, ~240 líneas (`TcFeedback.kt`, `TcTransactionCard.kt`) |
| Strings en `strings.xml` | 335 → 487 (+152) |
| Workflows CI | 3 → 1 (`ci.yml`) |
| Tests renombrados | 4 clases (2 por árbol) |
| Capturas E2E regeneradas | 48 PNG + 48 TXT + 42 JSON |
| Tests E2E | 11 tests, todos verdes |

## 7. Línea base vs. final

| Verificación | Línea base | Final |
|---|---|---|
| `assembleDebug` | ✅ | ✅ |
| `unitTests` (testDebugUnitTest) | ✅ | ✅ (314 tests) |
| `e2eTests` | ✅ | ✅ (11 tests, 48 capturas + 48 dumps) |
| `lintDebug` | ✅ | ✅ |
| `repoHygiene` / `adrCheck` | ✅ | ✅ |
| `visualVerify` | no ejecutado (goldens obsoletos → fallaba) | ✅ tras `visualRecord` |
| `testAll` + `lintDebug` + `assembleDebug` | — | ✅ BUILD SUCCESSFUL 1m49s |
| Backend `ContractVectorsTest`/`ExchangeContractVectorsTest` | — | ✅ (`../app/gradlew test` en `backend/`) |

**No verificado:** ejecución en dispositivo/emulador real
(`connectedDebugAndroidTest` es job manual de CI), comportamiento del
OCR real con ML Kit (requiere Play Services), ejecución de los workflows
de GitHub Actions (solo validación YAML local).

## 8. Lo que NO se tocó

Tu-Pago-App (solo lectura), esquemas Room/`schemas/`, migraciones SQL de
Supabase, contratos/vectores, reglas de negocio, archivos de Windows,
historial git. `gradle --stop` y limpieza de `.work/`/`$TMPDIR` al cierre.
