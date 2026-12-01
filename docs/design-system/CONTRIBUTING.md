# CONTRIBUTING.md

## Cómo Extender el Sistema — TuCambio Design System

> **Versión:** 1.0
> **Estado:** Canónico
> **Design Influence:** IBM Carbon Design System — las reglas de contribución de TuCambio siguen el modelo de governance de Carbon: reusar antes que extender, extender antes que crear, documentar toda decisión, mantener consistencia en todo el sistema.

---

## 1. Propósito

Define cómo se contribuye al Design System de TuCambio: documentación, tokens, componentes, patrones, UX, motion, accesibilidad y contenido. Toda contribución debe mejorar el sistema, no solo resolver un problema puntual.

---

## 2. Antes de contribuir

1. **Leer la documentación relevante** — DESIGN.md, TOKENS.md, COMPONENTS.md, PATTERNS.md, UX.md según el tipo de cambio.
2. **Buscar si ya existe** — un componente, patrón, token o guideline que resuelva el problema.
3. **Validar el problema** — ¿es recurrente?, ¿se va a reutilizar?, ¿mejora la consistencia?, ¿hay una solución más simple componiendo lo existente?

---

## 3. Flujo de contribución

```
Identificar problema → Buscar soluciones existentes → Proponer cambio →
Revisión → Implementación → Documentación → Testing → Aprobación → Release
```

---

## 4. Checklist de Pull Request

- [ ] **Problema:** ¿qué se resuelve?
- [ ] **Justificación:** ¿por qué es necesario?
- [ ] **Alternativas:** ¿se evaluaron soluciones existentes?
- [ ] **Impacto:** ¿qué documentos o componentes se ven afectados?
- [ ] **Compatibilidad:** ¿introduce cambios disruptivos?
- [ ] **Documentación:** ¿se actualizó el documento correspondiente?
- [ ] **Testing:** ¿se validó (visual, UX, accesibilidad)?

---

## 5. Reglas absolutas de código

```
NUNCA:
• crear estilos inline (colores, tamaños, espaciados hardcodeados)
• crear colores fuera de DarkColors/LightColors
• hardcodear paddings o márgenes (usar TcSpacing)
• usar tamaños tipográficos arbitrarios (usar TcTypography)
• duplicar lógica de un componente ya existente en `ui/components/`
• mezclar Material3 default con los tokens del sistema

SIEMPRE:
• reutilizar tokens y componentes del design system
• extender antes de crear una variante nueva
• documentar todo componente o patrón nuevo
• testear accesibilidad (TalkBack + contraste) antes de aprobar
• seguir la retícula de 8dp
• mantener tonalElevation = 0.dp
```

---

## 6. Arquitectura de código de referencia

```
app/app/src/main/kotlin/com/tucambio/app/ui/
├── theme/
│   ├── TcColor.kt          (DarkColors / LightColors + TcColor object)
│   ├── TcTypography.kt     (font vars, createTypography, TcTypography)
│   ├── TcSpacing.kt / TcRadii.kt / TcShapes.kt / TcBorders.kt / TcElevation.kt / TcIcons.kt / TcMotion.kt
│   ├── TcTheme.kt
│   └── TcThemeMode.kt
├── components/             (Foundation: TcButtons, TcCard, TcTextField, TcChips, TcFeedback…)
├── layout/                 (TcPage, TcPageHeader, TcSection…)
└── screens/
    └── <Feature>Screens.kt (pantallas; usan exclusivamente la API Tc*)

app/app/src/main/res/font/  (IBM Plex Sans / Mono, SIL OFL 1.1)
```

---

## 7. Contribuir un componente nuevo

Antes de crear:
- [ ] Ningún componente existente resuelve el problema
- [ ] La composición de componentes existentes tampoco lo resuelve
- [ ] Responsabilidad única y clara
- [ ] Accesibilidad definida (ver ACCESSIBILITY.md)
- [ ] Estados y variantes documentados (ver COMPONENTS.md §7)
- [ ] Reutiliza tokens existentes (ver TOKENS.md)

---

## 8. Contribuir un token nuevo

Antes de crear:
- [ ] Es semántico (representa una decisión, no un valor crudo)
- [ ] Soporta ambos temas (Dark/Light)
- [ ] No duplica un token existente con otro nombre
- [ ] Nunca es específico de una sola pantalla

---

## 9. Contribuir un patrón nuevo

Antes de crear:
- [ ] La interacción es reutilizable en más de un lugar
- [ ] Un patrón existente no puede extenderse para cubrirlo
- [ ] Incluye recuperación de errores documentada
- [ ] Considera accesibilidad

---

## 10. Contribuciones de accesibilidad

Nunca se rechazan por afectar "solo a una minoría de usuarios" — toda mejora de accesibilidad beneficia a todo el producto. Incluir siempre que sea posible: testing con teclado, TalkBack, contraste y movimiento reducido.

---

## 11. Testing esperado

| Tipo | Qué valida |
|---|---|
| Revisión de diseño | Consistencia visual (DESIGN.md) |
| Revisión UX | Consistencia de interacción (UX.md) |
| Revisión de accesibilidad | Inclusión (ACCESSIBILITY.md) |
| Testing funcional | Comportamiento esperado |
| Testing de regresión | No rompe comportamiento existente |

---

## 12. Razones comunes de rechazo

- Duplica una solución existente
- Introduce complejidad innecesaria
- Falta documentación
- Ignora accesibilidad
- Hardcodea decisiones de diseño
- Resuelve solo un caso de una pantalla
- Introduce un cambio disruptivo sin plan de migración

Todo rechazo debe incluir feedback constructivo.

---

## 13. Versionado de contribuciones

| Tipo de cambio | Versión |
|---|---|
| Documentación | Parche |
| Corrección de bug | Parche |
| Nuevo token | Menor |
| Nuevo componente | Menor |
| Nuevo patrón | Menor |
| Cambio disruptivo | Mayor |

Ver **GOVERNANCE.md** para el proceso completo de aprobación.

---

## 14. Responsabilidad de cada contribuidor

Seguir los estándares documentados, mantener la documentación al día, preservar accesibilidad, evitar duplicación y dejar el sistema en mejor estado del que se encontró.

---

## 15. Documentos relacionados

Proceso y roles → **GOVERNANCE.md** · Guía específica para agentes IA → **IA_GUIDE.md**


### UI/UX transversal

Para cambios que afecten varias pantallas, consultar y actualizar `UI_UX_STANDARDIZATION.md` junto con `DESIGN.md`, `TOKENS.md`, `COMPONENTS.md` o `PATTERNS.md` según corresponda.
