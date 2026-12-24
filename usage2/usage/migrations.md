# Migrations

Update the model, increase the database version and register the migration on
`@Database`. For example, add `val email: String? = null` to `User` in version 2.

```kotlin
import com.dbflow5.adapter.migrationAdapter
import com.dbflow5.annotation.Database
import com.dbflow5.annotation.Migration
import com.dbflow5.database.DBFlowDatabase
import com.dbflow5.database.scope.MigrationScope
import com.dbflow5.query.migration.ColumnAlter
import com.dbflow5.query.migration.alterTable
import com.dbflow5.sql.SQLiteType

@Database(
    version = 2,
    tables = [User::class],
    migrations = [AddEmailMigration::class],
)
abstract class AppDatabase : DBFlowDatabase<AppDatabase>()

@Migration(version = 2, priority = 1)
class AddEmailMigration : com.dbflow5.database.migration.Migration {
    override suspend fun MigrationScope.migrate() {
        if (!(migrationAdapter("User") hasColumn "email")) {
            (alterTable("User") addColumn ColumnAlter.Plain(
                name = "email",
                type = SQLiteType.TEXT,
            )).execute()
        }
    }
}
```

On a fresh install, DBFlow creates tables from the current models, then runs
migrations from version 0 through the current version. The column check avoids
adding `email` twice. On upgrade, DBFlow starts at the previous version plus one.
For the same version, lower `priority` values run first.

Use the supplied `MigrationScope`. Opening the same database inside a migration
can trigger recursive initialization.

## SQL files

DBFlow runs SQL files before Kotlin migrations for the same version. Use the
configured database name as the directory name.

| Platform | Example for version 2 of `AppDatabase` |
| --- | --- |
| Android | `src/main/assets/migrations/AppDatabase/2.sql` in an Android module |
| JVM | `migrations/AppDatabase/2.sql` under `src/main/resources` or `src/commonMain/resources` |
| Apple | Copy `migrations/AppDatabase/2.sql` into the app bundle, preserving the directory structure. |

The plugin indexes numeric SQL filenames for packaged resources.
A missing file listed in the index aborts the upgrade.

End each SQL statement with a semicolon. Test both a clean install and an
upgrade from a previous database. See the [prepackaged database example](../../tests/src/commonMain/kotlin/com/dbflow5/test/PrepackagedDB.kt).
