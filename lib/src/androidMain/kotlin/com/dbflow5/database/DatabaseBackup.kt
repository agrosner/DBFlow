package com.dbflow5.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.system.Os
import java.io.File
import java.io.FileNotFoundException

actual class DatabaseBackup(
    private val context: Context,
    private val generatedDatabase: GeneratedDatabase,
    private val databaseWriter: DatabaseWriter = DatabaseWriter(),
) {
    private val live get() = context.getDatabasePath(generatedDatabase.databaseFileName)
    private val backup get() = context.getDatabasePath(getTempDbFileName(generatedDatabase))

    actual fun movePrepackaged(databaseName: String, prepackagedName: String) {
        val destination = context.getDatabasePath(databaseName)
        if (destination.exists()) return
        val input = try {
            context.assets.open(prepackagedName)
        } catch (_: FileNotFoundException) {
            return
        }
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
        if (generatedDatabase.writableDatabase !is AndroidDatabase) {
            throw UnsupportedOperationException("Use the driver's encrypted backup API")
        }
        stageDatabase(backup, ::validate, ::replace) { generatedDatabase.snapshot(it) }
    }

    private fun replace(source: File, destination: File) = Os.rename(source.path, destination.path)

    private fun validate(file: File) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("PRAGMA quick_check(1)", null).use {
                check(it.moveToFirst() && it.getString(0) == "ok") { "Invalid database snapshot" }
            }
        }
    }
}
