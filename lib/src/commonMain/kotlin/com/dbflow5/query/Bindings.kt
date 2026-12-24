package com.dbflow5.query

import com.dbflow5.data.Blob
import com.dbflow5.database.DatabaseConnection
import com.dbflow5.database.withArguments
import com.dbflow5.query.operations.*
import com.dbflow5.sql.Query

/** The public query string remains available for DDL, inspection and raw expressions. */
internal interface Bindable : Query {
    fun render(args: MutableList<Any?>?): String
}

internal fun Query.sql(args: MutableList<Any?>?): String =
    if (this is Bindable && args != null) render(args) else query

@Suppress("UNCHECKED_CAST")
internal fun SQLValueConverter<*>.parameter(value: Any?, args: MutableList<Any?>?): String {
    val converter = this as SQLValueConverter<Any?>
    if (args == null || this === LiteralValueConverter) return converter.convert(value)
    if (value is Query) return value.sql(args).trim()
    if (this is TypeConverterValueConverter<*, *> && value != null) {
        return innerValueConverter.parameter(typeConverter.getDBValue(value), args)
    }
    if (this is NullableConverter<*> && value != null) return delegate.parameter(value, args)
    // A custom SQL converter may emit an expression, not a scalar.
    if (value != null && this !== InferredObjectConverter && this !== NumberQueryConverter &&
        this !== StringQueryConverter && this !== ByteArrayQueryConverter &&
        this !== BlobQueryConverter && this !== EnumQueryConverter
    ) return converter.convert(value)
    args.add(when (value) {
        is Blob -> value.blob
        is Enum<*> -> value.name
        is String, is ByteArray, is Number, null -> value
        else -> value.toString()
    })
    return "?"
}

internal suspend fun <R> Bindable.runBound(db: DatabaseConnection, factory: ResultFactory<R>): R {
    val args = mutableListOf<Any?>()
    val sql = render(args)
    return factory.run { db.withArguments(args).createResult(sql) }
}
