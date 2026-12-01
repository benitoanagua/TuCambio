# ADR-025 — Sincronización de evidencias: declaración, URL firmada y vínculo

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

La app registra evidencias (`EvidenceUseCases`) con archivo local +
SHA-256 y vínculos locales a operación y/o movimiento. El backend ya
tenía el flujo completo: `POST /tenants/{t}/evidence` (declaración +
`EvidenceUploadGrant` con URL firmada de Supabase Storage),
`PUT` a la URL firmada, `POST /evidence/{id}/complete` (verificación de
tamaño/MIME/SHA-256 en servidor → `available`) y
`command_link_financial_evidence` (vínculos append-only,
`POST /evidence-links`, capability `operations.operate` /
`movements.verify`). Faltaba la mitad app: nada encolaba la subida ni
los vínculos, y el dispatcher solo sabe hacer POST JSON.

## Decisión

- **`upload-evidence`** (`commandType`, endpoint lógico
  `evidence-upload`): no es un POST JSON. `SupabaseSyncGateway.
  sendEvidenceUpload` ejecuta el flujo de tres pasos — declaración con
  `{mimeType, sizeBytes}` → PUT de los bytes a la URL firmada →
  `complete`. Los bytes se leen del `EvidenceFileStore` local en el
  momento del envío (`resourceLocalId`); nunca viajan en el outbox.
  - **Cualquier fallo devuelve `Permanent` → FAILED**, nunca SENT: una
    subida incompleta no se marca como entregada (regla C3). La
    restauración reintenta el flujo completo.
  - El `evidenceId` remoto lo devuelve `complete`/grant y alimenta
    `remote_id_map` (`SyncEntityTypes.EVIDENCE`) vía `Accepted(resourceId)`.
  - Limitación provisional: el servidor no deduplica la declaración;
    un reintento tras fallo parcial puede dejar un registro `pending`
    huérfano en servidor. No se inventa deduplicación cliente-servidor.
- **`link-evidence`** (`POST /evidence-links`): comando JSON normal.
  Payload `{evidenceId, targetType ∈ {OPERATION, MOVEMENT}, targetId}`;
  el dispatcher resuelve los tres ids locales a remotos (evidencia,
  operación/movimiento) y bloquea si falta algún mapeo. `dependsOnKeys`
  incluye `sync-evidence-{id}`: el vínculo nunca precede a la subida.
  Los vínculos son append-only también en servidor: **no existe
    desvínculo remoto** (desvincular en local crea divergencia visible;
    limitación documentada, no se simula con un delete inexistente).
- **Encolado**: `registerEvidence` y `associate` encolan en la misma
  transacción (`txRunner`): upload + un link por destino no nulo.
  `SyncBackfill` cubre evidencias preexistentes; el seed
  (`ev-seed-*`) se excluye y sus destinos seed no generan vínculo.
- **Vectores**: `sync-contract.json` pasa a 12 comandos; ambos
  `SyncContractTest` validan `CreateEvidenceRequest` (declaración) y
  `LinkFinancialEvidenceRequest` (vínculo).

## Consecuencias

- Un fallo de red durante la subida marca FAILED reintentable vía
  restauración; nunca SENT ni BLOCKED eterno por red.
- Evidencia local sin archivo (pérdida de almacenamiento) → FAILED con
  `evidence_bytes_unavailable`, visible en la pantalla de sync.
- El reintento de `upload-evidence` puede crear un segundo registro
  `pending` remoto; solo el último queda `available` y mapeado.
- La evidencia remota queda `available` pero su revisión
  (`POST /evidence/{id}/review`) sigue sin comando de sync: los estados
  de revisión no viajan (limitación registrada, fuera de alcance C3).
