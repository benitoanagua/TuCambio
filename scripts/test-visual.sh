#!/usr/bin/env bash
# Regresión visual Roborazzi.
#   ./scripts/test-visual.sh verify   -> compara contra golden files (falla si hay diff)
#   ./scripts/test-visual.sh record   -> regraba golden files (REVISION MANUAL OBLIGATORIA)
#   ./scripts/test-visual.sh compare  -> genera imágenes de comparación en build/outputs/roborazzi
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/app"
MODE="${1:-verify}"
case "$MODE" in
    verify) TASK=":app:verifyRoborazziDebug" ;;
    record) TASK=":app:recordRoborazziDebug" ;;
    compare) TASK=":app:compareRoborazziDebug" ;;
    *) echo "Uso: $0 [verify|record|compare]" >&2; exit 2 ;;
esac
./gradlew --console=plain "$TASK" --tests "com.tucambio.app.ui.snapshots.*" "$@"
