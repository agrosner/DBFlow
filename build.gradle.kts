// Plugin versions for Android and Kotlin come from buildSrc's classpath.
// Other plugins are applied with versions in the modules that use them.
val publishedModules = setOf("core", "lib", "compiler", "sqlcipher", "livedata", "paging", "reactive-streams")

subprojects {
    if (name in publishedModules) {
        pluginManager.withPlugin("maven-publish") {
            apply(from = rootProject.file("gradle/publishing.gradle.kts"))
        }
    }
}

// Stage all runtime/platform and compiler artifacts, plus both Gradle plugin
// publications (implementation and plugin marker), into one Maven repository.
tasks.register("publishDbflow") {
    group = "publishing"
    description = "Publishes all DBFlow artifacts to the configured Maven repository."
    dependsOn(publishedModules.map { ":$it:publishAllPublicationsToDbflowRepository" })
    dependsOn(gradle.includedBuilds.single { it.projectDir == rootProject.file("compiler-gradle") }
        .task(":publishAllPublicationsToDbflowRepository"))
}
