# Databases

List each table, view, query model and migration on the database that owns it.
[Getting started](../gettingstarted.md) shows a minimal schema.

```kotlin
@Database(
    version = 2,
    foreignKeyConstraintsEnforced = true,
    tables = [User::class, Author::class, Blog::class],
    views = [AuthorView::class],
    queries = [AuthorNameQuery::class],
    migrations = [AddEmailMigration::class],
)
abstract class AppDatabase : DBFlowDatabase<AppDatabase>() {
    abstract val userAdapter: ModelAdapter<User>
    abstract val authorAdapter: ModelAdapter<Author>
    abstract val blogAdapter: ModelAdapter<Blog>
    abstract val authorViewAdapter: ViewAdapter<AuthorView>
    abstract val authorNameQueryAdapter: QueryAdapter<AuthorNameQuery>
}
```

## Open

The compiler plugin rewrites `createDB<AppDatabase>` to the generated
`AppDatabase_Database.create` factory.

| Call site | Example |
| --- | --- |
| Shared Kotlin | `createDB<AppDatabase>(platformSettings)` |
| Android | `createDB<AppDatabase>(context.applicationContext)` |
| JVM or Apple | `createDB<AppDatabase>()` |

The factory registers adapters before returning. Build queries such as
`select from User` and `select from User::class` after this step. SQLite opens
lazily on the first database operation. Access `db.writableDatabase` to open
the connection and run pending migrations immediately.

## Settings

```kotlin
val db = createDB<AppDatabase>(platformSettings) {
    copy(name = "App", inMemory = true)
}
```

| Setting | Default | Purpose |
| --- | --- | --- |
| `name` | Database class name | File stem and migration directory |
| `databaseExtensionName` | `.db` | File suffix |
| `inMemory` | `false` | Keep data only while the connection is open |
| `journalMode` | `Automatic` | Select SQLite journal mode |
| `openHelperCreator` | Platform helper | Supply a custom helper such as [SQLCipher](../advanced-usage/sqlciphersupport.md) |
| `databaseCallback` | `null` | Receive lifecycle events |
| `throwExceptionsOnCreate` | `true` | Propagate table creation errors |

Call `db.close()` when the owner releases the database. `db.destroy()` also
deletes the database file.

## Transactions

Both transaction functions suspend and run on the database transaction dispatcher.
A write block has the database as its receiver. A read block exposes a read-only
scope with the database available as `db`.

```kotlin
db.writableTransaction { userAdapter.save(user) }
val users = db.readableTransaction { db.userAdapter.select().list() }
```

The `read` and `write` extensions in `com.dbflow5.database` both expose the
database as `db`. Use `db.modelAdapter<User>()` to look up a table on this
database. Nest transactions only on the same database.

Keep an instance of each database and pass it to the code that uses it.
Use distinct model types for separate databases.

## JVM applications

Pass `DBPlatformSettings(directory = File("data"))` to choose a directory.
Callbacks default to `Dispatchers.Default`. Supply a UI dispatcher if needed.
Choose an SLF4J provider in your application to receive logs.

## Snapshots

For a file database, call `db.createBackup()` outside a transaction and
wait for completion. It requires SQLite with `VACUUM INTO` support.
Close all connections before calling `db.restoreBackup()` on a background
thread. A missing backup returns `false`. A failed integrity check throws
before replacing the database. Use the driver's backup API for encrypted databases.
