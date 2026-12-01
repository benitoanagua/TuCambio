# ADR-033 — Suite E2E en JVM y capturas de flujo como evidencia

## Contexto

Se necesita validar el flujo principal de negocio de extremo a extremo sin
emulador, y producir capturas de UX por paso para revisión. Las capturas
contienen datos dinámicos (fechas, ids): no son baseline de regresión.

## Decisión

**E2E en JVM** (`app/app/src/test/.../e2e/`, excluido de `unitTests`):

- Robolectric + Compose UI Test montando la app real (`TuCambioApp` +
  `AppContainer` con Room `:memory:`), seed determinista, `SyncGateway`
  falso en memoria y reloj controlado.
- Las pruebas conducen la UI (clicks, texto, navegación) **y** afirman el
  estado en Room/outbox, no solo interacciones.
- Cobertura: camino feliz por rol (Admin, Operaciones, Socio, Tasas) y los
  caminos alternativos críticos (operación expirada, evidencia observada,
  sync offline con outbox pendiente).
- Paquete `com.tucambio.app.e2e`, ejecutable aislado con `./gradlew e2eTests`.
- Sin `Thread.sleep`: `waitUntil`/idling resources y relojes inyectados.
- Determinismo verificado ejecutando la suite 3 veces seguidas.

**Capturas de flujo** (`FlowRecorder.capture`):

- En el momento exacto de cada paso, con Roborazzi `captureRoboImage` sobre
  los roots semánticos (los diálogos son roots aparte). Resolución fija
  (320×470 dp), tema claro por defecto y variante oscura en pasos clave.
- Salida: `app/app/build/outputs/e2e-screens/<flujo>/<rol>/<NN-paso>[-dark].png`
  + sidecar JSON con metadatos del paso. Nunca bajo `src/` ni versionadas.
- Las capturas son **evidencia de UX**, no baseline: no se comparan contra
  goldens. Los goldens de regresión visual son los de `visualVerify`
  (componentes, en `build/roborazzi/goldens/`).
- `./gradlew e2eGallery` genera `build/reports/e2e-gallery/index.html`
  autocontenido (sin JS ni dependencias externas), organizado por flujo y
  rol, con pasos en orden, título, aserción y variante claro/oscuro.
- CI sube la galería y las capturas como artifact `e2e-gallery`.
- Documentación de flujos y qué captura cada paso: `docs/testing/e2e-flows.md`.

## Consecuencias

- `e2eTests` produce las capturas; `e2eGallery` depende de `e2eTests`;
  `testAll` incluye ambas. Una captura fallida falla la prueba.
- La galería se abre con doble clic desde `build/` sin servidor.
- Cambios de UX se revisan en la galería generada, no en diffs de imágenes.
