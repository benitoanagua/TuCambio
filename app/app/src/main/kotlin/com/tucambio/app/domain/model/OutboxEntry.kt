package com.tucambio.app.domain.model

/**
 * Entrada del outbox de sincronización por comandos (PR-31/ADR-004,
 * dependencias y mapeo de ids en ADR-017).
 * Durable en Room; el dispatcher la envía al backend con la misma
 * `idempotencyKey`. El servidor es autoridad: un SENT local nunca implica
 * que el servidor aceptó el hecho — solo que el comando fue entregado.
 *
 * `dependsOnKeys` contiene las `idempotencyKey` de los comandos padre que
 * deben estar SENT antes de enviar esta entrada; `resourceEntityType` +
 * `resourceLocalId` identifican el recurso local que un comando `create-*`
 * materializa, para persistir el id remoto devuelto por el servidor en
 * `remote_id_map`.
 */
data class OutboxEntry(
    val id: String,
    val commandType: String,
    val endpoint: String,
    val payloadJson: String,
    val idempotencyKey: String,
    val organizationId: String?,
    val status: OutboxStatus,
    val attempts: Int,
    val lastError: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val dependsOnKeys: List<String> = emptyList(),
    val resourceEntityType: String? = null,
    val resourceLocalId: String? = null,
    /** Perfil local que originó el comando (ADR-020); null en entradas legadas. */
    val actorProfileId: String? = null,
    /** idempotencyKey del padre que la descartó en cascada (ADR-021); null si fue manual. */
    val discardedByCascadeOf: String? = null,
)

enum class OutboxStatus(val label: String) {
    PENDING("Pendiente"),
    SENT("Enviado"),
    /** Fallo permanente (4xx u org revocada): requiere revisión, no reintento. */
    FAILED("Fallido"),
    /** Dependencia aún no sincronizada (ADR-017): se reevalúa en cada despacho. */
    BLOCKED("Bloqueado"),
    /** Descartado manualmente por ADMIN con motivo; nunca borra el cambio local. */
    DISCARDED("Descartado"),
}

/** Mapeo local→remoto confirmado por el servidor (ADR-017). */
data class RemoteIdMapping(
    val entityType: String,
    val localId: String,
    val organizationId: String,
    val remoteId: String,
)
