package smoke

import com.dbflow5.database.config.DBPlatformSettings
import com.dbflow5.database.execute
import com.dbflow5.database.rawQuery
import com.dbflow5.mpp.use
import com.dbflow5.query.select
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PublishedConsumerTest {
    @Test
    fun generatedDatabaseAndCompanionAreAvailable() {
        assertNotNull(SmokeDatabase_Database)
        // createDB registers the generated adapters. The query DSL resolves
        // those adapters through DatabaseObjectLookup, so it must run after
        // the database is initialized, just like in a real consumer.
        val db = openSmokeDatabase(DBPlatformSettings())
        try {
            assertEquals("Smoke", db.databaseName)
            db.writableDatabase
            assertTrue(db.isOpen)
            assertNotNull(select from User where (User.name eq "Ada"))
            db.execute("INSERT INTO `User` (id, name) VALUES (?, ?)", listOf(1, "Ada"))
            db.rawQuery("SELECT name FROM `User` WHERE id = ?", listOf(1)).use {
                assertTrue(it.moveToNext())
                assertEquals("Ada", it.getString(0))
            }
            db.close()
            db.writableDatabase
            assertTrue(db.isOpen)
        } finally {
            db.close()
        }
    }
}
