package com.dbflow5.test

import com.dbflow5.config.JournalMode
import com.dbflow5.database.config.DBPlatformSettings
import com.dbflow5.database.getTempDbFileName
import com.dbflow5.mpp.use
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class SnapshotTest {
    @Test
    fun walAndFailedRestore() = runBlocking {
        val dir = Files.createTempDirectory("dbflow").toFile()
        val db = TestDatabase_Database.create(DBPlatformSettings(directory = dir)) {
            copy(name = "recovery", journalMode = JournalMode.WriteAheadLogging)
        }
        fun rows() = db.compileStatement("SELECT COUNT(*) FROM sample").use { it.simpleQueryForLong() }
        try {
            db.execute("CREATE TABLE sample(id INTEGER PRIMARY KEY)")
            db.execute("INSERT INTO sample VALUES (1)")
            assertTrue(dir.resolve("recovery.db-wal").length() > 0)
            db.createBackup()
            db.execute("INSERT INTO sample VALUES (2)")
            assertEquals(2L, rows())
            assertFailsWith<IllegalStateException> { db.restoreBackup() }
            db.close()
            assertTrue(db.restoreBackup())
            assertEquals(1L, rows())
            db.close()
            dir.resolve(getTempDbFileName(db)).writeText("incomplete")
            assertFails { db.restoreBackup() }
            assertEquals(1L, rows())
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }
}
