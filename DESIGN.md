# DESIGN.md

## Design System — TuCambio

> **Versión:** 1.0 (adoptado de Tu-Pago-App v3.2, ver ADR-028)
> **Estado:** Modularizado — este archivo es un índice, no la fuente de valores
> **Plataforma:** Android (minSdk 26) · Kotlin · Jetpack Compose · Material3
> **Design Influence:** IBM Carbon Design System — TuCambio adapta los principios de Carbon (data-first, jerarquía tipográfica, consistencia modular, accesibilidad por defecto) al ecosistema Material3 de Jetpack Compose.
> **Prefijo de API:** `Tc*` (tokens `TcColor`, `TcSpacing`, `TcType`…; componentes `TcPrimaryButton`, `TcCard`…). El prefijo `Tp*` pertenece a Tu-Pago-App y no debe aparecer en este repositorio.

---

## Índice — `docs/design-system/`

| Documento | Responde a | Léelo si vas a... |
|---|---|---|
| [DESIGN.md](docs/design-system/DESIGN.md) | ¿Cómo se ve? — filosofía visual, principios, reglas MUST/MUST NOT | Diseñar o revisar cualquier pantalla |
| [TOKENS.md](docs/design-system/TOKENS.md) | ¿Qué valor exacto? — color, tipografía, spacing, radios, elevación, motion | Escribir UI con `TcColor`, `TcSpacing`, etc. |
| [COMPONENTS.md](docs/design-system/COMPONENTS.md) | ¿Qué componente existe? — catálogo y mapeo desde los componentes actuales | Crear o reutilizar un componente |
| [PATTERNS.md](docs/design-system/PATTERNS.md) | ¿Cómo se resuelve esta interacción recurrente? | Implementar un flujo (verificación, liquidación, cierre de caja…) |
| [UX.md](docs/design-system/UX.md) | ¿Cómo se comporta? — flujos, navegación por capacidades, offline y sincronización | Diseñar o modificar un flujo |
| [CONTENT.md](docs/design-system/CONTENT.md) | ¿Qué palabras usar? — voz, tono, glosario alineado a la especificación | Escribir copy o mensajes de error |
| [MOTION.md](docs/design-system/MOTION.md) | ¿Cómo se anima? | Agregar o revisar una animación |
| [ACCESSIBILITY.md](docs/design-system/ACCESSIBILITY.md) | ¿Cumple WCAG 2.1 AA? — contraste, áreas de toque, TalkBack | Cerrar cualquier cambio de UI |
| [GOVERNANCE.md](docs/design-system/GOVERNANCE.md) | ¿Cómo evoluciona el sistema? | Proponer un cambio al sistema |
| [CONTRIBUTING.md](docs/design-system/CONTRIBUTING.md) | ¿Cómo contribuyo? | Extender el sistema |
| [IA_GUIDE.md](docs/design-system/IA_GUIDE.md) | ¿Qué debo hacer como agente IA? | **Punto de partida para cualquier agente IA** |
| [ADOPCION.md](docs/design-system/ADOPCION.md) | ¿Qué falta migrar? — plan por fases de las pantallas actuales | Planificar o revisar la adopción |

Otros documentos de apoyo copiados del origen: [FOUNDATIONS.md](docs/design-system/FOUNDATIONS.md), [COMPONENT-STATES.md](docs/design-system/COMPONENT-STATES.md), [SCREEN-ARCHITECTURE.md](docs/design-system/SCREEN-ARCHITECTURE.md), [UI_UX_STANDARDIZATION.md](docs/design-system/UI_UX_STANDARDIZATION.md).

**Principio de fuente única** ([GOVERNANCE.md](docs/design-system/GOVERNANCE.md)): cada decisión de diseño vive en un único documento canónico. No se duplican reglas entre archivos ni entre archivos y código.

## Relación con la especificación funcional

`especificacion/` define reglas de negocio **sin tecnología** (ver `INDICE_MAESTRO.md`). Este design system define **cómo se presentan** esas reglas en la app Android. Si una regla de UX contradice la especificación funcional, gana la especificación y se corrige el design system. Por eso estos documentos viven en `docs/` y no en `especificacion/`.

## Código

| Capa | Ruta |
|---|---|
| Tokens y tema | `app/app/src/main/kotlin/com/tucambio/app/ui/theme/` |
| Componentes base | `app/app/src/main/kotlin/com/tucambio/app/ui/components/` |
| Layouts | `app/app/src/main/kotlin/com/tucambio/app/ui/layout/` |
| Fuentes (IBM Plex, SIL OFL 1.1) | `app/app/src/main/res/font/` |
| Pantallas actuales (por migrar) | `app/app/src/main/kotlin/com/tucambio/app/ui/screens/` |

## Para agentes IA

Empieza siempre por [`docs/design-system/IA_GUIDE.md`](docs/design-system/IA_GUIDE.md).
