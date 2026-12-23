package smoke

import com.dbflow5.database.config.DBPlatformSettings
import com.dbflow5.query.select
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PublishedConsumerTest {
    @Test
    fun generatedDatabaseAndCompanionAreAvailable() {
        assertNotNull(SmokeDatabase_Database)
        assertNotNull(select from User where (User.name eq "Ada"))
        val db = openSmokeDatabase(DBPlatformSettings())
        try {
            assertEquals("Smoke", db.databaseName)
        } finally {
            db.close()
        }
    }
}
