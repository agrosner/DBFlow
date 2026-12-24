package com.dbflow5.database

import java.sql.SQLException

class JDBCDatabaseConnection internal constructor(
    override val generatedDatabase: GeneratedDatabase,
    private val db: JDBCConnectionWrapper,
) :
    DatabaseConnection, BoundQueryDriver {

    override val isInTransaction: Boolean
        get() = db.inTransaction
    override val isOpen: Boolean
        get() = !db.isClosed
    override val version: Int
        get() = db.version

    override fun execute(query: String) {
        rethrowDBFlowException { db.prepareStatement(query).use { it.execute() } }
    }

    override suspend fun <R> executeTransaction(
        dbFn: suspend DatabaseConnection.() -> R
    ): R = try {
        db.beginTransaction()
        val result = dbFn()
        db.setTransactionSuccessful()
        result
    } catch (e: Throwable) {
        runCatching { db.rollback() }.exceptionOrNull()?.let(e::addSuppressed)
        throw e
    }

    override fun compileStatement(rawQuery: String): JDBCDatabaseStatement =
        JDBCDatabaseStatement.from(
            db.prepareStatement(rawQuery)
        )

    override fun queryWithArguments(sql: String, arguments: List<Any?>): FlowCursor {
        val statement = compileStatement(sql)
        return try {
            statement.bindArguments(arguments)
            JDBCFlowCursor(statement)
        } catch (error: Throwable) {
            statement.close()
            throw error
        }
    }

    override fun rawQuery(query: String): FlowCursor = rethrowDBFlowException {
        JDBCFlowCursor(compileStatement(query))
    }
}

fun SQLException.toDBFlowSQLiteException() =
    SQLiteException("A Database Error Occurred: $message", this)

inline fun <T> rethrowDBFlowException(fn: () -> T) = try {
    fn()
} catch (e: SQLException) {
    throw e.toDBFlowSQLiteException()
}
