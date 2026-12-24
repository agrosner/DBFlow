package com.dbflow5.database

import kotlinx.atomicfu.atomic
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.Statement

/**
 * Provides internal conveniences.
 */
internal class JDBCConnectionWrapper(
    // null if in memory.
    private val name: String? = null,
    private val connection: Connection,
) {
    private val transactionDepth = atomic(0)

    val isReadOnly
        get() = connection.isReadOnly

    val isClosed
        get() = connection.isClosed

    val version
        get() = connection.createStatement().use { statement ->
            statement.executeQuery("PRAGMA user_version").use { cursor ->
                if (cursor.next()) cursor.getInt(1) else 0
            }
        }

    val inTransaction
        get() = transactionDepth.value > 0

    fun setVersion(newVersion: Int) {
        connection.createStatement().use { statement ->
            statement.executeUpdate("PRAGMA user_version = $newVersion")
        }
    }

    fun delete() {
        if (!isClosed) {
            close()
        }
        name?.let(::deleteFiles)
    }

    fun createStatement(): Statement = connection.createStatement()

    fun prepareStatement(query: String): PreparedStatement =
        connection.prepareStatement(query, Statement.RETURN_GENERATED_KEYS)

    private var rollbackOnly = false

    fun beginTransaction() {
        if (!inTransaction) {
            connection.autoCommit = false
            rollbackOnly = false
        }
        transactionDepth.incrementAndGet()
    }

    fun setTransactionSuccessful() {
        check(inTransaction)
        if (transactionDepth.value > 1) {
            transactionDepth.decrementAndGet()
            return
        }
        // Leave the outer transaction active if commit fails so the caller can roll back.
        check(!rollbackOnly) { "Nested transaction failed" }
        connection.commit()
        transactionDepth.value = 0
        resetAutoCommit()
    }

    fun rollback() {
        if (!inTransaction) return
        rollbackOnly = true
        if (transactionDepth.decrementAndGet() != 0) return
        try {
            connection.rollback()
            resetAutoCommit()
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }

    private fun resetAutoCommit() {
        try {
            connection.autoCommit = true
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }

    fun close() {
        if (!connection.isClosed) {
            connection.close()
        }
    }

    companion object {
        internal fun deleteFiles(name: String) {
            for (suffix in listOf("", "-wal", "-shm", "-journal")) {
                val file = File(name + suffix)
                check(!file.exists() || (file.isFile && file.delete())) { "Cannot delete database file" }
            }
        }


        fun openDatabase(name: String) = openDatabaseConnection(
            name = name,
            url = "jdbc:sqlite:$name?busy_timeout=30000",
        )

        fun createInMemory() = openDatabaseConnection(
            name = null,
            url = "jdbc:sqlite::memory:?busy_timeout=30000",
        )

        private fun openDatabaseConnection(
            name: String?,
            url: String,
        ): JDBCConnectionWrapper {
            val connection = DriverManager.getConnection(url).apply {
                autoCommit = true
            }
            return JDBCConnectionWrapper(name, connection)
        }
    }
}
