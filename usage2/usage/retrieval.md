# Queries

Create the database before building a query. Both `select from User` and
`select from User::class` look up the adapter registered by `createDB`.

```kotlin
val users = db.readableTransaction {
    (select from User where (User.name eq "Ada")).list()
}

val user = db.readableTransaction {
    (db.userAdapter.select() where (User.id eq 1)).singleOrNull()
}
```

| Method | Result when no rows match |
| --- | --- |
| `list()` | Empty list |
| `singleOrNull()` | `null` |
| `single()` | Throws `SQLiteException` |

Both single-row methods read the first match. Import `firstOrNull` or
`exactlyOne` from `com.dbflow5.query`. Call `query.firstOrNull(db)` to allow
multiple matches or `query.exactlyOne(db)` to reject zero or multiple matches.

For raw SQL, import `com.dbflow5.database.rawQuery` and pass values separately,
for example `db.rawQuery("SELECT name FROM User WHERE id = ?", listOf(id))`.
Use trusted identifiers for table and column names. The DSL's `query`
property can contain values, so keep it out of logs.

## Count and existence

```kotlin
db.readableTransaction {
    val count = db.userAdapter.selectCountOf().execute(db).value
    val anyAda = (db.userAdapter.selectCountOf() where (User.name eq "Ada")).hasData()
}
```

Import `com.dbflow5.query.selectCountOf`. The count is a `Long`.

## Projections

Select individual columns with `db.userAdapter.select(User.id, User.name)`.
Use a [query model](../advanced-usage/querymodels.md) when the result shape
differs from the table.

For raw access, opt in to `DelicateDBFlowApi` and close the cursor in a
`finally` block. For live results, see [observability](observability.md).
