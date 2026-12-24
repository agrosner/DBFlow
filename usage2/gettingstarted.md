# Getting started

[Apply the DBFlow plugin](including-in-project.md) first. Put the following code
in `commonMain` for Kotlin Multiplatform or `main` for a JVM project.

## Define the schema

```kotlin
import com.dbflow5.adapter.ModelAdapter
import com.dbflow5.annotation.Database
import com.dbflow5.annotation.PrimaryKey
import com.dbflow5.annotation.Table
import com.dbflow5.database.DBFlowDatabase
import com.dbflow5.database.config.DBPlatformSettings
import com.dbflow5.database.createDB
import com.dbflow5.database.readableTransaction
import com.dbflow5.database.writableTransaction
import com.dbflow5.query.select

@Table
data class User(
    @PrimaryKey(autoincrement = true) val id: Int = 0,
    val name: String,
)

@Database(version = 1, tables = [User::class])
abstract class AppDatabase : DBFlowDatabase<AppDatabase>() {
    abstract val userAdapter: ModelAdapter<User>
}
```

The plugin generates the database implementation and column properties such as
`User.name`. Declare an adapter property for each model you want to access through
the database.

## Open the database

```kotlin
fun openDatabase(platform: DBPlatformSettings): AppDatabase =
    createDB<AppDatabase>(platform) { copy(name = "App") }
```

Pass `DBPlatformSettings(context.applicationContext)` from Android or
`DBPlatformSettings()` from JVM or Apple code. Keep the returned instance
for as long as you need the database. Call `db.close()` when finished.

## Write and read

```kotlin
suspend fun addUser(db: AppDatabase, name: String): User =
    db.writableTransaction {
        userAdapter.save(User(name = name))
    }

suspend fun usersNamed(db: AppDatabase, name: String): List<User> =
    db.readableTransaction {
        (select from User where (User.name eq name)).list()
    }
```

Call `openDatabase` before building a query. The generated factory registers the
adapters used by `select from User`. The first database operation opens the SQLite
connection.

For a runnable example, see the [JVM consumer](../integration-tests/published-consumer)
and [Apple consumer](../integration-tests/published-native-consumer).
