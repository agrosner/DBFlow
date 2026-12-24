package com.dbflow5.database

import co.touchlab.sqliter.DatabaseConfiguration
import co.touchlab.sqliter.DatabaseFileContext
import co.touchlab.sqliter.createDatabaseManager
import co.touchlab.sqliter.stringForQuery
import com.dbflow5.sqlEscapeString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSUUID

actual class DatabaseBackup(private val generatedDatabase: GeneratedDatabase) {
    private val fs = FileSystem.SYSTEM
    private fun path(name: String) = DatabaseFileContext.databasePath(name, null).toPath()
    private val backup get() = path(getTempDbFileName(generatedDatabase))

    actual fun movePrepackaged(databaseName: String, prepackagedName: String) {
        val dest = path(databaseName)
        if (fs.exists(dest)) return
        val source = bundledResource(prepackagedName) ?: return
        stage(dest) { fs.copy(source, it) }
    }

    actual fun restoreDatabase(databaseName: String, prepackagedName: String) {
        movePrepackaged(databaseName, prepackagedName)
    }

    actual fun restoreBackup(): Boolean {
        check(!generatedDatabase.isOpen && !generatedDatabase.isInMemory) { "Close the file database first" }
        if (!fs.exists(backup)) return false
        stage(path(generatedDatabase.databaseFileName)) { fs.copy(backup, it) }
        return true
    }

    actual fun backupDB() {
        check(!generatedDatabase.isInMemory && !generatedDatabase.isInTransaction)
        stage(backup) { generatedDatabase.execute("VACUUM INTO ?", listOf(it.toString())) }
    }

    private fun stage(destination: Path, write: (Path) -> Unit) {
        val parent = checkNotNull(destination.parent)
        fs.createDirectories(parent)
        val temp = parent / ".dbflow-${NSUUID().UUIDString}.db"
        val suffixes = listOf("-wal", "-shm", "-journal")
        try {
            write(temp)
            check((fs.metadata(temp).size ?: 0L) >= 512) { "Empty database snapshot" }
            validate(temp)
            check(suffixes.none { fs.exists((destination.toString() + it).toPath()) }) {
                "Close the database and recover any pending journal before restoring"
            }
            fs.atomicMove(temp, destination)
        } finally {
            fs.delete(temp)
            suffixes.forEach { fs.delete((temp.toString() + it).toPath()) }
        }
    }

    private fun validate(file: Path) {
        val manager = createDatabaseManager(DatabaseConfiguration(
            name = null, version = 1, inMemory = true, create = {}, upgrade = { _, _, _ -> }
        ))
        val db = manager.createSingleThreadedConnection()
        try {
            db.rawExecSql("ATTACH DATABASE ${sqlEscapeString(file.toString())} AS snapshot")
            val statement = db.createStatement("PRAGMA snapshot.quick_check(1)")
            try {
                check(statement.stringForQuery() == "ok") { "Invalid database snapshot" }
            } finally {
                statement.finalizeStatement()
            }
        } finally {
            db.close()
        }
    }
}
