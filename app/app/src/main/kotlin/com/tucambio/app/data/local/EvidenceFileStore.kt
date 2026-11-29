package com.tucambio.app.data.local

import android.content.Context
import com.tucambio.app.domain.repository.EvidenceFileStore
import java.io.File
import java.util.UUID

/** Almacenamiento privado de evidencias en filesDir/evidence (offline). */
class LocalEvidenceFileStore(context: Context) : EvidenceFileStore {

    private val dir = File(context.filesDir, "evidence").apply { mkdirs() }

    override suspend fun save(fileName: String, bytes: ByteArray): String {
        val safe = com.tucambio.app.application.EvidenceUseCases.safeFileName(fileName)
        val stored = "${UUID.randomUUID()}-$safe"
        File(dir, stored).writeBytes(bytes)
        return stored
    }

    override suspend fun read(storagePath: String): ByteArray {
        val file = File(dir, File(storagePath).name)
        require(file.exists()) { "Evidencia no encontrada: $storagePath" }
        return file.readBytes()
    }

    override suspend fun delete(storagePath: String) {
        File(dir, File(storagePath).name).delete()
    }

    override suspend fun orphanedFiles(referenced: Set<String>, olderThanMs: Long): List<String> {
        val cutoff = System.currentTimeMillis() - olderThanMs
        return dir.listFiles()
            ?.filter { it.isFile && it.name !in referenced && it.lastModified() < cutoff }
            ?.map { it.name }
            .orEmpty()
    }
}
