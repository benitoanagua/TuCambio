package com.tucambio.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.register
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension

/**
 * Convention plugin `com.tucambio.tucambio-testing` (build-logic).
 *
 * Expone el pipeline de testing sin emulador como tareas de grupo
 * `verification`:
 *
 * - `unitTests`   → `testDebugUnitTest` excluyendo `com.tucambio.app.e2e.*`
 * - `e2eTests`    → task `e2eTest` (solo el paquete E2E; graba capturas)
 * - `visualVerify`/`visualRecord`/`visualCompare` → variantes Roborazzi
 *   limitadas a `com.tucambio.app.ui.snapshots.*`
 * - `coverage`    → `jacocoTestReport` (XML + HTML bajo build/reports/)
 * - `e2eGallery`  → galería HTML de capturas de flujo
 * - `testAll`     → unit + e2e + visual + cobertura + galería
 */
class TuCambioTestingPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        project.pluginManager.withPlugin("com.android.application") {
            configureTesting(project)
        }
    }

    private fun configureTesting(project: Project) {
        // La suite E2E vive en su propio task: mismo classpath y
        // configuración Robolectric que testDebugUnitTest, pero filtrada
        // al paquete e2e y con Roborazzi en modo record (capturas de flujo).
        val e2eTest = project.tasks.register<Test>("e2eTest") {
            group = "verification"
            description = "Pruebas E2E del flujo principal (Robolectric + Compose, sin emulador)"

            // Se resuelve en tiempo de realización: testDebugUnitTest aún no
            // existe cuando se aplica el plugin (AGP lo crea después).
            val unit = project.tasks.named("testDebugUnitTest", Test::class.java).get()
            testClassesDirs = unit.testClassesDirs
            classpath = unit.classpath
            outputs.upToDateWhen { false }

            filter.includeTestsMatching("com.tucambio.app.e2e.*")

            // Misma instrumentación JaCoCo que el resto de tests.
            val jacocoExt = extensions.getByType(JacocoTaskExtension::class.java)
            jacocoExt.setExcludes(listOf("jdk.internal.*"))
            jacocoExt.setDestinationFile(project.layout.buildDirectory
                .file("jacoco/${name}.exec").get().asFile)

            // Propiedades del sistema de testDebugUnitTest (Robolectric,
            // vectores) más el modo record de Roborazzi para las capturas.
            systemProperties.putAll(unit.systemProperties)
            systemProperty("roborazzi.test.record", "true")
            systemProperty("roborazzi.record.filePathStrategy", "relativePathFromCurrentDirectory")

            reports {
                junitXml.required.set(true)
                html.required.set(true)
            }
        }

        // testDebugUnitTest nunca ejecuta la suite E2E.
        project.tasks.matching { it.name == "testDebugUnitTest" }.configureEach {
            (this as? Test)?.filter?.excludeTestsMatching("com.tucambio.app.e2e.*")
        }

        // ── Tareas de ciclo de vida ──────────────────────────────────
        project.tasks.register("unitTests") {
            group = "verification"
            description = "Tests unitarios JVM y Robolectric (sin la suite E2E)"
            dependsOn("testDebugUnitTest")
        }

        project.tasks.register("e2eTests") {
            group = "verification"
            description = "Suite E2E del flujo principal con capturas de UX"
            dependsOn(e2eTest)
        }

        project.tasks.register("coverage") {
            group = "verification"
            description = "Cobertura JaCoCo (XML + HTML) de la suite unitaria"
            dependsOn("jacocoTestReport")
        }

        project.tasks.register<E2eGalleryTask>("e2eGallery") {
            group = "verification"
            description = "Galería HTML de capturas E2E en build/reports/e2e-gallery/"
            dependsOn(e2eTest)
            title.set("TuCambio — capturas de flujos E2E")
            capturesDir.set(project.layout.buildDirectory.dir("outputs/e2e-screens"))
            outputDir.set(project.layout.buildDirectory.dir("reports/e2e-gallery"))
        }

        // Wrappers de Roborazzi: solo la suite de snapshots de componentes.
        val snapshotFilter = "com.tucambio.app.ui.snapshots.*"
        listOf("recordRoborazziDebug", "verifyRoborazziDebug", "compareRoborazziDebug")
            .forEach { taskName ->
                project.tasks.matching { it.name == taskName }.configureEach {
                    (this as? Test)?.filter?.includeTestsMatching(snapshotFilter)
                }
            }

        project.tasks.register("visualRecord") {
            group = "verification"
            description = "Graba los goldens de regresión visual en build/ (revisión manual)"
            dependsOn("recordRoborazziDebug")
        }
        // Guardia de baseline: verifyRoborazziDebug depende de ella, así
        // que la ausencia de goldens falla ANTES de verificar. La ruta se
        // captura como valor (File), no `project`: las lambdas deben ser
        // serializables para la configuration cache.
        val goldensDir = project.layout.buildDirectory.dir("roborazzi/goldens").get().asFile
        val checkVisualGoldens = project.tasks.register("checkVisualGoldens") {
            group = "verification"
            description = "Comprueba que existan goldens de regresión visual en build/"
            doLast {
                if (!goldensDir.isDirectory || goldensDir.listFiles()?.isNotEmpty() != true) {
                    throw org.gradle.api.GradleException(
                        "No hay goldens de regresión visual en $goldensDir. " +
                            "Grábalos primero con ./gradlew visualRecord (revisar los PNG antes de aceptar).",
                    )
                }
            }
        }
        project.tasks.matching { it.name == "verifyRoborazziDebug" }.configureEach {
            dependsOn(checkVisualGoldens)
        }

        project.tasks.register("visualVerify") {
            group = "verification"
            description = "Verifica regresión visual contra los goldens en build/"
            dependsOn("verifyRoborazziDebug")
        }
        project.tasks.register("visualCompare") {
            group = "verification"
            description = "Genera imágenes actual/diff de la regresión visual"
            dependsOn("compareRoborazziDebug")
        }

        project.tasks.register("testAll") {
            group = "verification"
            description = "Suite completa sin emulador: unit + E2E + visual + cobertura + galería"
            dependsOn("unitTests", "e2eTests", "visualVerify", "coverage", "e2eGallery")
        }
    }
}
