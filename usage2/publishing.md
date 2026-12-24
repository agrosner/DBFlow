# Publishing DBFlow

DBFlow publishes standard Maven coordinates under `io.github.agrosner.dbflow5` using Gradle's
`maven-publish` plugin. Build the complete distribution on a macOS host with the
Android SDK, a JDK 17 or newer, and Xcode for Apple targets. Use one host to
avoid duplicate root publications.

## Archive format

The `core` and `lib` modules opt into
[Kotlin archive publication](https://kotlinlang.org/docs/multiplatform/multiplatform-publish-lib-setup.html#publication-format).
The Kotlin Gradle plugin produces the root multiplatform metadata and the
compressed `.kar.xz` artifact (a ZIP-based Kotlin Archive wrapped in XZ) for non-JVM/Android variants. JVM JARs and Android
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
`DBFLOW_SIGNING_PASSWORD`. Do not commit credentials. Maven Central releases use the separate release
process below rather than a Maven repository upload URL. A local publication alone does not release anything.

## Maven Central release process

DBFlow's Maven group and Gradle plugin marker use `io.github.agrosner.dbflow5`,
under the `io.github.agrosner` Central namespace. Before the first release,
verify this namespace in the [Central Portal](https://central.sonatype.com/)
by creating the temporary public GitHub repository specified by the verification
challenge. Do not publish under unverified coordinates. Kotlin source packages
and the internal compiler plugin ID remain unchanged.

1. Generate a Central Portal user token (separate from your login password).
2. Generate a PGP signing key, and distribute the public key to a public key
   server such as `keyserver.ubuntu.com` (the Central validation service must
   be able to verify signatures). Export the private key in ASCII-armored form
   for the CI secret. See the [official publishing tutorial](https://kotlinlang.org/docs/multiplatform/multiplatform-publish-libraries-to-maven.html).
3. In the GitHub repository **Settings → Environments**, create an environment
   named `maven-central`. Restrict deployments to `master` and configure
   required reviewers if available. Add these four environment secrets:
   - `CENTRAL_USERNAME`: the Central Portal token username
   - `CENTRAL_PASSWORD`: the Central Portal token password
   - `DBFLOW_SIGNING_KEY`: ASCII-armored PGP private key
   - `DBFLOW_SIGNING_PASSWORD`: the signing key passphrase (empty for an unencrypted key)
4. Choose an unpublished, non-SNAPSHOT release version in `gradle.properties`.
   The version is immutable after publication. Merge the release version into
   `master`.
5. In GitHub Actions, run **Stage release on Maven Central** manually on
   `master` and enter that exact version. The workflow runs the compiler
   and runtime tests, builds every target on an Apple Silicon host, signs
   the artifacts, verifies the Maven-layout bundle and tests published consumers.
6. The workflow uploads one deployment bundle with
   [Central Portal API](https://central.sonatype.org/publish/publish-portal-api/)
   `USER_MANAGED` publishing. It waits for Central to validate the bundle; it
   does **not** publish publicly. Review the deployment and select Publish in
   Central Portal when ready.

For local signing and bundle creation, first stage into a clean repository:

```sh
# Set DBFLOW_SIGNING_KEY and DBFLOW_SIGNING_PASSWORD securely in the environment.
./gradlew publishDbflow
python3 scripts/central_bundle.py --repository build/maven-repository \
  --output build/central-bundle.zip --version 5.0.0-alpha2
```

Upload that ZIP at [Central Portal Deployments](https://central.sonatype.com/publishing/deployments)
if not using CI. It contains POMs, sources, documentation, Kotlin archives,
platform artifacts, signatures and checksums, but not mutable repository metadata.

After the deployment is **PUBLISHED**, consumers can use `mavenCentral()` in
both settings repository blocks and apply plugin `io.github.agrosner.dbflow5` at the published
version. No JitPack repository or local composite build is needed.

## Snapshot publishing

Snapshots are mutable development builds, not releases. Sonatype currently
retains them for 90 days and does not run release validation. To enable them,
open [Central Portal Namespaces](https://central.sonatype.com/publishing/namespaces),
find the verified `io.github.agrosner` namespace, choose **Enable SNAPSHOTs**
from its menu, and confirm. See [Central Portal's snapshot documentation](https://central.sonatype.org/publish/publish-portal-snapshots/).

Use a version ending in `-SNAPSHOT` (for example, `5.0.0-alpha3-SNAPSHOT`).
Unlike immutable releases, snapshots are deployed directly with Gradle's
`maven-publish` plugin rather than uploaded as a release bundle.

On macOS, with the same JDK, Android SDK and Xcode requirements as a release:

1. Load the Central Portal **user token** username/password securely into the
   `DBFLOW_MAVEN_USERNAME` and `DBFLOW_MAVEN_PASSWORD` environment variables
   (for CI, map the existing `CENTRAL_USERNAME` and `CENTRAL_PASSWORD` secrets
   to these variables). Never place their values in the repository, shell
   history, workflow source, or logs.
2. Run the compiler and runtime tests. Stage locally and verify the snapshot
   consumers before uploading:

```bash
./gradlew :compiler:allTests :tests:jvmTest --no-configuration-cache

./gradlew publishDbflow --no-configuration-cache \
  -Pversion=5.0.0-alpha3-SNAPSHOT

gradle -p integration-tests/published-consumer clean test \
  -PkotlinVersion=2.5.0 -PdbflowVersion=5.0.0-alpha3-SNAPSHOT \
  -PdbflowRepository="$PWD/build/maven-repository"
```

   The standalone consumer must resolve from the staged repository, not a
   local composite build. Use a compatible Gradle installation (9.4.1).

3. Publish the same version from the same checkout to the official Central
   snapshot endpoint. PGP signing is optional for snapshots; the same signing
   environment variables can be used.

```bash
./gradlew publishDbflow --no-configuration-cache \
  -Pversion=5.0.0-alpha3-SNAPSHOT \
  -Pdbflow.publishRepositoryUrl=https://central.sonatype.com/repository/maven-snapshots/
```

Gradle rejects a non-snapshot version or missing token variables when targeting
this endpoint. Do not use debug logging or shell tracing while publishing.

The `publishDbflow` task includes the Gradle plugin marker and its
implementation, the compiler, the runtime, and every platform publication.
It uses the same version in the included Gradle plugin build. Do not run the
release ZIP validator or upload a release bundle for a snapshot.

### Consuming snapshots

In your consumer's `settings.gradle.kts`, add a restricted snapshot repository
to **both** repository blocks. The plugin marker and all DBFlow module
coordinates are under the same group:

```kotlin
pluginManagement {
    repositories {
        maven {
            url = uri("https://central.sonatype.com/repository/maven-snapshots/")
            mavenContent { snapshotsOnly() }
            content { includeGroup("io.github.agrosner.dbflow5") }
        }
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}
dependencyResolutionManagement {
    repositories {
        maven {
            url = uri("https://central.sonatype.com/repository/maven-snapshots/")
            mavenContent { snapshotsOnly() }
            content { includeGroup("io.github.agrosner.dbflow5") }
        }
        mavenCentral()
        google()
    }
}
```

Then apply the Gradle plugin at the exact snapshot version:

```kotlin
plugins {
    id("io.github.agrosner.dbflow5") version "5.0.0-alpha3-SNAPSHOT"
}
```

The plugin automatically adds the matching runtime. Use
`./gradlew --refresh-dependencies` to re-resolve updated snapshot builds when
necessary. Do not use snapshot dependencies for reproducible production releases.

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
