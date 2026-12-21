import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.testing.Test
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.compiler.plugin.devkit.DevKitTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    pluginDevKit("compiler-plugin")
}

group = "com.dbflow5"
version = "5.0.0-alpha2"

pluginDevKit {
    pluginId = "com.dbflow5.compiler"
    componentRegistrar = "com.dbflow5.compiler.DBFlowCompilerPluginRegistrar"
    commandLineProcessor = "com.dbflow5.compiler.DBFlowCommandLineProcessor"
    testAgainst(libs.versions.kotlin.get())
    companionLibrary(":lib")
    // Start with the version used to build the runtime; additional versions require
    // compiler API and runtime metadata compatibility tests.
    // The existing integration tests are hand-written rather than generated.
    generateTestsEnabled = false
}

kotlin {
    sourceSets {
        commonMain {
            kotlin.srcDir("src/main/kotlin")
            resources.srcDir("src/main/resources")
            languageSettings.optIn("kotlin.ExperimentalStdlibApi")
            dependencies {
                implementation(project(":core"))
                implementation(project(":shared-model"))
                implementation(project(":kotlin-codegen"))
                implementation(libs.koin)
                implementation(libs.kotlinpoet)
            }
        }
        commonTest {
            kotlin.srcDir("src/test/kotlin")
            dependencies {
                implementation(kotlin("test-junit5"))
                implementation(project(":lib"))
                implementation(project(":core"))
            }
        }
    }
}

// Exercise the same packaged DevKit entry points that consumers use.
val compilerTarget = kotlin.targets.withType<DevKitTarget>().single()
val compilerJar = tasks.named<Jar>(compilerTarget.artifactsTaskName)
tasks.withType<Test>().configureEach {
    val jar = compilerJar.flatMap { it.archiveFile }
    inputs.file(jar)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Ddbflow.compiler.jar=" + jar.get().asFile.absolutePath)
    })
}
