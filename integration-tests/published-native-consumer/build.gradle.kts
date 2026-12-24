import org.gradle.api.tasks.testing.AbstractTestTask
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    kotlin("multiplatform")
    id("io.github.agrosner.dbflow5")
}

kotlin {
    macosArm64()
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain {
            kotlin.srcDir("../published-consumer/src/main/kotlin")
        }
        macosArm64Test {
            kotlin.srcDir("../published-consumer/src/test/kotlin")
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

// Print the actual assertion/exception and stack trace in CI, even if the
// test report on the ephemeral runner is unavailable.
tasks.withType<AbstractTestTask>().configureEach {
    testLogging {
        events("failed", "skipped")
        exceptionFormat = TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true
    }
}
