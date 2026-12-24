package com.dbflow5.web

import androidx.sqlite.*
import androidx.sqlite.driver.web.WebWorkerSQLiteDriver
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.w3c.dom.Worker

/** Experimental browser driver. A transaction holds the database until commit or rollback. */
internal class BrowserDatabase private constructor(
    private val worker: Worker,
    private val connection: SQLiteConnection,
) {
    private val lock = Mutex()
    private val version = MutableStateFlow(0L)
    private var closed = false

    class Session(private val connection: SQLiteConnection) {
        internal var active = true

        suspend fun execute(sql: String, bind: SQLiteStatement.() -> Unit = {}) {
            check(active)
            connection.prepare(sql).use {
                it.bind()
                it.step()
            }
        }

        suspend fun <T> query(
            sql: String,
            bind: SQLiteStatement.() -> Unit = {},
            row: SQLiteStatement.() -> T,
        ): List<T> {
            check(active)
            return connection.prepare(sql).use { statement ->
                statement.bind()
                buildList {
                    while (statement.step()) add(statement.row())
                }
            }
        }
    }

    suspend fun <T> read(block: suspend Session.() -> T): T = lock.withLock {
        check(!closed)
        val session = Session(connection)
        try {
            session.block()
        } finally {
            session.active = false
        }
    }

    suspend fun <T> write(block: suspend Session.() -> T): T = read {
        try {
            execute("BEGIN IMMEDIATE")
            val result = block()
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) { execute("COMMIT") }
            version.value++
            result
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                if (connection.inTransaction()) {
                    runCatching { execute("ROLLBACK") }.exceptionOrNull()?.let(failure::addSuppressed)
                }
            }
            throw failure
        }
    }

    fun <T> observe(block: suspend Session.() -> T) = version.map { read(block) }

    // Exercise recovery after the worker disappears without closing SQLite.
    internal suspend fun terminateWorkerForTest() = lock.withLock {
        closed = true
        worker.terminate()
    }

    suspend fun close() = lock.withLock {
        if (!closed) {
            closed = true
            connection.close()
            worker.terminate()
        }
    }

    companion object {
        suspend fun open(fileName: String = ":memory:"): BrowserDatabase {
            require(fileName == ":memory:" || fileName.matches(Regex("[A-Za-z0-9_-]+[.]db")))
            val worker = Worker("/dbflow-worker.js")
            try {
                val connection = WebWorkerSQLiteDriver(worker).open(fileName)
                return BrowserDatabase(worker, connection)
            } catch (failure: Throwable) {
                worker.terminate()
                throw failure
            }
        }
    }
}
