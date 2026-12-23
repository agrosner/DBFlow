import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication

plugins {
    id("com.android.library")
    `maven-publish`
}

extensions.configure<LibraryExtension>("android") {
    compileSdk = Versions.TargetSdk
    defaultConfig {
        minSdk = 21
    }
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

configureJdk()


// AGP creates the release component after configuring the Android variants.
afterEvaluate {
    extensions.configure<PublishingExtension> {
        publications.register<MavenPublication>("release") {
            from(components["release"])
        }
    }
}
