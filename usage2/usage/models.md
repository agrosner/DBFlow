# Models

A table is a Kotlin class with `@Table` and at least one `@PrimaryKey`.

```kotlin
@Table
data class User(
    @PrimaryKey(autoincrement = true) val id: Int = 0,
    val name: String,
    val email: String? = null,
)
```

Register it on `@Database(tables = [User::class])`.

## Generated code

- **`User.Companion`** — column properties (`User.name`), `select from User`, and the runtime adapter
- **`User_Adapter.kt`** — internal helpers (`TableOps`, binders, property getters) wired into the companion
- **`userAdapter`** — declare this abstract property on your database to access the adapter directly

You do not reference `*_Table` types or adapter delegate objects in app code.

## Columns

`@Table(allFields = true)` (default) maps every property. Use `@ColumnIgnore` to skip one. Set `allFields = false` and annotate each stored property with `@Column`, `@PrimaryKey`, or `@ForeignKey`.

```kotlin
@Table
data class User(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnIgnore val transientFlag: Boolean = false,
)
```

Rename a column with `@Column(name = "first_name")`.

Nullability is respected. Non-null properties are not assigned `null` from a cursor.

### Supported types

- Primitives and their nullable counterparts
- `String`, `Boolean`
- `com.dbflow5.data.Blob`
- Types with a [TypeConverter](typeconverters.md)
- Other tables only as `@ForeignKey` (or `@PrimaryKey` + `@ForeignKey`)

Use a related table for collections that need to be queried independently.

## Primary keys

Mark each key column with `@PrimaryKey`. Use `@PrimaryKey(autoincrement = true)` only for a single integer key.

```kotlin
@Table
data class Membership(
    @PrimaryKey val userId: String,
    @PrimaryKey val groupId: String,
)
```

## Unique

```kotlin
@Table
data class User(
    @PrimaryKey val id: Int = 0,
    @Unique val email: String,
)
```

To enforce uniqueness across two columns, give them the same group number.

```kotlin
@Table(
    uniqueColumnGroups = [
        UniqueGroup(groupNumber = 1, uniqueConflict = ConflictAction.FAIL),
    ]
)
data class Enrollment(
    @PrimaryKey val id: Int = 0,
    @Unique(unique = false, uniqueGroups = [1]) val studentId: Int,
    @Unique(unique = false, uniqueGroups = [1]) val courseId: Int,
)
```

## Defaults

Use `@Column(defaultValue = "…")` to supply a value when saving a null field. Kotlin constructor defaults apply when creating the model.

## FTS

`@Fts3` / `@Fts4` mark virtual tables. See the [SQLite FTS docs](https://www.sqlite.org/fts3.html).

## Temporary tables

```kotlin
@Table(temporary = true, createWithDatabase = false)
data class Scratch(@PrimaryKey val id: Int)
```

Set `createWithDatabase = false` to generate the adapter and skip table creation when the database opens.

## Constructor

DBFlow supports primary constructors with required parameters and immutable `val` properties. Give ignored constructor parameters defaults so DBFlow can construct the model from a row.

## Column names

Use `User.name` for the column and `db.userAdapter.sqlName()` for the quoted SQL table name.
