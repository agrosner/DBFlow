@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)

import org.jetbrains.kotlin.gradle.plugin.KotlinPublicationFormat
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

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
    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.all {
            linkerOpts("-lsqlite3")
        }
    }
    android {
        namespace = "com.dbflow5.lib"
        compileSdk = Versions.TargetSdk
        minSdk = Versions.MinSdk
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        all {
            languageSettings.optIn("com.dbflow5.annotation.opts.DelicateDBFlowApi")
            languageSettings.optIn("com.dbflow5.annotation.opts.InternalDBFlowApi")
            languageSettings.optIn("kotlinx.coroutines.DelicateCoroutinesApi")
        }
        commonMain.dependencies {
            api(project(":core"))
            api(libs.coroutines)
            api(libs.atomicFu)
        }
        val javaPlatformMain = create("javaPlatformMain") {
            dependsOn(getByName("commonMain"))
        }
        getByName("androidMain") {
            dependsOn(javaPlatformMain)
            dependencies {
                api(libs.coroutines.android)
            }
        }
        getByName("jvmMain") {
            dependsOn(javaPlatformMain)
            dependencies {
                implementation(libs.sqliteJdbc)
                implementation(libs.slf4j.api)
                implementation(libs.slf4j.simple)
            }
        }
        val nativeMain = create("nativeMain") {
            dependsOn(getByName("commonMain"))
            dependencies {
                implementation(libs.sqliter)
                implementation(libs.okio)
            }
        }
        val iosMain = create("iosMain") {
            dependsOn(nativeMain)
        }
        listOf("iosArm64Main", "iosSimulatorArm64Main").forEach { name ->
            getByName(name).dependsOn(iosMain)
        }
        getByName("macosArm64Main").dependsOn(nativeMain)
    }
}

configureJdk()
