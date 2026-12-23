# Publishing DBFlow

DBFlow publishes standard Maven coordinates under `com.dbflow5` using Gradle's
`maven-publish` plugin. Build the complete distribution on a macOS host with the
Android SDK, a JDK 17 or newer, and Xcode for Apple targets. Use one host to
avoid duplicate root publications.

## Archive format

The `core` and `lib` modules opt into
[Kotlin archive publication](https://kotlinlang.org/docs/multiplatform/multiplatform-publish-lib-setup.html#publication-format).
The Kotlin Gradle plugin produces the root multiplatform metadata and the
compressed `.kar` archive for non-JVM/Android variants. JVM JARs and Android
AARs are still separate artifacts; Gradle module metadata chooses the right
variant. Use Kotlin 2.5 for Apple targets and publication, even when testing
older JVM compiler versions.

The compiler plugin remains a DevKit multi-version JAR. It has separately built
implementations for each stable compiler release in the catalog's range.

## Stage locally

From the repository root:

```sh
./gradlew :compiler:allTests :tests:jvmTest
./gradlew publishDbflow
```

The umbrella task publishes the runtime (including core), all platform
publications, the optional Android extensions, the compiler, and the Gradle
plugin implementation and marker to `build/maven-repository` (an ordinary Maven
repository; no upload). You can inspect the generated POMs, module metadata,
archives, sources, and documentation before distributing them.

To resolve these artifacts in a separate project, add the absolute path of this
repository to **both** `pluginManagement.repositories` and
`dependencyResolutionManagement.repositories` in its settings. For example:

```kotlin
maven { url = uri("/path/to/DBFlow/build/maven-repository") }
```

Follow [Including in a project](including-in-project.md) to apply the plugin.

## Release repository

To publish to a Maven-compatible release or staging URL, pass
`-Pdbflow.publishRepositoryUrl=https://your.maven.repository/...` to the same
umbrella task. For an authenticated repository set `DBFLOW_MAVEN_USERNAME`
and `DBFLOW_MAVEN_PASSWORD` in the environment; for signing set
`DBFLOW_SIGNING_KEY` (ASCII-armored PGP private key) and
`DBFLOW_SIGNING_PASSWORD`. Do not commit credentials. Maven Central's
Central Portal requires its own deployment/upload process (see the
[Kotlin Maven Central publishing tutorial](https://kotlinlang.org/docs/multiplatform/multiplatform-publish-libraries-to-maven.html)).
A local publication alone does not release anything to Central.

## Compatibility testing

A standalone consumer fixture verifies the published Gradle plugin marker,
the compiler artifact, and the runtime with no project substitution. After
staging, run it with a compatible Gradle installation, e.g.:

```sh
for kotlin in 2.4.0 2.4.10 2.4.20 2.4.21 2.5.0; do
  gradle -p integration-tests/published-consumer clean test \
    -PkotlinVersion="$kotlin" -PdbflowVersion=5.0.0-alpha2 \
    -PdbflowRepository="$PWD/build/maven-repository" || exit 1
done
```

The compiler tests use the same packaged, multi-version DevKit JAR against
all registered versions, without skipping metadata checks. The current
matrix is 2.4.0, 2.4.10, 2.4.20, 2.4.21 and 2.5.0. Kotlin 2.1 is outside
the DevKit support window; Kotlin 2.2/2.3 would require auditing newer tooling
and runtime dependencies before adding them to the matrix.

The Apple consumer fixture resolves the same staged publications (including
the Kotlin archives), compiles both iOS targets and runs the macOS database
smoke test. The publication CI job uses Kotlin 2.5 on an Apple Silicon host.
