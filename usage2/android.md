# Android integrations

Use the [version catalog](including-in-project.md#version-catalog) and add the
dependencies you need to `androidMain.dependencies` or your Android module's
`dependencies` block.

| Integration | Dependency | Minimum API |
| --- | --- | --- |
| LiveData | `implementation(libs.dbflow.livedata)` | 23 |
| Paging | `implementation(libs.dbflow.paging)` | 23 |
| RxJava 3 | `implementation(libs.dbflow.reactive.streams)` | 21 |
| [SQLCipher](advanced-usage/sqlciphersupport.md) | `implementation(libs.dbflow.sqlcipher)` | 23 |

For shared Kotlin code, use [Flow](usage/observability.md).

## LiveData

```kotlin
import com.dbflow5.livedata.toLiveData
import com.dbflow5.query.select

val users = db.userAdapter.select().toLiveData(db) { list() }
users.observe(owner) { rows -> /* Render rows. */ }
```

LiveData runs the query when it becomes active and on observed table changes.

## Paging

```kotlin
import com.dbflow5.paging.toDataSourceFactory
import com.dbflow5.query.select

val factory = db.userAdapter.select().toDataSourceFactory(db)
```

The adapter exposes the legacy AndroidX `DataSource.Factory` API backed by a
`PositionalDataSource`. Table changes invalidate the data source.

## RxJava 3

```kotlin
import com.dbflow5.database.beginTransactionAsync
import com.dbflow5.query.select
import com.dbflow5.reactivestreams.transaction.asSingle

val users = db.beginTransactionAsync { db.userAdapter.select().list() }.asSingle()
```

Use `asSingle()` for one transaction. To observe changes, call
`db.userAdapter.select().asFlowable(db) { list() }`.
