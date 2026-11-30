# ADR-012 — OCR estructurado como sugerencias editables (D12)

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

G-AUX-06: el OCR on-device (ML Kit) devolvía texto libre. D12 decide:
extracción estructurada de monto, fecha, referencia e institución como
**sugerencias editables**; nunca autoconfirman ni modifican el movimiento.

## Decisión

1. `OcrSuggestions` (domain/service) parsea el texto reconocido con reglas
   deterministas y offline: primer monto con moneda reconocible, primera
   fecha en formatos comunes (dd/mm/aaaa, aaaa-mm-dd), primera referencia
   alfanumérica larga y primera institución de una lista de alias conocidos.
   Todo resultado es `null` si no hay coincidencia — nunca se inventa.
2. La UI muestra las sugerencias en campos **editables** junto al texto OCR.
   El usuario revisa y, si quiere, usa "Registrar movimiento" que crea un
   movimiento en estado DECLARADO por el flujo normal (sigue requiriendo
   verificación). Nada se confirma automáticamente.
3. Sin datos salen del dispositivo: el parseo es local y puro (testeable).

## Alternativas descartadas

- OCR en la nube / LLM: viola offline-first y privacidad de comprobantes.
- Autocompletar y confirmar el movimiento directamente: D12 lo prohíbe.
- Modelo ML de extracción: sobredimensionado; reglas deterministas cubren
  los formatos del dominio y son auditables.

## Consecuencias

- Nuevo `domain/service/OcrSuggestions.kt` + tests unitarios con textos
  sintéticos (nunca comprobantes reales).
- `EvidencesScreen` muestra sugerencias editables y el botón de registro.
