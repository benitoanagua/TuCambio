#!/usr/bin/env bash
# Ejecuta TODAS las pruebas sin emulador: compilación + tests unitarios
# (JVM + Robolectric + Room + DataStore + Compose/Roborazzi) + cobertura.
# No requiere ADB ni Android Emulator.
#
# Uso:  ./scripts/test-all.sh            (desde la raíz del repo TuCambio)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/app"
./gradlew --console=plain \
    :app:assembleDebug \
    :app:testDebugUnitTest \
    :app:verifyRoborazziDebug \
    :app:jacocoTestReport
