plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.kotlinCompose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
    id("jacoco")
    id("com.tucambio.tucambio-testing")
    id("com.tucambio.quality-gate")
}

import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoReport

fun asBuildConfigString(value: String) = "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
val supabaseUrl = providers.gradleProperty("SUPABASE_URL").orElse(providers.environmentVariable("SUPABASE_URL")).getOrElse("")
val supabaseAnonKey = providers.gradleProperty("SUPABASE_ANON_KEY").orElse(providers.environmentVariable("SUPABASE_ANON_KEY")).getOrElse("")
val apiBaseUrl = providers.gradleProperty("TUCAMBIO_API_URL").orElse(providers.environmentVariable("TUCAMBIO_API_URL")).getOrElse("")

android {
    namespace = "com.tucambio.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tucambio.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SUPABASE_URL", asBuildConfigString(supabaseUrl))
        buildConfigField("String", "SUPABASE_ANON_KEY", asBuildConfigString(supabaseAnonKey))
        buildConfigField("String", "API_BASE_URL", asBuildConfigString(apiBaseUrl))
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("main") {
            // Los esquemas exportados por KSP se exponen como assets para que
            // MigrationTestHelper pueda leerlos en tests unitarios (Robolectric)
            // y de instrumentación. La ruta assets/<paquete>/<db>/<version>.json
            // coincide con la que espera androidx.room:room-testing.
            assets.srcDir("$projectDir/schemas")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            it.systemProperty("robolectric.dependency.repo.id", "mavenCentral")
            it.systemProperty(
                "tucambio.vectors",
                rootProject.projectDir.resolve("../contracts/vectors").absolutePath,
            )
            // Roborazzi: renderizado nativo para capturas Compose estables.
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Garantiza que los esquemas existan antes de fusionar assets.
tasks.matching { it.name == "mergeDebugAssets" }.configureEach { dependsOn("kspDebugKotlin") }
tasks.matching { it.name == "mergeReleaseAssets" }.configureEach { dependsOn("kspReleaseKotlin") }

// ── JaCoCo: cobertura de la suite unitaria (JVM + Robolectric) ────────
// Los tests instrumentados (androidTest) no generan .exec aquí; si se
// añaden en el futuro, su cobertura requiere un dispositivo/emulador.
tasks.withType<Test>().configureEach {
    extensions.configure<JacocoTaskExtension> {
        // Sin includeNoLocationClasses: instrumentar clases jdk.internal
        // rompe la serialización del worker de tests (NoClassDefFoundError
        // GeneratedSerializationConstructorAccessor1). jdk.internal.* queda
        // excluido del reporte en cualquier caso.
        excludes = listOf("jdk.internal.*")
        destinationFile = layout.buildDirectory.file("jacoco/${name}.exec").get().asFile
    }
}

tasks.register<JacocoReport>("jacocoTestReport") {
    group = "verification"
    description = "Cobertura JaCoCo de testDebugUnitTest (XML + HTML)."
    dependsOn("testDebugUnitTest")

    val excluded = listOf(
        "**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*",
        "**/*Test*.*", "android/**/*.*", "**/databinding/**", "**/generated/**",
    )
    sourceDirectories.setFrom("src/main/kotlin", "src/main/java")
    classDirectories.setFrom(
        fileTree(layout.buildDirectory.dir("tmp/kotlin-classes/debug")) { exclude(excluded) },
        fileTree(layout.buildDirectory.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")) { exclude(excluded) },
    )
    executionData.setFrom(
        fileTree(layout.buildDirectory.dir("jacoco")) { include("testDebugUnitTest.exec") },
    )

    reports {
        xml.required.set(true)
        xml.outputLocation.set(
            layout.buildDirectory.file("reports/jacoco/jacocoTestReport/jacocoTestReport.xml"),
        )
        html.required.set(true)
        html.outputLocation.set(
            layout.buildDirectory.dir("reports/jacoco/jacocoTestReport/html"),
        )
    }
}

// Goldens de regresión visual bajo build/ (nunca versionados; ver ADR de
// regresión visual sin baseline en git). Se graban con ./gradlew visualRecord.
roborazzi {
    outputDir.set(layout.buildDirectory.dir("roborazzi/goldens"))
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.activity)
    implementation(libs.compose.navigation)
    implementation(libs.compose.icons.extended)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.zxing.core)
    implementation(libs.work.runtime)
    implementation(libs.mlkit.text.recognition)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)
    // Compose UI test bajo Robolectric para snapshots Roborazzi (sin emulador).
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.room.testing)
    debugImplementation(libs.compose.ui.test.manifest)
}
