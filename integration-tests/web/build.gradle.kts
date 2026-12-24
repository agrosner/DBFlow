plugins {
    kotlin("multiplatform") version "2.5.0"
}

kotlin {
    js {
        browser()
        binaries.executable()
    }
    wasmJs {
        browser()
        binaries.executable()
    }

    sourceSets {
        commonMain {
            kotlin.srcDir("../../core/src/commonMain/kotlin")
            dependencies {
                implementation("androidx.sqlite:sqlite-web:2.7.1")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            }
        }
        getByName("wasmJsMain") {
            languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
            dependencies { implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0") }
        }
        listOf("jsMain", "wasmJsMain").forEach { target ->
            getByName(target).kotlin.srcDir("src/browserMain/kotlin")
        }
    }
}
