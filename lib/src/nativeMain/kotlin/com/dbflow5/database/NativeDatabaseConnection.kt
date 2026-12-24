package com.dbflow5.database

import co.touchlab.sqliter.DatabaseConnection
import co.touchlab.sqliter.getVersion
import co.touchlab.sqliter.interop.SQLiteExceptionErrorCode
import com.dbflow5.config.FlowLog
import kotlinx.atomicfu.atomic

class NativeDatabaseConnection(
    override val generatedDatabase: GeneratedDatabase,
    internal val db: DatabaseConnection,
) : com.dbflow5.database.DatabaseConnection, BoundQueryDriver {

    private var inTransaction by atomic(false)
    private var rollbackOnly = false

    override val isInTransaction: Boolean
        get() = inTransaction
    override val version: Int
        get() = db.getVersion()

    override fun execute(query: String) = rethrowDBFlowException {
        FlowLog.log(FlowLog.Level.D, "Executing query")
        db.rawExecSql(query)
    }

    override suspend fun <R> executeTransaction(dbFn: suspend com.dbflow5.database.DatabaseConnection.() -> R): R {
        if (inTransaction) {
            try {
                return dbFn()
            } catch (failure: Throwable) {
                rollbackOnly = true
                throw failure
            }
        }
        db.beginTransaction()
        inTransaction = true
        rollbackOnly = false
        try {
            val result = dbFn()
            check(!rollbackOnly) { "Nested transaction failed" }
            db.setTransactionSuccessful()
            return result
        } finally {
            try {
                db.endTransaction()
            } finally {
                inTransaction = false
            }
        }
    }

    override fun compileStatement(rawQuery: String): DatabaseStatement = rethrowDBFlowException {
        // library throws exception if trying to create statement of table not created
        NativeDatabaseStatement(db.createStatement(rawQuery))
    }

    override fun rawQuery(query: String): FlowCursor = queryWithArguments(query, emptyList())

    override fun queryWithArguments(sql: String, arguments: List<Any?>): FlowCursor = rethrowDBFlowException {
        val statement = db.createStatement(sql)
        try {
            NativeDatabaseStatement(statement).bindArguments(arguments)
            NativeFlowCursor(statement.query(), statement)
        } catch (failure: Throwable) {
            statement.finalizeStatement()
            throw failure
        }
    }

    override val isOpen: Boolean
        get() = !db.closed
}

fun co.touchlab.sqliter.interop.SQLiteException.toDBFlowSQLiteException() =
    SQLiteException("A Database Error Occurred", this)

inline fun <T> rethrowDBFlowException(fn: () -> T) = try {
    fn()
} catch (e: co.touchlab.sqliter.interop.SQLiteException) {
    throw e.toDBFlowSQLiteException()
} catch (e: SQLiteExceptionErrorCode) {
    throw e.toDBFlowSQLiteException()
}
