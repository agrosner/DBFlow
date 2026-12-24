# Query models

A `@Query` class maps the result of a `SELECT` without creating a table.
This example joins the [Author and Blog tables](../usage/relationships.md#foreign-key).

```kotlin
@Query
data class AuthorNameQuery(
    val blogName: String,
    val authorId: Int,
    val blogId: Int,
)
```

```kotlin
@Database(version = 1, tables = [Author::class, Blog::class], queries = [AuthorNameQuery::class])
abstract class AppDatabase : DBFlowDatabase<AppDatabase>() {
    abstract val blogAdapter: ModelAdapter<Blog>
    abstract val authorAdapter: ModelAdapter<Author>
    abstract val authorNameQueryAdapter: QueryAdapter<AuthorNameQuery>
}
```

Use aliases that match the result properties. Import `innerJoin` from `com.dbflow5.query` and the generated `author_id` extension from the model package.

```kotlin
db.readableTransaction {
    (db.blogAdapter.select(
        Blog.name.withTable().`as`("blogName"),
        Blog.author_id.withTable().`as`("authorId"),
        Blog.id.withTable().`as`("blogId"),
    ) innerJoin db.authorAdapter
        on (Blog.author_id.withTable() eq Author.id.withTable()))
        .list(db.authorNameQueryAdapter)
}
```

`@QueryModel` is a deprecated alias of `@Query`.
