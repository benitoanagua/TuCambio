# GOVERNANCE.md

## Gobernanza del Design System — TuCambio

> **Versión:** 1.0
> **Estado:** Canónico
> **Design Influence:** IBM Carbon Design System — el modelo de gobernanza de TuCambio (principio de fuente única, proceso de cambio, quality gates, versionado semántico y política de deprecación) está inspirado en las prácticas de evolución de Carbon adaptadas a un equipo pequeño de producto fintech.

---

## 1. Propósito

Define cómo evoluciona el Design System de TuCambio sin perder consistencia. Un Design System es un producto: requiere ownership, revisión y mejora continua.

---

## 2. Filosofía

**Reusar antes que extender. Extender antes que crear. Crear solo cuando es necesario.**

La consistencia vale más que la velocidad: cada adición aumenta la complejidad del sistema completo.

---

## 3. Principio de fuente única

Cada decisión de diseño vive en un único documento canónico:

| Decisión | Documento |
|---|---|
| Visual | DESIGN.md |
| Valores de token | TOKENS.md |
| Componentes | COMPONENTS.md |
| Interacción | PATTERNS.md |
| Experiencia | UX.md |
| Contenido | CONTENT.md |
| Motion | MOTION.md |
| Accesibilidad | ACCESSIBILITY.md |
| Agentes IA | IA_GUIDE.md |

Ninguna regla debe duplicarse entre documentos.

---

## 4. Proceso de cambio

```
Necesidad → Propuesta → Revisión → Aprobación → Implementación → Documentación → Testing → Release
```

Saltarse un paso introduce riesgo de mantenimiento a largo plazo.

---

## 5. Marco de decisión

Antes de introducir cualquier cambio:

1. ¿Ya existe algo que resuelva esto?
2. ¿Se puede extender lo existente?
3. ¿Se puede componer con lo existente?
4. ¿Se va a reutilizar en más de una pantalla/rol?
5. ¿Simplifica el sistema?
6. ¿Aumenta la consistencia?

Si alguna respuesta es negativa, reconsiderar la propuesta.

---

## 6. Categorías de cambio

| Categoría | Requiere |
|---|---|
| Nuevo token | Justificación semántica + verificación de no-duplicación |
| Nuevo componente | Revisión de arquitectura, API, accesibilidad |
| Nuevo patrón | Validación UX, casos de recuperación documentados |
| Nueva guía | Mejora medible, aplicable a más de un rol/feature |
| Cambio disruptivo | Estrategia de migración, período de aviso |

---

## 7. Quality Gates

Toda contribución debe pasar:

- **Revisión de arquitectura** — consistente, reutilizable, componible
- **Revisión UX** — usable, predecible (ver UX.md)
- **Revisión visual** — sigue DESIGN.md y TOKENS.md
- **Revisión de accesibilidad** — ver ACCESSIBILITY.md
- **Revisión de ingeniería** — mantenible, testeable
- **Revisión de documentación** — completa y actualizada

---

## 8. Roles

| Rol | Responsabilidad |
|---|---|
| **Design System Owner** | Mantiene el sistema, revisa propuestas, documenta |
| **Product Designers** | Usan el sistema, proponen mejoras, documentan casos |
| **Android Engineers** | Implementan, reportan inconsistencias, proponen mejoras técnicas |
| **Product Owner** | Aprueba cambios, prioriza trabajo, asegura adopción |
| **Agentes IA** | Actúan como mantenedores, no creadores — ver IA_GUIDE.md |

---

## 9. Versionado

Semantic Versioning (`MAYOR.MENOR.PARCHE`):

- **Mayor** — cambios disruptivos (token renombrado, componente eliminado, rediseño de patrón)
- **Menor** — adiciones compatibles (nuevo componente, nuevo token, nueva guía)
- **Parche** — documentación, correcciones de accesibilidad, clarificaciones

---

## 10. Política de deprecación

Preferir deprecar antes que eliminar. Todo elemento deprecado debe incluir: razón, reemplazo, guía de migración, versión planeada de remoción. Debe seguir funcionando durante el período de migración siempre que sea posible.

---

## 11. Excepciones

Una excepción a una guideline solo se permite si:

1. Se justifica documentando por qué la regla no aplica
2. Es temporal o estratégicamente necesaria
3. Tiene owner y fecha de revisión
4. Incluye plan de remediación si es temporal

---

## 12. Métricas de salud del sistema

- % de pantallas que usan componentes del sistema (vs. UI ad hoc)
- % de pantallas que cumplen WCAG AA
- Tokens/componentes duplicados detectados
- Cobertura de documentación
- Tiempo de implementación de nuevas features

---

## 13. Roadmap

**Corto plazo (1–3 meses):** completar documentación de componentes existentes, capacitar al equipo en el nuevo set de documentos.
**Mediano plazo (3–6 meses):** adaptar a tablets/foldables, validar el tema claro en producción.
**Largo plazo (6–12 meses):** explorar accesibilidad avanzada (alto contraste, TalkBack completo en todos los flujos financieros).

---

## 14. Documentos relacionados

Cómo proponer un cambio → **CONTRIBUTING.md** · Cómo debe operar un agente IA dentro de este proceso → **IA_GUIDE.md**
