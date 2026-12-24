# DBFlow

DBFlow maps Kotlin classes to SQLite tables on Android, the JVM, iOS and macOS.
Its compiler plugin generates database implementations, adapters and typed column references.

```kotlin
suspend fun usersNamed(db: AppDatabase, name: String): List<User> =
    db.readableTransaction {
        (select from User where (User.name eq name)).list()
    }
```

[Install DBFlow](usage2/including-in-project.md) · [Create your first database](usage2/gettingstarted.md) · [Browse the guides](SUMMARY.md)

## Installation

Apply the Gradle plugin `io.github.agrosner.dbflow5` to the module that defines
your models. It adds the runtime and compiler plugin. Kotlin imports still use
`com.dbflow5`.

For a checkout of `master`, use the [local Maven repository](usage2/publishing.md#stage-locally)
or a [composite build](usage2/including-in-project.md#from-this-repository).
For a published version, use [Maven Central](usage2/including-in-project.md#settings)
or the [snapshot repository](usage2/publishing.md#consuming-snapshots).

## Guides

- [Models and columns](usage2/usage/models.md) · [Relationships](usage2/usage/relationships.md) · [Migrations](usage2/usage/migrations.md)
- [Writes](usage2/usage/storingdata.md) · [Queries](usage2/usage/retrieval.md) · [Observe changes with Flow](usage2/usage/observability.md)
- [Android integrations](usage2/android.md) · [SQLCipher](usage2/advanced-usage/sqlciphersupport.md)
- [Migrate to DBFlow 5](usage2/5.0-migration-guide.md) · [Publish and test artifacts](usage2/publishing.md)

## Contributing

Use the Gradle wrapper, JDK 21 and Android SDK 36 to match CI. Run
`./gradlew :compiler:allTests :tests:jvmTest` before opening a pull request
against `master`. The Apple consumer tests run on Apple Silicon with Xcode.

Started at [Raizlabs](https://www.raizlabs.com) / [Rightpoint](https://www.rightpoint.com).
Maintained by [Andrew Grosner](https://github.com/agrosner).

## Build performance

After staging the [local Maven repository](usage2/publishing.md), run
`python3 scripts/benchmark_build.py --verify-cache --configuration-cache`
to check generation reuse and cleanup. Run `python3 scripts/benchmark_build.py`
for consumer timings. Add `--project repository` to measure the test module.
Use `--no-incremental` for comparison.

The [browser prototype](integration-tests/web) exercises Kotlin/JS and
Kotlin/Wasm with SQLite in a worker. It is separate from the published runtime.
