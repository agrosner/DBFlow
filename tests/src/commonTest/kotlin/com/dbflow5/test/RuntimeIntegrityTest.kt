package com.dbflow5.test

import com.dbflow5.database.bind
import com.dbflow5.database.execute
import com.dbflow5.database.rawQuery
import com.dbflow5.database.read
import com.dbflow5.database.write
import com.dbflow5.mpp.use
import com.dbflow5.query.exactlyOne
import com.dbflow5.query.firstOrNull
import com.dbflow5.query.select
import com.dbflow5.query.insert
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class RuntimeIntegrityTest : TestRule() {
    private val rule = DatabaseTestRule(TestDatabase_Database)

    @Test
    fun resultCardinality() = rule.runTest {
        assertSame(simpleModelAdapter, modelAdapter<SimpleModel>())
        val query = simpleModelAdapter.select()
        assertNull(query.firstOrNull(this))
        assertFailsWith<NoSuchElementException> { query.exactlyOne(this) }
        write { db.simpleModelAdapter.save(SimpleModel("one")) }
        assertEquals(SimpleModel("one"), query.exactlyOne(this))
        simpleModelAdapter.save(SimpleModel("two"))
        assertFailsWith<IllegalArgumentException> { query.exactlyOne(this) }
        assertEquals(2, read { db.simpleModelAdapter.select().list().size })
    }

    @Test
    fun numericBindings() = rule {
        execute("CREATE TABLE numbers (amount REAL, id INTEGER, optional INTEGER)")
        compileStatement("INSERT INTO numbers VALUES (?, ?, ?)").use {
            it.bind(1, 1.25 as Number)
            it.bind(2, Long.MAX_VALUE as Number)
            it.bind(3, null as Number?)
            it.execute()
        }
        rawQuery("SELECT * FROM numbers").use {
            check(it.moveToNext())
            assertEquals(1.25, it.getDouble(0))
            assertEquals(Long.MAX_VALUE, it.getLong(1))
            assertNull(it.getLongOrNull(2))
        }
    }

    @Test
    fun rollbackSequence() = rule.runTest {
        val random = Random(1753)
        val expected = mutableSetOf<String>()
        repeat(20) { i ->
            val fail = random.nextBoolean()
            try {
                executeTransaction {
                    execute("INSERT INTO SimpleModel VALUES ('row$i')")
                    if (fail) throw Rollback()
                }
                expected += "row$i"
            } catch (_: Rollback) {
                check(fail)
            }
            assertEquals(expected, simpleModelAdapter.select().list().map { it.name }.toSet())
        }
    }

    @Test
    fun boundValuesSurviveReadsAndWrites() = rule.runTest {
        val value = "D'Angelo ? ; ✓"
        simpleModelAdapter.insert().values(value).execute()
        val query = simpleModelAdapter.select() where (SimpleModel.name eq value)
        assertEquals(value, query.exactlyOne(this).name)
        execute("CREATE TABLE binary_data (id INTEGER, payload BLOB)")
        val bytes = byteArrayOf(0, -1, 42)
        execute("INSERT INTO binary_data VALUES (?, ?)", listOf(Long.MIN_VALUE, bytes))
        rawQuery("SELECT id FROM binary_data WHERE payload = ?", listOf(bytes)).use {
            check(it.moveToNext())
            assertEquals(Long.MIN_VALUE, it.getLong(0))
        }
    }

    @Test
    fun cancellationDoesNotRollBackAnUnrelatedWriter() = rule.runTest {
        val database = this
        coroutineScope {
            val ready = CompletableDeferred<Unit>()
            val first = launch {
                database.write {
                    db.simpleModelAdapter.save(SimpleModel("aborted"))
                    ready.complete(Unit)
                    awaitCancellation()
                }
            }
            ready.await()
            val second = async(start = CoroutineStart.UNDISPATCHED) {
                database.write { db.simpleModelAdapter.save(SimpleModel("kept")) }
            }
            check(!second.isCompleted)
            first.cancelAndJoin()
            second.await()
        }
        assertEquals("kept", simpleModelAdapter.select().exactlyOne(this).name)
    }

    @Test
    fun scopedLookupRejectsAnotherDatabase() = rule {
        val first = this
        DatabaseTestRule(TestForeignKeyDatabase_Database) {
            copy(inMemory = true)
        }.invoke {
            assertFailsWith<IllegalArgumentException> { modelAdapter<SimpleModel>() }
            assertFailsWith<IllegalArgumentException> { first.modelAdapter<TestForeignKeyDatabase.SimpleModel2>() }
        }
    }

    private class Rollback : Exception()
}
