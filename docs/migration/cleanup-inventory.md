# Inventario de limpieza — TuCambio

Clasificación de todo lo obsoleto/transitorio encontrado y la acción
tomada o propuesta. Riesgo: **bajo** = verificable por lectura+build,
**medio** = requiere criterio, **alto** = parada obligatoria.

> Transitorio (política ADR-032): retirar tras revisión.

## A. Docs

| Ítem | Clasificación | Acción | Riesgo | Estado |
|---|---|---|---|---|
| IDs de proceso `G-XXX-NN`, `PR-NN` en comentarios (69 archivos) | Histórico/auditoría | `REESCRIBIR_SOLO_VIGENTE` — reescritos dejando solo el porqué vigente | Bajo | ✅ `e5cda3b` |
| Referencias a "Tu-Pago-App"/"paridad" en comentarios (4 menciones: `EvidenceUseCases`, `CreditLimitGuard`, `SyncPull`, `OperationUseCases`) | Referencia al origen (contra ADR-032) | `REESCRIBIR_SOLO_VIGENTE` | Bajo | ✅ `e5cda3b` |
| "paridad" en `ParityVectorsTest`/`ExchangeParityVectorTest` | Nombre incorrecto (verifican contrato, no paridad) | `RENOMBRAR` → `ContractVectorsTest`, `ExchangeContractVectorsTest` (app+backend, docs actualizados) | Bajo | ✅ `8a9c5a0` |
| `especificacion/17` filas tachadas ya resueltas | Checklists cerrados | `REESCRIBIR_SOLO_VIGENTE` — solo lo vigente | Bajo | ✅ `e5cda3b` |
| `testing-strategy.md` estado puntual ("pendiente de push") | Estado obsoleto | `CORREGIR` | Bajo | ✅ `e5cda3b` |
| Workflows solapados `android-app-ci.yml`, `backend-ci.yml` vs `ci.yml` | Config duplicada | `ELIMINAR` los 2 antiguos, consolidar en `ci.yml` con `dorny/paths-filter` (mismos gates) | Medio | ✅ `8a9c5a0` |
| `docs/ui-ux-parity/evidence` | Evidencia histórica de migración | `CONSERVAR` — es el registro de la migración UI; transitorio según ADR-032 pero no estorba | — | Conservado |
| `docs/migration/*` (este informe y 3 docs) | Entregable transitorio | `ARCHIVAR` temporal; retirar tras revisión (anotado en `docs/README.md`) | Bajo | ✅ |

## B. Código muerto (verificado con búsqueda global)

| Símbolo | Búsqueda | Acción | Riesgo | Estado |
|---|---|---|---|---|
| `TcFeedback.kt` completo: `TcLoading`, `TcErrorState`, `TcConfirmationDialog`, `TcAssistChip` | 0 referencias fuera de comentarios; `TcAlertDialog` es el diálogo vigente | `ELIMINAR` (119 líneas) | Bajo | ✅ `560646d` |
| `TcTransactionCard.kt` | 0 referencias | `ELIMINAR` (108 líneas) | Bajo | ✅ `560646d` |
| `AppViewModel.clearEvidenceFile` | Sin uso (la limpieza va por `EvidenceUseCases`) | `ELIMINAR` | Bajo | ✅ Fase 2 |
| Tokens sin uso en `TcGrid`, `TcMotion`, `TcShadow`, `TcColor`, `TcTypography`, `TcSpacing`, `TcShapes` | Escala documentada en `TOKENS.md` | `CONSERVAR` — son escala reservada del design system, no sobrantes | — | Documentado |
| Componentes UI restantes (21 archivos en `ui/components`) | Todos referenciados | `CONSERVAR` | — | — |

## C. UI (correcciones, no limpieza — ver `informe-final.md` §4)

A.1–A.11, A.13 corregidos en `4c868af` con ~150 literales movidos a
`strings.xml` (335→487). Cada corrección verificada con volcado
semántico E2E.

## D. E2E / evidencia

| Ítem | Acción | Estado |
|---|---|---|
| Capturas sin evidencia del elemento afirmado (A.12) | Scroll + aserción previa a captura; causa real del fallo OCR corregida | ✅ `c2193a4` |
| Sin volcado semántico | `FlowRecorder` ahora escribe `.txt` por captura | ✅ `c2193a4` |
| Goldens Roborazzi obsoletos en `build/` | `visualRecord` re-grabado (no versionados por diseño) | ✅ verificado |

## E. Pendientes / propuestos (no ejecutados)

| Ítem | Propuesta | Riesgo | Motivo |
|---|---|---|---|
| `docs/ui-ux-parity/` completo | `ARCHIVAR` a `docs/archive/` cuando se revise la migración | Medio | Contiene evidencia histórica que puede necesitarse para auditoría de la migración; decidir tras revisión de `docs/migration/` |
| `app/build/outputs/e2e-screens/` | `CONSERVAR` — es la evidencia E2E generada, no versionada | — | Se regenera con `e2eTests` |
| Backups `.bak` / archivos `*~` | Ninguno encontrado | — | — |
| Tests de "paridad" en `backend/` | Ya renombrados (`8a9c5a0`) | — | — |

## F. Lo que NO se tocó (reglas)

ADRs, especificación vigente, design system vigente, `MIGRATION_x_y` y
`schemas/`, migraciones SQL Supabase, vectores de contrato, tests que
protegen comportamiento, Tu-Pago-App, archivos de Windows, historial git.
