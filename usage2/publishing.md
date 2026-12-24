# Publishing DBFlow

DBFlow publishes under `io.github.agrosner.dbflow5`. The parent namespace
`io.github.agrosner` is verified in [Central Portal](https://central.sonatype.com/publishing/namespaces)
and has snapshots enabled.

| Goal | How to publish |
| --- | --- |
| Test a checkout | [Stage locally](#stage-locally) |
| Share a development build | [Publish a snapshot](#snapshot-publishing) |
| Release an immutable version | [Stage a release for approval](#maven-central-release-process) |

## Stage locally

Use Apple Silicon with Xcode, JDK 21 and Android SDK 36 to match the full
[CI build](../.github/workflows/kotlin-compatibility.yml). Run from the repository root.

```sh
./gradlew :compiler:allTests :tests:jvmTest --no-configuration-cache
./gradlew publishDbflow --no-configuration-cache
```

With no repository URL override, `publishDbflow` writes to `build/maven-repository`.
It includes the runtime, Android integrations, compiler, Gradle plugin and plugin
marker. Local staging requires no credentials.

To use these artifacts in another project, put the following entry first in
both [repository blocks](including-in-project.md#settings) and use the version
from [gradle.properties](../gradle.properties).

```kotlin
maven { url = uri("/absolute/path/to/DBFlow/build/maven-repository") }
```

For another Maven repository, pass its HTTPS URL via `-Pdbflow.publishRepositoryUrl`.
Use the [snapshot token variables](#snapshot-publishing) for authenticated uploads.

## Compatibility testing

Use Gradle 9.4.1 for the standalone JVM consumer and the repository wrapper for
the Apple consumer. If you staged a snapshot, replace the first line with its version.

```sh
version=$(sed -n 's/^version=//p' gradle.properties)
repo="$PWD/build/maven-repository"

for kotlin in 2.4.0 2.4.10 2.4.20 2.4.21 2.5.0; do
  gradle -p integration-tests/published-consumer clean test \
    -PkotlinVersion="$kotlin" -PdbflowVersion="$version" \
    -PdbflowRepository="$repo" || exit 1
done

./gradlew -p integration-tests/published-native-consumer \
  compileKotlinIosArm64 compileKotlinIosSimulatorArm64 macosArm64Test \
  --no-configuration-cache -PkotlinVersion=2.5.0 \
  -PdbflowVersion="$version" -PdbflowRepository="$repo"
```

These projects resolve the staged plugin and library without project substitution.
CI compiles both iOS targets and runs the database test on macOS and the ARM64 iOS simulator.

## Archive format

The Kotlin Gradle plugin publishes [Kotlin Archives](https://kotlinlang.org/docs/multiplatform/multiplatform-publish-lib-setup.html#publication-format)
for `core` and `lib`. Each root publication has a `.kar.xz` file containing
multiplatform metadata and native libraries. JVM JARs and Android AARs remain
separate. Gradle selects the variant automatically.

## Snapshot publishing

Choose a version ending in `-SNAPSHOT`. Stage it locally and run the
[consumer checks](#compatibility-testing) with the same version.

```sh
version=5.0.0-alpha3-SNAPSHOT
./gradlew publishDbflow --no-configuration-cache -Pversion="$version"
```

Load the Central Portal user token into `DBFLOW_MAVEN_USERNAME` and
`DBFLOW_MAVEN_PASSWORD` through your secret manager. Keep credentials out of
source files, shell history and logs. Upload directly to the snapshot repository.

```sh
./gradlew publishDbflow --no-configuration-cache -Pversion="$version" \
  -Pdbflow.publishRepositoryUrl=https://central.sonatype.com/repository/maven-snapshots/
```

Snapshots bypass the release ZIP and approval workflow. They can change under
the same version and [Sonatype currently retains them for 90 days](https://central.sonatype.org/publish/publish-portal-snapshots/).

### Consuming snapshots

Add this entry to both `pluginManagement.repositories` and
`dependencyResolutionManagement.repositories` in `settings.gradle.kts`.
Keep the regular [release repositories](including-in-project.md#settings).

```kotlin
maven {
    url = uri("https://central.sonatype.com/repository/maven-snapshots/")
    mavenContent { snapshotsOnly() }
    content { includeGroup("io.github.agrosner.dbflow5") }
}
```

Set the [catalog version](including-in-project.md#version-catalog) to the
published snapshot, for example `5.0.0-alpha3-SNAPSHOT`. Run
`./gradlew build --refresh-dependencies` to pick up a newer build of that version.

## Maven Central release process

### One-time setup

Create the GitHub environment `maven-central` under **Settings → Environments**.
Restrict deployments to `master` and add these environment secrets.

| Secret | Value |
| --- | --- |
| `CENTRAL_USERNAME` | Central Portal user token username |
| `CENTRAL_PASSWORD` | Central Portal user token password |
| `DBFLOW_SIGNING_KEY` | ASCII-armored private PGP key |
| `DBFLOW_SIGNING_PASSWORD` | Signing key passphrase, if applicable |

[Publish the public key](https://central.sonatype.org/publish/requirements/gpg/)
so Central can verify the signatures. Keep the private key and token values
out of the repository.

### Stage and approve a release

1. Set an unused release version in `gradle.properties` on `master`.
2. In GitHub Actions, run [Stage release on Maven Central](../.github/workflows/maven-central.yml)
   on `master`. Enter the exact version from step 1.
3. The workflow tests the library, signs the publications, checks the ZIP and
   runs the standalone consumers. It uploads the bundle in `USER_MANAGED` mode.
4. When Central reports `VALIDATED`, review the [deployment](https://central.sonatype.com/publishing/deployments)
   and choose **Publish**. Once published, confirm a clean project can resolve
   the plugin and runtime using the [release settings](including-in-project.md#settings).

### Local release validation

To inspect the ZIP before uploading, start with an empty staging directory and
load the two signing variables securely. From the repository root, run

```sh
./gradlew publishDbflow --no-configuration-cache
python3 scripts/central_bundle.py --repository build/maven-repository \
  --output build/central-bundle.zip --version "$(sed -n 's/^version=//p' gradle.properties)"
```

The [pull request workflow](../.github/workflows/kotlin-compatibility.yml)
uses a temporary signing key and a local repository. It never uploads to Central.
