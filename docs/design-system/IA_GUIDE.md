# IA_GUIDE.md

## Guía para Agentes IA — TuCambio Design System

> **Versión:** 1.0
> **Estado:** Canónico
> **Audiencia:** cualquier agente IA que modifique código, diseño o documentación de TuCambio.
> **Implementación:** IBM Carbon Design System — reusar antes que crear, tokens en lugar de valores literales, consistencia y accesibilidad como requisito. TuCambio implementa Carbon de forma nativa en Compose (ADR-034); los nombres de proveedor no aparecen en las APIs `Tc*`.

---

## 1. Propósito

Consolida lo que un agente debe hacer antes, durante y después de modificar la UI de TuCambio. Un agente se comporta como **mantenedor del sistema, no como creador**: reutilizar y extender antes que construir desde cero.

---

## 2. Orden de lectura obligatorio

1. **DESIGN.md** — reglas visuales
2. **TOKENS.md** — valores permitidos
3. **COMPONENTS.md** — qué existe y qué se está migrando
4. **PATTERNS.md** — interacciones recurrentes
5. **UX.md** — flujo, capacidades y sincronización
6. **CONTENT.md** — terminología y copy
7. **MOTION.md** / **ACCESSIBILITY.md** — si hay animación o interacción
8. **COMPONENTS.md** — qué componentes `Tc*` y de dominio existen para la pantalla que se toca

Específico de TuCambio:

9. `especificacion/` — **autoridad funcional**. La UI no redefine reglas de negocio.
10. `especificacion/09-estados/` y `OperationStatus` (`domain/model/Operation.kt`) — máquina de estados de la operación. **No duplicar lógica de transiciones en la UI**: usar `allowedTransitions()` / `canTransitionTo()`.
11. `especificacion/14-permisos/` y `RoleCapabilities` (`domain/model/UserProfile.kt`) — qué capacidad ve qué pantalla.
12. `docs/adr/` — decisiones vigentes, p. ej. ADR-018 (pantalla de sincronización) y ADR-011 (cierre de caja).

---

## 3. Regla de oro: reusar → extender → crear

```
¿Ya existe un componente/patrón/token que resuelve esto?
        │
        ├── Sí → reutilizarlo tal cual
        ├── Parcialmente → extenderlo (variante, no componente nuevo)
        └── No → crear, documentándolo en COMPONENTS.md
```

Nunca crear una variante para una sola pantalla: si es específico de una pantalla, se queda en `ui/screens/`.

---

## 4. Jerarquía de acciones

| Intención | Componente |
|---|---|
| Objetivo principal del contexto | `TcPrimaryButton` |
| Alternativa importante | `TcSecondaryButton` |
| Navegación/acción terciaria | `TcTextButton` |
| Eliminar, rechazar, cancelar definitivamente | `TcDangerButton` |

Una sola acción primaria por contexto visible (cards, headers, formularios, estados vacíos). En una card, separar `contenido → metadata → acciones`. En pantallas edge-to-edge, comprobar `WindowInsets` antes de tocar el padding superior.

## 5. Reglas absolutas

```
NUNCA:
• hardcodear color, tipografía, espaciado o radio
• usar colores de banderas nacionales para representar monedas u operaciones
• representar Compra/Venta con colores de estado (Success, Error, Warning)
• asumir un par de monedas fijo: TuCambio es multimoneda (CurrencyPair)
• mostrar un importe sin su código de moneda
• introducir animación con rebote (bounce)
• inventar terminología fuera del glosario (CONTENT.md §7)
• decidir visibilidad con `role == …`: usar siempre `profile.can(Capability.X)`
• mostrar como deshabilitada una acción que el perfil no tiene
• bloquear un flujo por falta de conexión
• duplicar la lógica de transiciones de estado en la UI
• mostrar al usuario un código técnico (FINALIZADA, BLOCKED): usar `label`
• dejar un flujo financiero sin manejo de error y recuperación
• dejar sin contentDescription un IconButton

SIEMPRE:
• usar TcSpacing, TcType/TcTypography, TcColor y TcComponentTokens
• verificar accesibilidad (contraste, foco, contentDescription) antes de cerrar un cambio de UI
• actualizar la documentación afectada en el mismo cambio
• preservar la navegación y la jerarquía existentes por capacidad
• mencionar que el sistema implementa IBM Carbon de forma nativa (ADR-034), sin exponer nombres de proveedor en las APIs `Tc*`
```

---

## 6. Al modificar el alcance de una pantalla o feature

1. Revisar el impacto en `especificacion/` (si cambia una regla, se cambia primero allí).
2. Si la decisión es nueva o revierte otra, registrar un ADR en `docs/adr/` con el siguiente número libre.
3. Confirmar que la matriz capacidad × pantalla sigue siendo consistente.
4. No agregar narrativa de "qué se hizo hoy" a la especificación; el historial vive en ADRs y git.

## 7. Al crear o modificar un componente

1. Buscar en `COMPONENTS.md` y en `ui/components/`.
2. Si se extiende, documentar la variante en `COMPONENTS.md`.
3. Usar solo tokens de `TOKENS.md`; la geometría de anatomía sale de `TcComponentTokens`.
4. Verificar `ACCESSIBILITY.md`.
5. Confirmar que funciona en Dark y Light sin cambios de API.

## 8. Al escribir copy

- Usar los términos de `CONTENT.md` §7 (Operación, Movimiento, Evidencia, Tasa, Liquidación, Caja…).
- Estructura de error: qué pasó → causa → qué hacer.
- Un término de negocio nuevo se propone primero en la especificación y luego en el glosario.

## 9. Qué NO hacer nunca

- No introducir un cambio visual "de una sola vez" sin revisar los documentos del sistema.
- No proponer un rediseño completo cuando el problema es puntual (GOVERNANCE.md).
- No crear variantes de componentes `Tc*` sin justificarlo en COMPONENTS.md.
- No mezclar especificación con bitácora de cambios.

## 10. Checklist final

- [ ] ¿Reutilicé antes de crear?
- [ ] ¿Usé solo tokens documentados?
- [ ] ¿La capacidad correcta ve esta pantalla/acción?
- [ ] ¿El copy usa el glosario y los importes llevan moneda?
- [ ] ¿Verifiqué accesibilidad?
- [ ] ¿La transición de estado ofrecida es válida según `OperationStatus`?
- [ ] ¿Compra/Venta usan `TcColor.Compra*` / `TcColor.Venta*`?
- [ ] ¿El flujo funciona sin conexión y comunica la sincronización según UX.md §11?
- [ ] ¿Actualicé la documentación afectada?
- [ ] ¿El cambio es reversible o tiene plan de migración? (GOVERNANCE.md)

## 11. Documentos relacionados

El proceso humano equivalente está en **CONTRIBUTING.md**; las reglas de evolución, en **GOVERNANCE.md**.
