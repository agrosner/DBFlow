package com.dbflow5.database

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.sql.DriverManager

actual class DatabaseBackup(
    private val generatedDatabase: GeneratedDatabase,
    private val databaseWriter: DatabaseWriter = DatabaseWriter(),
) {
    private val live get() = File(generatedDatabase.platformSettings.directory, generatedDatabase.databaseFileName)
    private val backup get() = File(live.parentFile, getTempDbFileName(generatedDatabase))

    actual fun movePrepackaged(databaseName: String, prepackagedName: String) {
        val destination = File(databaseName)
        if (destination.exists()) return
        val input = listOfNotNull(Thread.currentThread().contextClassLoader, javaClass.classLoader)
            .firstNotNullOfOrNull { it.getResourceAsStream(prepackagedName) }
            ?: File(prepackagedName).takeIf { it.isFile }?.inputStream() ?: return
        input.use { source ->
            stageDatabase(destination, ::validate, ::replace) { databaseWriter.write(it, source) }
        }
    }

    actual fun restoreDatabase(databaseName: String, prepackagedName: String) {
        movePrepackaged(databaseName, prepackagedName)
    }

    actual fun restoreBackup(): Boolean {
        check(!generatedDatabase.isOpen && !generatedDatabase.isInMemory) { "Close the file database first" }
        if (!backup.isFile) return false
        stageDatabase(live, ::validate, ::replace) { backup.copyTo(it, overwrite = true) }
        return true
    }

    actual fun backupDB() {
        stageDatabase(backup, ::validate, ::replace) { generatedDatabase.snapshot(it) }
    }

    private fun replace(source: File, destination: File) {
        Files.move(source.toPath(), destination.toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun validate(file: File) {
        DriverManager.getConnection("jdbc:sqlite:${file.toURI()}?mode=ro").use { db ->
            db.createStatement().use { statement ->
                statement.executeQuery("PRAGMA quick_check(1)").use {
                    check(it.next() && it.getString(1) == "ok") { "Invalid database snapshot" }
                }
            }
        }
    }
}
