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
