package com.tucambio.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * Puente psql compartido por las tareas de asserts de Supabase.
 * Dos modos, iguales que los scripts originales:
 * - `ASSERT_PG_CONTAINER`: `docker exec -i <c> psql ...`
 * - `DATABASE_URL`: `psql <url>` (la base desechable se crea a partir de
 *   la URL de mantenimiento sin el último segmento de path).
 */
internal object PsqlBridge {

    sealed interface Mode {
        data class Url(val url: String) : Mode
        data class Container(val name: String, val user: String, val adminDb: String) : Mode
    }

    fun modeFromEnv(): Mode? {
        System.getenv("ASSERT_PG_CONTAINER")?.takeIf { it.isNotBlank() }?.let {
            return Mode.Container(
                it,
                System.getenv("PGUSER") ?: "postgres",
                System.getenv("PGDATABASE") ?: "postgres",
            )
        }
        return System.getenv("DATABASE_URL")?.takeIf { it.isNotBlank() }
            ?.let { Mode.Url(it) }
    }

    /** Comando base: `psql` o `docker exec ... psql` con destino `db`. */
    fun baseCommand(mode: Mode, db: String?): List<String> = when (mode) {
        is Mode.Container -> buildList {
            add("docker"); add("exec"); add("-i"); add(mode.name)
            add("psql"); add("-U"); add(mode.user)
            add("-d"); add(db ?: mode.adminDb)
            add("-X"); add("-v"); add("ON_ERROR_STOP=1")
        }
        is Mode.Url -> {
            val target = if (db == null) mode.url
            else mode.url.trimEnd('/').substringBeforeLast('/') + "/" + db
            listOf("psql", target, "-X", "-v", "ON_ERROR_STOP=1")
        }
    }

    /** Ejecuta SQL leyendo el archivo por stdin; devuelve exit code. */
    fun runFile(mode: Mode, db: String?, file: File, log: File? = null): Int {
        val out = log ?: Files.createTempFile("psql-out", ".log").toFile()
        val pb = ProcessBuilder(baseCommand(mode, db)).apply {
            redirectErrorStream(true)
            redirectInput(file)
            redirectOutput(out)
        }
        return pb.start().waitFor()
    }

    /** Ejecuta `-c sql` (o flags extra); devuelve exit code. */
    fun runSql(mode: Mode, db: String?, sql: String, extra: List<String> = emptyList(),
               log: File? = null, appName: String? = null): Int {
        val out = log ?: Files.createTempFile("psql-out", ".log").toFile()
        val pb = ProcessBuilder(
            baseCommand(mode, db) + extra + listOf("-c", sql),
        ).apply {
            redirectErrorStream(true)
            redirectOutput(out)
        }
        appName?.let { pb.environment()["PGAPPNAME"] = it }
        return pb.start().waitFor()
    }

    /** Proceso en segundo plano con `-c sql` y PGAPPNAME (barreras de concurrencia). */
    fun startBackground(mode: Mode, db: String?, sql: String, appName: String,
                        log: File): Process {
        val pb = ProcessBuilder(
            baseCommand(mode, db) + listOf("-c", sql),
        ).apply {
            redirectErrorStream(true)
            redirectOutput(log)
            environment()["PGAPPNAME"] = appName
        }
        return pb.start()
    }

    /** Ejecuta `-c sql` capturando stdout (para consultas de estado). */
    fun query(mode: Mode, db: String?, sql: String): String {
        val pb = ProcessBuilder(
            baseCommand(mode, db) + listOf("-At", "-c", sql),
        ).apply { redirectErrorStream(true) }
        val proc = pb.start()
        val out = proc.inputStream.bufferedReader().readText()
        proc.waitFor()
        return out.trim()
    }
}

/**
 * Porta de `supabase/tests/run_asserts.sh` a Gradle (ADR-042): crea una
 * base desechable, aplica bootstrap + todas las migraciones en orden y
 * ejecuta cada `assert_*.sql`, reportando los fallos. `KEEP_DB=1` conserva
 * la base para depuración; `DATABASE_URL` o `ASSERT_PG_CONTAINER` eligen
 * el modo de conexión.
 */
@DisableCachingByDefault(because = "Test de integración contra PostgreSQL externo")
abstract class SupabaseAssertTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val testsDir: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val migrationsDir: DirectoryProperty

    init {
        group = "verification"
        description = "Aplica migraciones Supabase en una base desechable y ejecuta los asserts SQL"
    }

    @TaskAction
    fun run() {
        val mode = PsqlBridge.modeFromEnv()
            ?: throw org.gradle.api.GradleException(
                "Define DATABASE_URL o ASSERT_PG_CONTAINER para los asserts de Supabase",
            )
        val tests = testsDir.get().asFile
        val migrations = migrationsDir.get().asFile
        val dbName = "tucambio_asserts_${System.currentTimeMillis()}"
        val keepDb = System.getenv("KEEP_DB") == "1"

        fun admin(sql: String) {
            val code = when (mode) {
                is PsqlBridge.Mode.Container -> PsqlBridge.runSql(mode, mode.adminDb, sql)
                is PsqlBridge.Mode.Url -> {
                    val pb = ProcessBuilder(
                        listOf("psql", mode.url, "-X", "-v", "ON_ERROR_STOP=1", "-c", sql),
                    ).apply { redirectErrorStream(true) }
                    pb.start().apply {
                        inputStream.readBytes(); waitFor()
                    }.exitValue()
                }
            }
            check(code == 0) { "Comando admin falló: $sql" }
        }

        try {
            logger.lifecycle("== Creando base desechable: $dbName")
            admin("drop database if exists \"$dbName\"")
            admin("create database \"$dbName\"")

            logger.lifecycle("== bootstrap.sql")
            check(PsqlBridge.runFile(mode, dbName, File(tests, "bootstrap.sql")) == 0) {
                "bootstrap.sql falló"
            }

            val migrationFiles = migrations.listFiles { f -> f.extension == "sql" }
                ?.sortedBy { it.name } ?: emptyList()
            logger.lifecycle("== migraciones (${migrationFiles.size})")
            migrationFiles.forEach { m ->
                val err = File.createTempFile("migration", ".err")
                val code = PsqlBridge.runFile(mode, dbName, m, err)
                if (code != 0) {
                    throw org.gradle.api.GradleException(
                        "FALLO migración ${m.name}:\n${err.readText()}",
                    )
                }
                err.delete()
            }
            logger.lifecycle("Migraciones aplicadas OK.")

            val failed = mutableListOf<String>()
            var passed = 0
            tests.listFiles { f -> f.name.startsWith("assert_") && f.extension == "sql" }
                ?.sortedBy { it.name }?.forEach { assertFile ->
                    val err = File.createTempFile("assert", ".err")
                    val code = PsqlBridge.runFile(mode, dbName, assertFile, err)
                    if (code == 0) {
                        passed++
                        logger.lifecycle("== ${assertFile.name} ... OK")
                    } else {
                        failed += assertFile.name
                        logger.error("== ${assertFile.name} ... FALLO\n${err.readText()}")
                    }
                    err.delete()
                }

            logger.lifecycle("Resultado: $passed asserts OK, ${failed.size} fallidos.")
            if (failed.isNotEmpty()) {
                throw org.gradle.api.GradleException(
                    "Asserts fallidos: ${failed.joinToString(", ")}",
                )
            }
        } finally {
            if (!keepDb) {
                runCatching {
                    when (mode) {
                        is PsqlBridge.Mode.Container -> PsqlBridge.runSql(mode, mode.adminDb,
                            "drop database if exists \"$dbName\"")
                        is PsqlBridge.Mode.Url -> {
                            // DATABASE_URL apunta a la base de mantenimiento.
                            ProcessBuilder(listOf("psql", mode.url,
                                "-X", "-v", "ON_ERROR_STOP=1", "-c",
                                "drop database if exists \"$dbName\"")).start()
                                .waitFor()
                        }
                    }
                }
            }
        }
    }
}
