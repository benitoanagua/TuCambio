#!/usr/bin/env bash
# Solo tests unitarios JVM/Robolectric (sin verificación visual ni cobertura).
# Uso:  ./scripts/test-unit.sh [filtro-gradle-extra]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/app"
./gradlew --console=plain :app:testDebugUnitTest "$@"
