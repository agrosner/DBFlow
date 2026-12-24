# Relationships

## Foreign key

```kotlin
@Table
data class Author(
    @PrimaryKey(autoincrement = true) val id: Int = 0,
    @Column(name = "first_name") val firstName: String,
    @Column(name = "last_name") val lastName: String,
)

@Table
data class Blog(
    @PrimaryKey(autoincrement = true) val id: Int = 0,
    val name: String,
    @ForeignKey(saveForeignKeyModel = true) val author: Author?,
)
```

DBFlow stores the author's primary key on `Blog` and can load `Author` when you read a `Blog`.

`saveForeignKeyModel = true` saves the parent first. Leave it `false` (default) if you persist the parent yourself.

Enable SQLite enforcement on the database.

```kotlin
@Database(version = 1, foreignKeyConstraintsEnforced = true, tables = [Author::class, Blog::class])
abstract class AppDatabase : DBFlowDatabase<AppDatabase>()
```

Use `onDelete` and `onUpdate` for foreign key actions, `deferred` to defer enforcement, or `references` to customize the column mapping.

## Many-to-many

Annotate one side. The plugin generates a join table (`Artist_Song` here).

```kotlin
@ManyToMany(referencedTable = Song::class)
@Table
data class Artist(
    @PrimaryKey(autoincrement = true) val id: Int = 0,
    val name: String,
)

@Table
data class Song(
    @PrimaryKey(autoincrement = true) val id: Int = 0,
    val name: String,
)
```

Register `Artist` and `Song` on the database. DBFlow generates the join
model, so omit `Artist_Song` from the input schema. See the
[many-to-many test](../../tests/src/commonTest/kotlin/com/dbflow5/test/usecases/ManyToManyTest.kt)
for an example that saves both rows and their association.

`generateAutoIncrement` (default `true`) adds a `Long` primary key. Set it `false` to use both sides' keys as a composite PK.

## One-to-many

Annotate the parent table with `@OneToMany(childTable = Child::class)`.
Declare the foreign key on the child. See the [parent and child models](../../tests/src/commonMain/kotlin/com/dbflow5/test/OneToManyModels.kt).
