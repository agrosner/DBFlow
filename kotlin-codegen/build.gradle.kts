import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
plugins {
    id("org.jetbrains.kotlin.jvm")
}

configureJdk(
    "kotlin.ExperimentalStdlibApi",
)

dependencies {
    api(project(":core"))
    api(project(":shared-model"))
    api(libs.kotlinpoet)
    api(libs.koin)
}

// These JARs are embedded in the DevKit compiler artifact and compiled against
// by its older compiler targets.
kotlin {
    compilerOptions {
        languageVersion.set(KotlinVersion.fromVersion(libs.versions.kotlinLanguage.get()))
        apiVersion.set(KotlinVersion.fromVersion(libs.versions.kotlinLanguage.get()))
    }
}
