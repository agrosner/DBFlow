import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
plugins {
    id("org.jetbrains.kotlin.jvm")
}

configureJdk(
    "kotlin.ExperimentalStdlibApi",
    "com.squareup.kotlinpoet.javapoet.KotlinPoetJavaPoetPreview",
)

dependencies {
    api(project(":core"))
    api(libs.kotlinpoet)
    api(libs.javapoet)
    api(libs.kotlinpoet.javapoetInterop)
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
