package com.dbflow5.test

import com.dbflow5.database.bind
import com.dbflow5.database.read
import com.dbflow5.database.write
import com.dbflow5.mpp.use
import com.dbflow5.query.exactlyOne
import com.dbflow5.query.firstOrNull
import com.dbflow5.query.select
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

    private class Rollback : Exception()
}
