# Query language

Build queries from an adapter. Read `.query` to inspect the SQL without
executing it. The examples use the [getting started schema](../gettingstarted.md).

## Filters and ordering

```kotlin
import com.dbflow5.database.readableTransaction
import com.dbflow5.query.operations.like
import com.dbflow5.query.orderBy
import com.dbflow5.query.select

suspend fun firstPage(db: AppDatabase): List<User> = db.readableTransaction {
    (db.userAdapter.select()
        where (User.name like "A%")
        orderBy orderBy(User.id).asc()
        limit 10 offset 0).list()
}
```

Use parentheses to group conditions.

```kotlin
db.userAdapter.select() where (
    (User.name eq "Ada") or (User.name eq "Grace")
)
db.userAdapter.select() where (User.id `in` listOf(1, 2, 3))
db.userAdapter.select(User.name).distinct()
```

## Operators

| Kotlin | SQL |
| --- | --- |
| `eq` / `notEq` | `=` / `!=` |
| `greaterThan` / `greaterThanOrEq` | `>` / `>=` |
| `lessThan` / `lessThanOrEq` | `<` / `<=` |
| `like` / `notLike` / `glob` / `match` | `LIKE` / `NOT LIKE` / `GLOB` / `MATCH` |
| `` `in` `` / `notIn` | `IN` / `NOT IN` |
| `between` | `BETWEEN` |
| `and` / `or` | `AND` / `OR` |
| `` `as` `` | `AS` |

## Inserts and deletes

```kotlin
db.writableTransaction {
    userAdapter.insert(User.name.eq("Lin")).execute()
    (userAdapter.delete() where (User.name eq "Ada")).execute()
}
```

See [writes](storingdata.md) for updates and [query models](../advanced-usage/querymodels.md)
for a join with aliased columns.
