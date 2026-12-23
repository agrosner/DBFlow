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
