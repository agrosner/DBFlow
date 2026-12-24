package com.dbflow5.sqlcipher

import android.database.sqlite.SQLiteException
import com.dbflow5.database.AndroidFlowCursor
import com.dbflow5.database.DatabaseConnection
import com.dbflow5.database.DatabaseStatement
import com.dbflow5.database.FlowCursor
import com.dbflow5.database.GeneratedDatabase
import net.zetetic.database.sqlcipher.SQLiteDatabase

/**
 * Description: Implements the code necessary to use a [SQLiteDatabase] in dbflow.
 */
class SQLCipherDatabaseConnection
internal constructor(
    val database: SQLiteDatabase,
    override val generatedDatabase: GeneratedDatabase,
) : DatabaseConnection, com.dbflow5.database.BoundQueryDriver {

    override val version: Int
        get() = database.version

    override val isInTransaction: Boolean
        get() = database.inTransaction()

    override val isOpen: Boolean
        get() = database.isOpen

    override fun execute(query: String) = rethrowDBFlowException {
        database.execSQL(query)
    }

    override suspend fun <R> executeTransaction(dbFn: suspend DatabaseConnection.() -> R): R {
        try {
            database.beginTransaction()
            val result = dbFn()
            database.setTransactionSuccessful()
            return result
        } finally {
            database.endTransaction()
        }
    }

    override fun compileStatement(rawQuery: String): DatabaseStatement = rethrowDBFlowException {
        SQLCipherStatement.from(database.compileStatement(rawQuery))
    }

    override fun queryWithArguments(sql: String, arguments: List<Any?>): FlowCursor =
        rethrowDBFlowException { AndroidFlowCursor(database.rawQuery(sql, arguments.toTypedArray())) }

    override fun rawQuery(query: String): FlowCursor =
        rethrowDBFlowException {
            AndroidFlowCursor(database.rawQuery(query, null as Array<String>?))
        }

    companion object {

        @JvmStatic
        fun from(
            database: SQLiteDatabase,
            dbFlowDatabase: GeneratedDatabase,
        ): SQLCipherDatabaseConnection = SQLCipherDatabaseConnection(database, dbFlowDatabase)
    }
}

fun SQLiteException.toDBFlowSQLiteException() =
    com.dbflow5.database.SQLiteException("A Database Error Occurred", this)

inline fun <T> rethrowDBFlowException(fn: () -> T) = try {
    fn()
} catch (e: SQLiteException) {
    throw e.toDBFlowSQLiteException()
}
