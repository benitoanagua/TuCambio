#!/usr/bin/env bash
# Pipeline completo sin emulador + recolección de evidencias en artifacts/.
# Genera: resumen de tests, fallos, cobertura XML/HTML y capturas/diffs
# de regresión visual en <repo>/artifacts/{reports,screenshots,test-results}.
set -uo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/app"

STATUS=0
./gradlew --console=plain \
    :app:assembleDebug \
    :app:testDebugUnitTest \
    :app:verifyRoborazziDebug \
    :app:jacocoTestReport || STATUS=$?

ARTIFACTS="$ROOT/artifacts"
mkdir -p "$ARTIFACTS/reports" "$ARTIFACTS/screenshots" "$ARTIFACTS/test-results"

# Resultados JUnit
cp -r build/test-results/testDebugUnitTest/. "$ARTIFACTS/test-results/" 2>/dev/null || true
cp -r build/reports/tests/testDebugUnitTest "$ARTIFACTS/reports/test-report-html" 2>/dev/null || true

# Cobertura
cp build/reports/jacoco/jacocoTestReport/jacocoTestReport.xml "$ARTIFACTS/reports/" 2>/dev/null || true
cp -r build/reports/jacoco/jacocoTestReport/html "$ARTIFACTS/reports/jacoco-html" 2>/dev/null || true

# Capturas y diffs de Roborazzi
cp -r app/src/test/screenshots "$ARTIFACTS/screenshots/roborazzi-goldens" 2>/dev/null || true
cp -r app/build/outputs/roborazzi "$ARTIFACTS/screenshots/roborazzi-actual" 2>/dev/null || true

echo "Evidencias en $ARTIFACTS"
exit "$STATUS"
