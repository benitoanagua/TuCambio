# ACCESSIBILITY.md

## Accesibilidad — TuCambio Design System

> **Versión:** 1.0
> **Estado:** Canónico
> **Estándar objetivo:** WCAG 2.1 AA
> **Implementación:** IBM Carbon Design System — TuCambio implementa el principio de Carbon de "Accessibility by default" como requisito de calidad, no como mejora opcional (ADR-034). Las reglas de contraste, áreas de toque, foco visible y navegación por TalkBack siguen las mejores prácticas de Carbon adaptadas a Android.

---

## 1. Propósito

La accesibilidad es un atributo de calidad del producto, no una mejora opcional. En TuCambio, además, es un requisito operativo: todos los perfiles (socios, operaciones, tasas, administración) usan la app en condiciones reales de trabajo (poca luz, prisa, dispositivos de gama media), y errores de accesibilidad se traducen directamente en errores financieros.

---

## 2. Principios (POUR)

- **Perceptible** — ninguna información depende solo de color, forma o posición.
- **Operable** — toda interacción funciona con touch y con TalkBack/lector de pantalla.
- **Comprensible** — el usuario siempre entiende qué pasó, qué puede hacer y cómo recuperarse.
- **Robusto** — compatible con los servicios de accesibilidad de Android.

---

## 3. Reglas visuales (complementan DESIGN.md)

| Requisito | Valor |
|---|---|
| Contraste texto normal | ≥ 4.5:1 |
| Contraste texto grande | ≥ 3:1 |
| Área de toque mínima | 48×48dp (`TcSpacing.TouchTarget`) |
| Espaciado mínimo entre objetivos táctiles | 12dp (`MinTouchGap`) |
| Foco visible | Borde 1.5dp `BorderFocus` en todo elemento interactivo |

Estos valores deben cumplirse en **ambos temas** (Dark y Light) — ver TOKENS.md §7.

---

## 4. Color y significado

Color nunca es el único indicador. Ejemplos obligatorios en TuCambio:

- Estado de una operación, movimiento o evidencia: color semántico **+** `TcStatusChip` con texto (`Pendiente`, `En verificación`, `Finalizada`, `Rechazada`)
- Estado de sincronización: chip con texto (`Pendiente`, `Bloqueado`, `Fallido`), nunca solo un ícono o un color
- Diferencia en cierre de caja: color **+** signo numérico explícito (`+`/`-`) y moneda, nunca solo rojo/verde
- Errores de formulario: color de borde **+** texto de ayuda con la explicación

---

## 5. Navegación por teclado / TalkBack

- Orden de foco lógico (arriba→abajo, izquierda→derecha)
- Ningún trampa de teclado
- `Escape` cierra overlays; `Enter` activa la acción primaria
- Cada elemento interactivo expone: rol semántico, nombre accesible, estado

```kotlin
Modifier.semantics {
    contentDescription = "Saldo: $12,450.80"
    role = Role.Button
}
```

---

## 6. Formularios

- Labels siempre visibles (nunca solo placeholder)
- Errores identifican: campo afectado, motivo, acción de corrección (ver **CONTENT.md** §8)
- Validación temprana, no solo al enviar

---

## 7. Iconos

- `contentDescription` obligatorio en todo ícono interactivo
- Iconos decorativos ocultos para lectores de pantalla

---

## 8. Motion y accesibilidad

Ver **MOTION.md** §7. Con movimiento reducido activado: se elimina el resplandor del *Live Rate Pulse* pero el valor numérico se sigue actualizando; ninguna jerarquía de información depende del movimiento.

---

## 9. Prevención de errores

- Confirmación obligatoria en acciones irreversibles (cierre de caja, liquidación, rechazo, cancelación, descarte de comando) — ver PATTERNS.md §6
- Valores por defecto sensatos (ej. fecha de hoy pre-seleccionada en filtros)
- Entradas restringidas cuando el dominio es conocido (montos numéricos, fechas con selector)

---

## 10. Testing de accesibilidad

| Tipo | Ejemplos |
|---|---|
| Automatizado | Validación semántica, análisis de contraste, linting de accesibilidad |
| Manual | Navegación por teclado, TalkBack, zoom, modo alto contraste, movimiento reducido |
| Con usuarios | Validación con personas que usan tecnología asistiva, cuando sea posible |

---

## 11. Reglas

### MUST
- Soportar navegación por teclado y TalkBack
- Exponer información semántica en cada componente
- Mantener foco visible en todo momento
- Preservar accesibilidad en ambos temas

### MUST NOT
- Usar color como único indicador
- Ocultar el indicador de foco
- Crear trampas de teclado
- Depender solo del hover (TuCambio es táctil primero)
- Bloquear el escalado de texto del sistema

---

## 12. Checklist de revisión

- [ ] Contraste AA cumplido en ambos temas
- [ ] Áreas de toque ≥48×48dp
- [ ] Foco visible y navegación lógica
- [ ] `contentDescription` en iconos interactivos
- [ ] Ningún estado depende solo de color o movimiento
- [ ] Errores y validaciones son comprensibles sin contexto técnico

---

## 13. Gobernanza

Toda regresión de accesibilidad se trata como un defecto funcional, con la misma prioridad. Excepciones deben documentarse, justificarse y tener plan de remediación (ver **GOVERNANCE.md**).

---

## 14. Documentos relacionados

Reglas visuales base → **DESIGN.md** · Componentes → **COMPONENTS.md** · Copy de errores → **CONTENT.md** · Motion → **MOTION.md**

---

## 15. Checklist TalkBack reproducible (pendiente de validación en dispositivo)

Validación manual pendiente (gap G-AUX-03): ejecutar en un dispositivo físico con TalkBack activado (Ajustes → Accesibilidad → TalkBack) y TalkBack siguiendo el foco. Marcar cada punto; cualquier fallo es un defecto funcional.

- [ ] **Inicio de sesión:** el selector de perfil anuncia nombre y rol; el campo PIN se anuncia como "campo de contraseña" o equivalente y no repite dígitos.
- [ ] **Home:** cada `TcTileGrid`/acceso se anuncia como botón con su etiqueta; el banner offline se anuncia una vez (no en cada recomposición).
- [ ] **Barra inferior y *Más*:** solo se anuncian los destinos permitidos por el perfil; un deep link sin capacidad redirige a Inicio sin pantalla intermedia confusa.
- [ ] **Operaciones/Movimientos:** `TcOperationCard`/`TcMovementCard` se anuncian como un elemento accionable con tipo, monto con moneda, par y estado (label legible, no código).
- [ ] **Chips de estado:** `TcStatusChip`/`TcSyncChip` se anuncian como texto informativo, **sin** anunciarse como botón (G-AUX-03).
- [ ] **Acciones de transición:** solo se anuncian las acciones válidas para el estado y la capacidad; las destructivas (rechazar, cancelar, descartar, cierre forzado) se anuncian con su etiqueta completa antes de confirmar.
- [ ] **Diálogos:** el foco entra al diálogo, queda atrapado dentro y regresa al control que lo abrió; `TcConfirmationDialog` anuncia título y consecuencia.
- [ ] **Campos de formulario:** `TcTextField` anuncia etiqueta, error de validación y estado (obligatorio/opcional); el teclado numérico se usa donde corresponde (montos, PIN).
- [ ] **Tasas/Caja/Liquidaciones:** `TcRateCard` anuncia par, compra, venta y vigencia; el cierre forzado anuncia que es una acción destructiva.
- [ ] **Sincronización:** `TcSyncChip` anuncia el estado del outbox en lenguaje llano; los motivos de descarte/restauración se leen completos.
- [ ] **Widget:** las filas de cotización se anuncian con par y tasas; la marca de actualización es understandable.
- [ ] **Tema claro/oscuro/sistema:** el cambio desde *Más → Apariencia* se aplica sin reiniciar y los contrastes se mantienen en ambos temas (ver `TcColorContrastTest`).
- [ ] **Escalado de texto:** con tamaño de fuente del sistema al máximo, ninguna pantalla corta acciones primarias ni solapa texto.
- [ ] **Exploración por gestos:** todas las acciones alcanzables sin mirar la pantalla (swipe por la barra inferior, *Más*).

Registro de la sesión: fecha, dispositivo, versión de Android y TalkBack, capturas o notas por punto. Resultado: **pendiente de validación manual** hasta completar esta lista en dispositivo.
