package com.dbflow5.test

import com.dbflow5.database.JDBCMigrationFileHelper
import com.dbflow5.database.JavaMigrationFileHelper
import com.dbflow5.config.JournalMode
import com.dbflow5.database.config.DBPlatformSettings
import java.io.IOException
import java.net.URLClassLoader
import java.nio.file.Files
import java.sql.DriverManager
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MigrationResourcesTest {
    @Test
    fun packagedScripts() {
        val jar = Files.createTempFile("migrations", ".jar")
        val thread = Thread.currentThread()
        val original = thread.contextClassLoader
        try {
            JarOutputStream(Files.newOutputStream(jar)).use { out ->
                fun entry(name: String, contents: String) {
                    out.putNextEntry(JarEntry("migrations/Packed/$name"))
                    out.write(contents.toByteArray())
                    out.closeEntry()
                }
                entry("index-v1.txt", "2.sql\n3.sql\n")
                entry("2.sql", """
                    -- comment ;
                    CREATE TABLE src(v); CREATE TABLE dst(v);
                    CREATE TRIGGER copy AFTER INSERT ON src BEGIN
                      INSERT INTO dst VALUES(CASE WHEN new.v IS NULL THEN 'x' ELSE new.v END);
                      INSERT INTO dst VALUES('a;''b');
                    END; /* ; */ INSERT INTO src VALUES('test');
                """.trimIndent())
            }
            URLClassLoader(arrayOf(jar.toUri().toURL()), original).use { loader ->
                thread.contextClassLoader = loader
                val helper = JDBCMigrationFileHelper()
                assertEquals(listOf("2.sql", "3.sql"), helper.getListFiles("migrations/Packed"))
                DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
                    connection.createStatement().use { s ->
                        helper.executeMigration("migrations/Packed/2.sql") { s.execute(it) }
                        s.executeQuery("SELECT count(*) FROM dst").use {
                            check(it.next())
                            assertEquals(2, it.getInt(1))
                        }
                    }
                }
                assertFailsWith<IllegalStateException> { helper.executeMigration("migrations/Packed/3.sql") {} }
            }
        } finally {
            thread.contextClassLoader = original
            Files.deleteIfExists(jar)
        }
    }

    @Test
    fun ioFailuresPropagate() {
        val helper = object : JavaMigrationFileHelper {
            override fun getListFiles(dbMigrationPath: String) = emptyList<String>()
            override fun openFileStream(fileName: String): Nothing = throw IOException()
        }
        assertFailsWith<IOException> { helper.executeMigration("2.sql") {} }
    }

    @Test
    fun journalSelection() {
        for (low in listOf(true, false)) {
            val settings = DBPlatformSettings(isLowRamDevice = low)
            val auto = if (low) JournalMode.Truncate else JournalMode.WriteAheadLogging
            assertEquals(auto, JournalMode.Automatic.adjustIfAutomatic(settings))
            for (mode in listOf(JournalMode.Truncate, JournalMode.WriteAheadLogging)) {
                assertEquals(mode, mode.adjustIfAutomatic(settings))
            }
        }
    }
}
