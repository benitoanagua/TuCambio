plugins {
    `kotlin-dsl`
}

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}

gradlePlugin {
    plugins {
        create("tucambioTesting") {
            id = "com.tucambio.tucambio-testing"
            implementationClass = "com.tucambio.buildlogic.TuCambioTestingPlugin"
        }
        create("qualityGate") {
            id = "com.tucambio.quality-gate"
            implementationClass = "com.tucambio.buildlogic.QualityGatePlugin"
        }
    }
}
