package com.dbflow5.database

import com.dbflow5.mpp.use

/** Drivers can implement this to support typed parameters on SELECT statements. */
interface BoundQueryDriver {
    fun queryWithArguments(sql: String, arguments: List<Any?>): FlowCursor
}

private fun DatabaseConnection.driver(): DatabaseConnection =
    if (this is GeneratedDatabase) writableDatabase else this

/** The caller owns the returned cursor. SQL contains positional ? placeholders. */
fun DatabaseConnection.rawQuery(sql: String, arguments: List<Any?>): FlowCursor {
    if (arguments.isEmpty()) return rawQuery(sql)
    val driver = driver() as? BoundQueryDriver
        ?: throw UnsupportedOperationException("This driver does not support bound queries")
    return driver.queryWithArguments(sql, arguments)
}

fun DatabaseConnection.execute(sql: String, arguments: List<Any?>) {
    compileStatement(sql).use { statement ->
        statement.bindArguments(arguments)
        statement.execute()
    }
}

internal fun DatabaseStatement.bindArguments(arguments: List<Any?>) {
    arguments.forEachIndexed { i, value ->
        val index = i + 1
        when (value) {
            null -> bindNull(index)
            is String -> bindString(index, value)
            is Boolean -> bind(index, value)
            is ByteArray -> bindBlob(index, value)
            is Number -> bindNumber(index, value)
            else -> throw IllegalArgumentException("Unsupported SQL argument at index $index")
        }
    }
}

internal fun DatabaseConnection.withArguments(arguments: List<Any?>): DatabaseConnection {
    if (arguments.isEmpty()) return this
    return object : DatabaseConnection by this {
        override fun compileStatement(rawQuery: String): DatabaseStatement {
            val statement = this@withArguments.compileStatement(rawQuery)
            try {
                statement.bindArguments(arguments)
                return statement
            } catch (error: Throwable) {
                statement.close()
                throw error
            }
        }

        override fun rawQuery(query: String): FlowCursor =
            this@withArguments.rawQuery(query, arguments)
    }
}
