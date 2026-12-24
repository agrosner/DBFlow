package com.dbflow5.web

import com.dbflow5.test.SimpleModel
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

fun main() {
    MainScope().launch {
        try {
            if (window.location.search.contains("storage-denied")) {
                val error = runCatching { BrowserDatabase.open("denied.db") }.exceptionOrNull()
                check(error?.message?.contains("Persistent storage unavailable") == true) { "Expected a storage error" }
                document.title = "passed"
                return@launch
            }
            val persistent = window.location.search.contains("persistent")
            val db = BrowserDatabase.open(if (persistent) "browser.db" else ":memory:")
            try {
                if (persistent) {
                    val failure = runCatching { BrowserDatabase.open("browser.db") }.exceptionOrNull()
                    check(failure != null) { "Concurrent storage owner was accepted" }
                }
                checkDatabase(db, persistent)
                if (persistent && !window.location.search.contains("reload")) db.terminateWorkerForTest()
            } finally {
                db.close()
            }
            document.title = "passed"
        } catch (error: Throwable) {
            println(error.stackTraceToString())
            document.title = "failed"
        }
    }
}

private suspend fun checkDatabase(db: BrowserDatabase, persistent: Boolean) = coroutineScope {
    val previous = db.read { query("PRAGMA user_version") { getLong(0) }.single() }
    if (persistent && window.location.search.contains("reload")) {
        check(previous == 1L)
        db.write {
            check(query("SELECT COUNT(*) FROM entries") { getLong(0) }.single() == 1L)
            execute("ALTER TABLE entries ADD COLUMN label TEXT")
            execute("PRAGMA user_version = 2")
        }
        return@coroutineScope
    }
    db.write {
        execute(checkNotNull(document.getElementById("schema")?.textContent))
        val model = SimpleModel("D'Angelo")
        execute("INSERT INTO SimpleModel(name) VALUES (?)") { bindText(1, model.name) }
        check(query("SELECT name FROM SimpleModel") { SimpleModel(getText(0)) }.single() == model)
        execute("CREATE TABLE entries(id INTEGER PRIMARY KEY, payload BLOB)")
        execute("PRAGMA user_version = 1")
    }
    val changes = async(start = CoroutineStart.UNDISPATCHED) {
        db.observe { query("SELECT count(*) FROM entries") { getLong(0) }.single() }.take(2).toList()
    }
    val bytes = byteArrayOf(-1, 0, 42)
    db.write {
        // The web binding API uses JS numbers. Preserve all 64 bits with decimal text and INTEGER affinity.
        execute("INSERT INTO entries VALUES (?, ?)") {
            bindText(1, Long.MAX_VALUE.toString())
            bindBlob(2, bytes)
        }
    }
    check(changes.await() == listOf(0L, 1L))
    val entered = CompletableDeferred<Unit>()
    val job = launch {
        db.write {
            execute("DELETE FROM entries")
            entered.complete(Unit)
            awaitCancellation()
        }
    }
    entered.await()
    job.cancelAndJoin()
    db.read {
        val row = query("SELECT CAST(id AS TEXT), payload FROM entries") {
            getText(0).toLong() to getBlob(1)
        }.single()
        check(row.first == Long.MAX_VALUE && row.second.contentEquals(bytes))
    }
    db.write { execute("UPDATE entries SET payload = NULL") }
    db.write { execute("DELETE FROM entries") }
    db.write { execute("INSERT INTO entries VALUES (1, NULL)") }
}
