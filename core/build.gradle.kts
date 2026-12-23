@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)

import org.jetbrains.kotlin.gradle.plugin.KotlinPublicationFormat
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `maven-publish`
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

kotlin {
    // Keep JVM metadata consumable by the oldest supported compiler.
    compilerOptions {
        languageVersion.set(KotlinVersion.fromVersion(libs.versions.kotlinLanguage.get()))
        apiVersion.set(KotlinVersion.fromVersion(libs.versions.kotlinLanguage.get()))
    }
    coreLibrariesVersion = libs.versions.kotlinMin.get()
    publishing {
        publicationFormat.set(KotlinPublicationFormat.KOTLIN_ARCHIVE)
    }
    jvm()
    iosArm64()
    iosSimulatorArm64()
    macosArm64()
    android {
        namespace = "com.dbflow5.core"
        compileSdk = Versions.TargetSdk
        minSdk = Versions.MinSdk
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        all {
            languageSettings.optIn("kotlin.RequiresOptIn")
        }
        val javaPlatformMain = create("javaPlatformMain") {
            dependsOn(getByName("commonMain"))
        }
        getByName("androidMain").dependsOn(javaPlatformMain)
        getByName("jvmMain").dependsOn(javaPlatformMain)
    }
}

configureJdk()
