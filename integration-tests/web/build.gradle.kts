plugins {
    kotlin("multiplatform") version "2.5.0"
}

val sharedModels by tasks.registering(Sync::class) {
    from("../../tests/src/commonMain/kotlin/com/dbflow5/test/SimpleModel.kt")
    into(layout.buildDirectory.dir("shared-models"))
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
            kotlin.srcDir(sharedModels)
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
