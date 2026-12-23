pluginManagement {
    val kotlinVersion = providers.gradleProperty("kotlinVersion").get()
    val dbflowVersion = providers.gradleProperty("dbflowVersion").get()
    val dbflowRepository = providers.gradleProperty("dbflowRepository").get()
    repositories {
        maven { url = uri(dbflowRepository) }
        gradlePluginPortal()
        mavenCentral()
        google()
    }
    plugins {
        kotlin("multiplatform") version kotlinVersion
        id("io.github.agrosner.dbflow5") version dbflowVersion
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri(providers.gradleProperty("dbflowRepository").get()) }
        mavenCentral()
        google()
    }
}
rootProject.name = "dbflow-published-native-consumer"
