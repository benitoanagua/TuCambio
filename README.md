# TuCambio

Plataforma libre, abierta, genérica y multimoneda para operadores de cambio: gestión de operaciones compra/venta, movimientos y evidencias, tasas, destinos de pago, multimoneda y cierre de caja — **offline-first** en el dispositivo.

El repositorio es un monorepo con cuatro componentes:

| Ruta | Qué es |
|---|---|
| [`app/`](app/) | App Android (Kotlin, Jetpack Compose, Room). Funciona completamente en local; sincroniza por comandos cuando hay backend. |
| [`backend/`](backend/) | API Kotlin/JVM + Ktor. Valida identidad con Supabase Auth y autoriza multi-tenant en PostgreSQL. |
| [`supabase/`](supabase/) | PostgreSQL, Auth, Storage, RLS y servicios complementarios (migraciones SQL incluidas). |
| [`cloudrun/`](cloudrun/) | Guía de despliegue del backend en Google Cloud Run. |
| [`contracts/vectors/`](contracts/vectors/) | Vectores de paridad compartidos app/backend (fixtures de tests). |
| [`especificacion/`](especificacion/) | Especificación funcional y de negocio — autoridad sobre reglas de dominio. |
| [`docs/`](docs/) | ADRs, design system `Tc*` de la app y estrategia de testing. Índice en [`docs/README.md`](docs/README.md). |
| [`DESIGN.md`](DESIGN.md) | Índice del design system. |

## Desarrollo rápido

### App Android

```bash
cd app
./gradlew :app:assembleDebug     # APK debug
./gradlew :app:installDebug      # instalar en dispositivo/emulador
```

Testing sin emulador (todo en JVM con Robolectric; detalle en
[`docs/testing/testing-strategy.md`](docs/testing/testing-strategy.md)):

```bash
./gradlew visualRecord           # 1ª vez: graba la baseline visual (no versionada)
./gradlew testAll                # unit + E2E + regresión visual + cobertura + galería
./gradlew e2eGallery             # regenera build/reports/e2e-gallery/index.html
```

### Backend

```bash
cd backend
gradle run                       # API en :8080 (requiere JDK 21)
```

## Documentación

- **Reglas de negocio**: [`especificacion/`](especificacion/) — la UI y el
  código no redefinen lo que aquí se especifica.
- **Decisiones de arquitectura**: [`docs/adr/`](docs/adr/).
- **UI/UX**: [`DESIGN.md`](DESIGN.md) y [`docs/design-system/`](docs/design-system/).
- **Backend/Supabase**: [`backend/README.md`](backend/README.md),
  [`supabase/README.md`](supabase/README.md), [`cloudrun/README.md`](cloudrun/README.md).
