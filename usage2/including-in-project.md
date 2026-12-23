# Including in a project

DBFlow is Kotlin Multiplatform. Apply the Gradle plugin; it wires everything else.

The compiler plugin uses the [Kotlin Compiler Plugin DevKit](https://github.com/Kotlin/compiler-plugin-dev-kit), with a stable CLI test matrix of **Kotlin 2.4.0–2.5.0**. JVM clients can use older supported compiler versions; use a Gradle/AGP pair compatible with your chosen Kotlin version (for the JVM matrix, Gradle 9.2–9.5.0 is a common supported window). Kotlin/Native and Kotlin archive publishing use Kotlin 2.5.0; older Native compilers are not covered by the JVM compatibility tests. Core Android support starts at API 21; LiveData, Paging and SQLCipher require API 23. Version: **5.0.0-alpha2**.

## Version catalog

```toml
[versions]
dbflow = "5.0.0-alpha2"

[libraries]
# Optional extras only; the plugin adds io.github.agrosner.dbflow5:lib itself.
dbflow-sqlcipher = { module = "io.github.agrosner.dbflow5:sqlcipher", version.ref = "dbflow" }
dbflow-livedata = { module = "io.github.agrosner.dbflow5:livedata", version.ref = "dbflow" }
dbflow-paging = { module = "io.github.agrosner.dbflow5:paging", version.ref = "dbflow" }
dbflow-reactive-streams = { module = "io.github.agrosner.dbflow5:reactive-streams", version.ref = "dbflow" }

[plugins]
dbflow = { id = "io.github.agrosner.dbflow5", version.ref = "dbflow" }
```

## Settings

Use `pluginManagement` and `dependencyResolutionManagement`. Do not declare repositories in `allprojects`. Once the requested DBFlow version is [published to Maven Central](publishing.md#maven-central-release-process), these repositories are sufficient:

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
```

Until a release is available on Maven Central, use the [composite build](#from-this-repository) or the [staged Maven repository](publishing.md#stage-locally). For development builds, see [consuming snapshots](publishing.md#consuming-snapshots).

## Module build

```kotlin
plugins {
    kotlin("multiplatform")
    alias(libs.plugins.dbflow)
}

kotlin {
    android { /* … */ }
    jvm()
    iosSimulatorArm64()
    macosArm64()
}
```

That is the whole setup. Applying `io.github.agrosner.dbflow5` configures:

- the `io.github.agrosner.dbflow5:lib` dependency on `commonMain` (or `main` for single-target
  JVM/Android projects)
- the DBFlow compiler plugin on every Kotlin compilation
- `build/generated/dbflow/commonMain/kotlin` as a `commonMain` source directory
- `-lsqlite3` linker opts for every Kotlin/Native binary
- a `dbflowGenerate` task that runs before all Kotlin compilations

Single-target JVM (`kotlin("jvm")`), Android-only (`kotlin("android")`), and
native-only multiplatform projects work the same way — the plugin picks the
right source set and the native linker opts apply wherever native targets
exist.

### Generated sources

Generated Kotlin cannot be produced and compiled by the same compilation, so
the plugin registers a `dbflowGenerate` task: it compiles the model sources
with the DBFlow compiler plugin, keeps the generated Kotlin, and discards the
class output. Every Kotlin compilation runs after it, so main source sets —
and main artifacts — contain the generated adapters, `*_Database` classes, and
companion column properties.

Practical notes:

1. Put `@Table` / `@Database` in `commonMain` (or `main`).
2. Main code uses `select from User`, `User.name`, and `createDB<AppDatabase>()`
   — none of these name a generated type, so they compile in the generation
   pass too. Reference generated types (`*_Database`, `*_Adapter` helpers)
   directly from test source sets or downstream modules.
3. `dbflowGenerate` re-runs whenever models change or the generated directory
   is deleted; its output is tracked by content, so unchanged models keep
   downstream compilations up to date.
4. The generator resolves the JVM variant of your `commonMain` dependencies,
   so native-only projects need `commonMain` dependencies that also publish a
   JVM variant (most multiplatform libraries do).

Do not use KSP or KAPT for DBFlow. Codegen is only through the DBFlow compiler plugin (`com.dbflow5.compiler`).

## Artifacts

| Coordinate | Use |
| --- | --- |
| plugin `io.github.agrosner.dbflow5` | The only thing you apply; wires everything below |
| `io.github.agrosner.dbflow5:lib` | Runtime (includes `core` and coroutines); added by the plugin |
| `io.github.agrosner.dbflow5:compiler` | Compiler plugin JAR; added by the plugin |
| `io.github.agrosner.dbflow5:sqlcipher` | Encrypted Android helper |
| `io.github.agrosner.dbflow5:livedata` | `toLiveData()` |
| `io.github.agrosner.dbflow5:paging` | `toDataSourceFactory()` |
| `io.github.agrosner.dbflow5:reactive-streams` | RxJava 3 |

`org.gradle.isolated-projects` is currently incompatible with the plugin.

## From this repository

To use the checkout directly rather than a [staged or published artifact](publishing.md), include the Gradle plugin and compiler as composites:

```kotlin
// settings.gradle.kts
pluginManagement {
    includeBuild("../DBFlow/compiler-gradle")
}

includeBuild("../DBFlow") {
    dependencySubstitution {
        substitute(module("io.github.agrosner.dbflow5:lib")).using(project(":lib"))
        substitute(module("io.github.agrosner.dbflow5:compiler")).using(project(":compiler"))
    }
}
```

```kotlin
plugins {
    id("io.github.agrosner.dbflow5")
}
```

When DBFlow is in the same build (like this repo's `tests` module), substitute
the coordinates the plugin adds with the local projects instead:

```kotlin
configurations.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("io.github.agrosner.dbflow5:lib")).using(project(":lib"))
        substitute(module("io.github.agrosner.dbflow5:compiler")).using(project(":compiler"))
    }
}
```

## Next

[Getting started](gettingstarted.md)
