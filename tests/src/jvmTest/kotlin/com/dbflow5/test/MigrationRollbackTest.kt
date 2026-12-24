package com.dbflow5.test

import com.dbflow5.database.config.DBPlatformSettings
import com.dbflow5.database.migration.MigrationFileHelper
import com.dbflow5.database.JDBCOpenHelper
import com.dbflow5.database.migration.DefaultMigrator
import com.dbflow5.mpp.use
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.*

class MigrationRollbackTest {
    @Test
    fun failedUpgradeKeepsSchemaRowsAndVersion() {
        val directory = Files.createTempDirectory("dbflow-upgrade").toFile()
        val database = directory.resolve("Upgrade.db")
        val url = "jdbc:sqlite:$database"
        val executed = mutableListOf<String>()
        var fail = true
        val migrations = object : MigrationFileHelper {
            override fun getListFiles(dbMigrationPath: String) = listOf("3.sql", "2.sql")
            override fun executeMigration(fileName: String, dbFunction: (String) -> Unit) {
                val name = fileName.substringAfterLast('/')
                executed += name
                if (name == "2.sql") {
                    dbFunction("ALTER TABLE sample ADD COLUMN extra TEXT")
                } else {
                    dbFunction("INSERT INTO sample(id) VALUES (2)")
                    if (fail) error("Interrupted upgrade")
                }
            }
        }
        try {
            DriverManager.getConnection(url).use { connection ->
                connection.createStatement().use { statement ->
                    statement.execute("CREATE TABLE sample(id INTEGER PRIMARY KEY)")
                    statement.execute("INSERT INTO sample VALUES (1)")
                    statement.execute("PRAGMA user_version=1")
                }
            }
            val settings = DBPlatformSettings(directory = directory)
            val original = TestDatabase_Database.create(settings) { copy(name = "Upgrade") }
            val target = object : com.dbflow5.database.GeneratedDatabase by original {
                override val databaseVersion = 3
                override val tables = emptyList<kotlin.reflect.KClass<*>>()
                override val views = emptyList<kotlin.reflect.KClass<*>>()
            }
            val helper = JDBCOpenHelper(target, null, DefaultMigrator(migrations, target))
            try {
                assertFailsWith<IllegalStateException> { helper.database }
                assertFalse(helper.isOpen)
                DriverManager.getConnection(url).use { connection ->
                    connection.createStatement().use { statement ->
                        fun scalar(sql: String) = statement.executeQuery(sql).use {
                            check(it.next())
                            it.getInt(1)
                        }
                        assertEquals(1, scalar("PRAGMA user_version"))
                        assertEquals(1, scalar("SELECT count(*) FROM sample"))
                        assertEquals(1, scalar("SELECT count(*) FROM pragma_table_info('sample')"))
                    }
                }
                fail = false
                assertEquals(3, helper.database.version)
                assertEquals(listOf("2.sql", "3.sql", "2.sql", "3.sql"), executed)
                assertEquals(2L, helper.database.compileStatement("SELECT count(*) FROM sample").use {
                    it.simpleQueryForLong()
                })
            } finally {
                helper.close()
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
