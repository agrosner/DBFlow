# Writes

Use `writableTransaction` for model changes. Keep the returned model when
SQLite assigns an autoincrement ID.

```kotlin
db.writableTransaction {
    val saved = userAdapter.save(User(name = "Ada"))
    userAdapter.update(saved.copy(name = "Ada Lovelace"))
    userAdapter.insert(User(name = "Grace"))
    userAdapter.delete(saved)
}
```

| Single row | Batch | Operation |
| --- | --- | --- |
| `save` | `saveAll` | Insert or replace |
| `insert` | `insertAll` | Insert |
| `update` | `updateAll` | Update by primary key |
| `delete` | `deleteAll` | Delete by primary key |

Batch methods take a collection. Use `userAdapter.exists(user)` inside a
transaction to check the primary key.

## Update matching rows

```kotlin
db.writableTransaction {
    (userAdapter.update()
        set (User.name eq "Grace")
        where (User.name eq "Ada")).execute()
}
```

Import `com.dbflow5.query.update`. Without a `where` clause, the update affects
every row. See the [query language](sqlitewrapperlanguage.md) for other builders.

## Callbacks

```kotlin
db.beginTransactionAsync {
    db.userAdapter.save(User(name = "Ada"))
}.enqueue(
    success = { _, saved -> /* Use the saved row. */ },
    error = { _, cause -> /* Handle the failure. */ },
)
```

`enqueue()` schedules work and returns immediately. `execute()` suspends until
the transaction finishes.
