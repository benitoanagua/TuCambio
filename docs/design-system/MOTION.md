# MOTION.md

## Motion Design — TuCambio Design System

> **Versión:** 1.0  
> **Estado:** Canónico  
> **Fuente:** `TcMotion`  
> **Referencia:** movimiento productivo/expresivo de IBM Carbon, implementado en Compose (ADR-034, `TcMotion`).

## 1. Principios

El movimiento explica cambios; no decora la interfaz.

- funcional
- rápido
- predecible
- interrumpible
- accesible
- sin rebote ni overshoot

## 2. Curvas

`TcMotion.Standard` es la curva por defecto. `Entrance`, `Exit` y `Expressive` se usan cuando el contexto justifica una diferencia.

`Emphasis` se conserva como alias de compatibilidad y apunta a `Expressive`; no utiliza una curva con overshoot.

## 3. Duraciones

| Token | Uso |
|---|---|
| `DURATION_MICRO` | press, ripple, feedback inmediato |
| `DURATION_FAST` | cambio corto |
| `DURATION_BASE` | cambio de estado |
| `DURATION_BASE_SLOW` | estado complejo |
| `DURATION_LAYOUT` | aparición/desaparición |
| `DURATION_LAYOUT_MAX` | transición estructural máxima |
| `STAGGER_STEP` | listas, con moderación |

No usar `tween(180)` u otros valores arbitrarios en UI productiva.

## 4. Patrones

### Press

Los botones y tarjetas interactivas pueden usar `PRESS_SCALE` si aporta feedback. Debe ser sutil y no cambiar el layout.

### Loading

El botón conserva tamaño y posición mientras cambia su contenido a progreso.

### Listas

Animar únicamente la inserción, eliminación o cambio relevante. Evitar animar toda la lista en cada recomposición.

### Actualización de tasa

El cambio de tasa puede tener una señal visual breve, pero el nuevo valor y su estado siempre deben ser comprensibles sin movimiento.

## 5. Reduced motion

Cuando el sistema indique movimiento reducido:

- eliminar desplazamientos y escalados no esenciales
- mantener cambios de contenido y estado
- mantener feedback textual y semántico

## 6. Reglas

### MUST
- Usar `TcMotion`.
- Respetar reduced motion.
- Mantener las animaciones cortas y funcionales.

### MUST NOT
- Bounce.
- Overshoot.
- Animaciones decorativas permanentes.
- Movimiento como único indicador de estado.

## Reduced motion

`rememberReducedMotion()` follows Android's animation accessibility setting. Components must avoid using animation as the only way to communicate state.
