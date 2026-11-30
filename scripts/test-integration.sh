#!/usr/bin/env bash
# Pruebas de integración local: Room en memoria, migraciones, DataStore,
# casos de uso y flujos funcionales completos bajo Robolectric (sin AVD).
# En este proyecto viven en la misma sourceSet test; el filtro por defecto
# selecciona las suites de integración. Acepta filtros extra de Gradle.
#
# Uso:  ./scripts/test-integration.sh
#       ./scripts/test-integration.sh --tests "com.tucambio.app.FlowTest"
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/app"
./gradlew --console=plain :app:testDebugUnitTest \
    --tests "com.tucambio.app.FlowTest" \
    --tests "com.tucambio.app.RoomSchemaMigrationTest" \
    --tests "com.tucambio.app.MigrationTest" \
    --tests "com.tucambio.app.SyncHardeningTest" \
    --tests "com.tucambio.app.CommandSyncTest" \
    --tests "com.tucambio.app.CommandSyncDependencyTest" \
    --tests "com.tucambio.app.SyncUseCaseTest" \
    --tests "com.tucambio.app.SyncContractTest" \
    --tests "com.tucambio.app.OrganizationContextTest" \
    --tests "com.tucambio.app.data.local.DataStoreStoresTest" \
    --tests "com.tucambio.app.ui.AppViewModelTest" \
    "$@"
