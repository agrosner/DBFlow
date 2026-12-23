import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
    `maven-publish`
    pluginDevKit("gradle-plugin")
}

// Included builds do not inherit the root project's gradle.properties.
val rootProperties = Properties().apply {
    load(providers.fileContents(layout.projectDirectory.file("../gradle.properties")).asText.get().reader())
}
group = providers.gradleProperty("group").orElse(rootProperties.getProperty("group")).get()
version = providers.gradleProperty("version").orElse(rootProperties.getProperty("version")).get()

gradlePlugin {
    plugins {
        create("dbflow") {
            id = "io.github.agrosner.dbflow5"
            implementationClass = "com.dbflow5.gradle.DBFlowGradlePlugin"
        }
    }
}

dependencies {
    // Do not pull a newer Kotlin Gradle plugin into a consumer's buildscript.
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlinMin.get()}")
}

pluginDevKit {
    pluginId = "com.dbflow5.compiler"
    compilerPlugin("compiler")
    companionLibrary("lib")
    cliVersions(
        min = libs.versions.kotlinMin.get(),
        max = libs.versions.kotlin.get(),
        betaAndRc = org.jetbrains.kotlin.compiler.plugin.devkit.BetaAndRc.NONE,
    )
}

// The plugin must also load when Gradle runs on a JDK 17 consumer.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    withSourcesJar()
}
kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}
apply(from = "../gradle/publishing.gradle.kts")
