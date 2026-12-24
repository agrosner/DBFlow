# Indexes

To create an index explicitly, use `createIndexOn` inside a write transaction.

```kotlin
import com.dbflow5.database.writableTransaction
import com.dbflow5.query.createIndexOn

suspend fun indexUserNames(db: AppDatabase) {
    db.writableTransaction {
        userAdapter.createIndexOn(name = "user_name", property = User.name).execute()
    }
}
```

The builder uses `IF NOT EXISTS` by default. Call `unique()` before
`execute()` to create a unique index.

For declarative indexes, define `IndexGroup` entries on `@Table` and assign
columns with `@Index(indexGroups = [1])`. See the [index model](../../tests/src/commonMain/kotlin/com/dbflow5/test/IndexModel.kt)
and [SQL tests](../../tests/src/commonTest/kotlin/com/dbflow5/test/sql/language/IndexTest.kt).
