@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.testing.Test
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.compiler.plugin.devkit.DevKitTarget
import org.jetbrains.kotlin.compiler.plugin.devkit.BetaAndRc
import org.jetbrains.kotlin.gradle.targets.wasm.d8.D8EnvSpec

plugins {
    `maven-publish`
    id("org.jetbrains.kotlin.multiplatform")
    pluginDevKit("compiler-plugin")
}

configureJdk("kotlin.ExperimentalStdlibApi")

// DBFlow only runs JVM compiler tests. The DevKit wires D8 into all versioned
// tests; disabling its unused download preserves FAIL_ON_PROJECT_REPOS.
extensions.configure<D8EnvSpec> {
    download.set(false)
}

pluginDevKit {
    pluginId = "com.dbflow5.compiler"
    componentRegistrar = "com.dbflow5.compiler.DBFlowCompilerPluginRegistrar"
    commandLineProcessor = "com.dbflow5.compiler.DBFlowCommandLineProcessor"
    cliVersions(
        min = libs.versions.kotlinMin.get(),
        max = libs.versions.kotlin.get(),
        betaAndRc = BetaAndRc.NONE,
    )
    versionHierarchy {
        split("2.4.20")
    }
    // The runtime has no JS/Wasm variants. The hand-written JVM tests get it
    // via commonTest dependencies rather than the DevKit all-platform companion
    // library configuration.
    // The existing integration tests are hand-written rather than generated.
    generateTestsEnabled = false
}

kotlin {
    sourceSets {
        commonMain {
            kotlin.srcDir("src/main/kotlin")
            resources.srcDir("src/main/resources")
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

// DevKit 0.2.3 computes its dependency index from expanded JARs in a provider.
// Preserve task ordering for DBFlow's project dependencies on clean builds.
tasks.named("writeJarIndex") {
    dependsOn(configurations.named("includedDependencies"))
}

// Exercise the same packaged DevKit entry points that consumers use.
val compilerTarget = kotlin.targets.withType<DevKitTarget>().single { it.publishable }
val compilerJar = tasks.named<Jar>(compilerTarget.artifactsTaskName)
tasks.withType<Test>().configureEach {
    val jar = compilerJar.flatMap { it.archiveFile }
    inputs.file(jar)
    val testClasspath = classpath
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "-Ddbflow.compiler.jar=" + jar.get().asFile.absolutePath,
            "-Ddbflow.test.classpath=" + testClasspath.asPath,
        )
    })
}
