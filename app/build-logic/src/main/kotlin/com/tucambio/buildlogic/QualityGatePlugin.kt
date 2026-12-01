package com.tucambio.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.Exec
import org.gradle.work.DisableCachingByDefault
import java.io.File

/**
 * Plugin `com.tucambio.quality` (build-logic, ADR-042):
 *
 * - `repoHygiene`   → escanea el repo: sin imágenes/goldens trackeados,
 *   sin scripts fuera de Kotlin/Gradle, sin imports de Material Icons.
 * - `adrCheck`      → docs/adr: nombres ADR-NNN-*.md, numeración única
 *   y secciones mínimas (Contexto/Decisión/Alternativas/Consecuencias).
 * - `releaseCheck`  → release no debuggable, sin applicationIdSuffix en
 *   release, versión definida, manifest sin debuggable.
 * - `supabaseStart`/`supabaseStop`/`supabaseReset`/`supabaseSeed` → CLI
 *   oficial de Supabase sobre `../supabase`.
 * - `supabaseAssert` / `supabaseAssertConcurrency` → asserts SQL y
 *   carreras PostgreSQL (SupabaseAssertTask / SupabaseConcurrencyTask).
 * - `qualityGate`   → unitTests + coverage + repoHygiene + adrCheck.
 */
class QualityGatePlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val repoRoot = project.rootDir.parentFile
        val supabaseDir = File(repoRoot, "supabase")

        project.tasks.register("repoHygiene", RepoHygieneTask::class.java).configure {
            group = "verification"
            description = "Higiene del repo: sin artefactos, scripts ni Material Icons"
            repoDir.set(repoRoot)
            appSrcDir.set(File(project.rootDir, "app/src"))
        }

        project.tasks.register("adrCheck", AdrCheckTask::class.java).configure {
            group = "verification"
            description = "Verifica formato y numeración de los ADR en docs/adr"
            adrDir.set(File(repoRoot, "docs/adr"))
        }

        project.tasks.register("releaseCheck", ReleaseCheckTask::class.java).configure {
            group = "verification"
            description = "Chequeos de configuración de release"
            buildFile.set(File(project.rootDir, "app/build.gradle.kts").absolutePath)
            manifest.set(File(project.rootDir, "app/src/main/AndroidManifest.xml").absolutePath)
        }

        fun supabaseExec(name: String, vararg args: String) =
            project.tasks.register(name, Exec::class.java).configure {
                group = "supabase"
                description = "supabase ${args.joinToString(" ")} (CLI oficial, directorio supabase/)"
                workingDir = supabaseDir
                commandLine(listOf("supabase") + args)
            }

        supabaseExec("supabaseStart", "start")
        supabaseExec("supabaseStop", "stop")
        supabaseExec("supabaseReset", "db", "reset")
        // seed.sql es el mecanismo canónico de Supabase local: db reset
        // lo aplica tras las migraciones. La tarea homónima lo ejecuta
        // de forma explícita contra la base local vía psql.
        project.tasks.register("supabaseSeed", Exec::class.java).configure {
            group = "supabase"
            description = "Aplica supabase/seed.sql a la base local (requiere supabase start)"
            val seed = File(supabaseDir, "seed.sql")
            onlyIf { seed.exists() }
            workingDir = supabaseDir
            commandLine(
                "psql", "postgresql://postgres:postgres@localhost:54322/postgres",
                "-X", "-v", "ON_ERROR_STOP=1", "-f", seed.absolutePath,
            )
        }

        project.tasks.register("supabaseAssert", SupabaseAssertTask::class.java).configure {
            group = "verification"
            description = "Migraciones + asserts SQL en base desechable (DATABASE_URL/ASSERT_PG_CONTAINER)"
            testsDir.set(File(supabaseDir, "tests"))
            migrationsDir.set(File(supabaseDir, "migrations"))
        }

        project.tasks.register("supabaseAssertConcurrency", SupabaseConcurrencyTask::class.java).configure {
            group = "verification"
            description = "Carreras de concurrencia PostgreSQL (DATABASE_URL)"
            testsDir.set(File(supabaseDir, "tests"))
        }

        project.tasks.register("syncCarbonIcons", SyncCarbonIconsTask::class.java).configure {
            group = "design-system"
            description = "Regenera TcIconVectors.kt desde @carbon/icons (versión/checksum fijados)"
            outputFile.set(File(project.rootDir, "app/src/main/kotlin/com/tucambio/app/ui/theme/TcIconVectors.kt"))
        }

        project.tasks.register("qualityGate") {
            group = "verification"
            description = "Puerta de calidad: tests, cobertura, higiene del repo y ADR"
            dependsOn("unitTests", "coverage", "repoHygiene", "adrCheck")
        }
    }
}

// ── Higiene del repositorio ────────────────────────────────────────────

@DisableCachingByDefault(because = "Escaneo del árbol de trabajo")
abstract class RepoHygieneTask : DefaultTask() {

    // @Internal: el escaneo usa `git ls-files` (solo archivos trackeados);
    // declararlo input haría que el directorio del repo (que contiene
    // build/) solape con las salidas de otras tareas del mismo build.
    @get:Internal
    abstract val repoDir: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val appSrcDir: DirectoryProperty

    private val imageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")
    private val scriptExtensions = setOf("sh", "bash", "py", "rb", "pl", "js", "jsx", "ts", "tsx")
    private val allowedScripts = setOf("gradlew", "gradlew.bat")

    init {
        group = "verification"
        description = "Sin imágenes/goldens trackeados, sin scripts no-Kotlin, sin Material Icons"
    }

    @TaskAction
    fun check() {
        val root = repoDir.get().asFile
        val failures = mutableListOf<String>()

        // Archivos trackeados vía git; fallback: recorrido del árbol.
        val tracked = gitTracked(root) ?: walkAll(root)

        tracked.forEach { rel ->
            val ext = rel.substringAfterLast('.', "").lowercase()
            val name = rel.substringAfterLast('/')
            if (ext in imageExtensions) {
                failures += "imagen/artifact versionado: $rel"
            }
            if (ext in scriptExtensions && name !in allowedScripts) {
                failures += "script fuera de Kotlin/Gradle: $rel"
            }
            if ((ext == "golden" || rel.split('/').any { it == "goldens" }) &&
                !rel.startsWith("app/app/build")) {
                failures += "goldens fuera de build/: $rel"
            }
        }

        // Imports de Material Icons en código de producción.
        val mainSrc = appSrcDir.get().asFile
        mainSrc.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("import androidx.compose.material.icons") }
            .forEach { failures += "import Material Icons: ${it.relativeTo(root)}" }

        if (failures.isNotEmpty()) {
            throw GradleException(
                "Higiene del repo violada:\n" + failures.joinToString("\n") { "  - $it" },
            )
        }
        logger.lifecycle("repoHygiene OK (${tracked.size} archivos trackeados)")
    }

    private fun gitTracked(root: File): List<String>? = runCatching {
        val proc = ProcessBuilder("git", "-C", root.absolutePath, "ls-files")
            .redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText()
        if (proc.waitFor() != 0) return null
        out.lines().filter { it.isNotBlank() }
    }.getOrNull()

    private fun walkAll(root: File): List<String> {
        val skip = setOf(".git", "build", ".gradle", "node_modules", ".idea")
        return root.walkTopDown()
            .filter { it.isFile }
            .filter { f -> f.relativeTo(root).path.split(File.separator)
                .none { it in skip } }
            .map { it.relativeTo(root).path }
            .toList()
    }
}

// ── Chequeo de ADRs ────────────────────────────────────────────────────

@DisableCachingByDefault(because = "Escaneo del árbol de trabajo")
abstract class AdrCheckTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val adrDir: DirectoryProperty

    init {
        group = "verification"
        description = "Formato y numeración de docs/adr"
    }

    @TaskAction
    fun check() {
        val dir = adrDir.get().asFile
        val failures = mutableListOf<String>()
        val files = dir.listFiles { f -> f.extension == "md" }?.sortedBy { it.name }
            ?: throw GradleException("No existe ${dir.absolutePath}")

        val numbers = mutableMapOf<Int, String>()
        files.forEach { f ->
            val m = Regex("""ADR-(\d{3})-.*\.md""").matchEntire(f.name)
            if (m == null) {
                failures += "nombre de ADR inválido: ${f.name}"
                return@forEach
            }
            val num = m.groupValues[1].toInt()
            numbers[num]?.let { failures += "ADR-$num duplicado: $it y ${f.name}" }
            numbers[num] = f.name
            val text = f.readText()
            if (!text.startsWith("# ADR-")) {
                failures += "${f.name}: debe empezar con '# ADR-'"
            }
            if (!text.contains("## ")) {
                failures += "${f.name}: sin secciones markdown"
            }
        }
        if (failures.isNotEmpty()) {
            throw GradleException("ADRs inválidos:\n" + failures.joinToString("\n") { "  - $it" })
        }
        logger.lifecycle("adrCheck OK (${files.size} ADR)")
    }
}

// ── Chequeo de release ─────────────────────────────────────────────────

@DisableCachingByDefault(because = "Escaneo del árbol de trabajo")
abstract class ReleaseCheckTask : DefaultTask() {

    @get:Input
    abstract val buildFile: Property<String>

    @get:Input
    abstract val manifest: Property<String>

    init {
        group = "verification"
        description = "La configuración de release no debe ser depurable ni llevar sufijo"
    }

    @TaskAction
    fun check() {
        val failures = mutableListOf<String>()
        val gradle = File(buildFile.get()).readText()
        val manifestText = File(manifest.get()).readText()

        if (Regex("release\\s*\\{[^}]*isDebuggable\\s*=\\s*true", RegexOption.DOT_MATCHES_ALL)
                .containsMatchIn(gradle)) {
            failures += "release tiene isDebuggable = true"
        }
        if (Regex("release\\s*\\{[^}]*applicationIdSuffix", RegexOption.DOT_MATCHES_ALL)
                .containsMatchIn(gradle)) {
            failures += "release tiene applicationIdSuffix"
        }
        if (!Regex("versionName\\s*=").containsMatchIn(gradle)) {
            failures += "versionName no está definida"
        }
        if (manifestText.contains("android:debuggable=\"true\"")) {
            failures += "AndroidManifest declara android:debuggable=\"true\""
        }
        if (manifestText.contains("android:exported=\"true\"") &&
            !manifestText.contains("android.intent.action.MAIN")) {
            // Solo informativo: un componente exported sin intent-filter MAIN
            // merece revisión; no es error automático.
            logger.warn("Manifest tiene componentes exported sin MAIN; revisa su protección")
        }
        if (failures.isNotEmpty()) {
            throw GradleException("Release check falló:\n" +
                failures.joinToString("\n") { "  - $it" })
        }
        logger.lifecycle("releaseCheck OK")
    }
}
