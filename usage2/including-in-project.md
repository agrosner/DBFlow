# Including DBFlow in a project

Apply `io.github.agrosner.dbflow5` in the module that declares the database and
models. The plugin adds `lib`, runs the compiler plugin and configures generated
sources. DBFlow requires neither KAPT nor KSP.

## Compatibility

| Target | Tested configuration or minimum SDK |
| --- | --- |
| JVM | Kotlin 2.4.0, 2.4.10, 2.4.20, 2.4.21 and 2.5.0 with Gradle 9.4.1 |
| Apple | Kotlin 2.5.0 for `iosArm64`, `iosSimulatorArm64` and `macosArm64` |
| Android | API 21 for the runtime and RxJava 3, API 23 for LiveData, Paging and SQLCipher |

The Gradle plugin targets Java 17. CI runs on JDK 21. The compiler plugin uses
the [Kotlin Compiler Plugin DevKit](https://github.com/Kotlin/compiler-plugin-dev-kit).
Kotlin 2.1–2.3 are outside DBFlow's tested range.

## Settings

For a released version, add Maven Central to both repository blocks in
`settings.gradle.kts`. Gradle resolves the plugin marker and the runtime separately.

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
```

For an unpublished checkout, use [local staging](publishing.md#stage-locally)
or the [composite build](#from-this-repository). For a published development build,
follow [consuming snapshots](publishing.md#consuming-snapshots).

## Version catalog

In `gradle/libs.versions.toml`, use the version available in your chosen repository.
The example uses the checkout version from [gradle.properties](../gradle.properties).
It does not imply that this version has been released.

```toml
[versions]
dbflow = "5.0.0-alpha2"

[plugins]
dbflow = { id = "io.github.agrosner.dbflow5", version.ref = "dbflow" }

[libraries]
# Optional Android integrations
dbflow-sqlcipher = { module = "io.github.agrosner.dbflow5:sqlcipher", version.ref = "dbflow" }
dbflow-livedata = { module = "io.github.agrosner.dbflow5:livedata", version.ref = "dbflow" }
dbflow-paging = { module = "io.github.agrosner.dbflow5:paging", version.ref = "dbflow" }
dbflow-reactive-streams = { module = "io.github.agrosner.dbflow5:reactive-streams", version.ref = "dbflow" }
```

## Module build

Add the alias to your existing Kotlin module. A minimal JVM `build.gradle.kts` looks like this.

```kotlin
plugins {
    kotlin("jvm") version "2.5.0"
    alias(libs.plugins.dbflow)
}
```

For a multiplatform module, use `kotlin("multiplatform")` and declare your targets.
The plugin adds `-lsqlite3` to Kotlin/Native binaries. See the
[Apple example](../integration-tests/published-native-consumer/build.gradle.kts).

### Generated sources

Place models in `commonMain` for multiplatform projects or `main` for single-target
Kotlin JVM and Kotlin Android projects. The plugin runs `dbflowGenerate` before
compiling those sources and adds `build/generated/dbflow/commonMain/kotlin` to
the source set.

- The generator resolves JVM variants of model dependencies, even for Apple-only projects.
- Use `createDB` and model companions in the input sources. The generated
  `*_Database` class is available to tests and downstream modules after compilation.
- Keep Gradle Isolated Projects disabled for this plugin.

## Artifacts

The Maven group is `io.github.agrosner.dbflow5`. Kotlin packages start with
`com.dbflow5`. The Gradle plugin supplies the compiler and runtime at the same
version. The runtime includes `core` and coroutines transitively.

See [Android integrations](android.md) and [SQLCipher](advanced-usage/sqlciphersupport.md)
for optional dependencies.

## From this repository

For a local checkout next to your project, add the included builds to
`settings.gradle.kts`. Keep the repositories shown [above](#settings).

```kotlin
pluginManagement {
    includeBuild("../DBFlow/compiler-gradle")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

includeBuild("../DBFlow") {
    dependencySubstitution {
        substitute(module("io.github.agrosner.dbflow5:lib")).using(project(":lib"))
        substitute(module("io.github.agrosner.dbflow5:compiler")).using(project(":compiler"))
    }
}
```

Apply `id("io.github.agrosner.dbflow5")` without a version in the module's
`plugins` block. Continue with [getting started](gettingstarted.md).
