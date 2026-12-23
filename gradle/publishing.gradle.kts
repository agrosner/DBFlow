import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.bundling.Jar
import org.gradle.plugins.signing.SigningExtension

// The included Gradle plugin build and the main KMP build stage into the same
// repository; no network upload happens unless the maintainer supplies a URL.
val defaultRepository = if (rootProject.name == "dbflow-compiler-gradle") {
    rootProject.projectDir.parentFile.resolve("build/maven-repository")
} else {
    rootProject.layout.buildDirectory.dir("maven-repository").get().asFile
}
val repositoryUrl = providers.gradleProperty("dbflow.publishRepositoryUrl")

val documentationJar = tasks.register<Jar>("publicationDocumentationJar") {
    archiveClassifier.set("javadoc")
    val repoRoot = if (rootProject.name == "dbflow-compiler-gradle") {
        rootProject.projectDir.parentFile
    } else {
        rootProject.projectDir
    }
    from(repoRoot.resolve("README.md"))
    from(repoRoot.resolve("LICENSE"))
    from(repoRoot.resolve("usage2")) { into("docs") }
}

extensions.configure<PublishingExtension> {
    repositories {
        maven {
            name = "Dbflow"
            url = uri(repositoryUrl.orElse(defaultRepository.toURI().toString()).get())
            if (repositoryUrl.isPresent) {
                val username = providers.environmentVariable("DBFLOW_MAVEN_USERNAME").orNull
                val password = providers.environmentVariable("DBFLOW_MAVEN_PASSWORD").orNull
                if (username != null && password != null) {
                    credentials {
                        this.username = username
                        this.password = password
                    }
                }
            }
        }
    }
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("DBFlow ${project.name}")
            description.set("DBFlow Kotlin Multiplatform SQLite library and compiler tooling.")
            url.set("https://github.com/agrosner/DBFlow")
            licenses {
                license {
                    name.set("The MIT License")
                    url.set("https://opensource.org/licenses/MIT")
                    distribution.set("repo")
                }
            }
            developers {
                developer {
                    id.set("agrosner")
                    name.set("Andrew Grosner")
                }
            }
            scm {
                url.set("https://github.com/agrosner/DBFlow")
                connection.set("scm:git:https://github.com/agrosner/DBFlow.git")
                developerConnection.set("scm:git:ssh://git@github.com/agrosner/DBFlow.git")
            }
        }
        // Gradle plugin markers are POM-only, and do not need classifiers.
        if (!name.endsWith("PluginMarkerMaven")) artifact(documentationJar)
    }
}

// Signing is opt-in for local development; release repositories may require it.
val signingKey = providers.environmentVariable("DBFLOW_SIGNING_KEY")
if (signingKey.isPresent) {
    pluginManager.apply("signing")
    extensions.configure<SigningExtension> {
        useInMemoryPgpKeys(signingKey.get(), providers.environmentVariable("DBFLOW_SIGNING_PASSWORD").orNull)
        sign(extensions.getByType<PublishingExtension>().publications)
    }
}
