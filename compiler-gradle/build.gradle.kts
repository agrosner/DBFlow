plugins {
    `kotlin-dsl`
    pluginDevKit("gradle-plugin")
}

group = "com.dbflow5"
version = "5.0.0-alpha2"

gradlePlugin {
    plugins {
        create("dbflow") {
            id = "com.dbflow5"
            implementationClass = "com.dbflow5.gradle.DBFlowGradlePlugin"
        }
    }
}

dependencies {
    implementation(libs.kotlin.gradle)
}

pluginDevKit {
    pluginId = "com.dbflow5.compiler"
    compilerPlugin("compiler")
    companionLibrary("lib")
    testAgainst(libs.versions.kotlin.get())
}
