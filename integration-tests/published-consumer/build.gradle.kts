plugins {
    kotlin("jvm")
    id("io.github.agrosner.dbflow5")
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    useJUnit()
}
