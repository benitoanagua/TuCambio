#!/usr/bin/env bash
# Cobertura JaCoCo de la suite unitaria (XML + HTML).
# Salida: app/build/reports/jacoco/jacocoTestReport/{jacocoTestReport.xml,html/}
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/app"
./gradlew --console=plain :app:jacocoTestReport
