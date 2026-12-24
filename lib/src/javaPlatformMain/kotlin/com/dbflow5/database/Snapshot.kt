package com.dbflow5.database

import java.io.File

internal fun GeneratedDatabase.snapshot(destination: File) {
    check(!isInMemory) { "A snapshot requires a file database" }
    check(!isInTransaction) { "Cannot back up inside a transaction" }
    execute("VACUUM INTO ?", listOf(destination.absolutePath))
}

internal fun stageDatabase(
    destination: File,
    validate: (File) -> Unit,
    replace: (File, File) -> Unit,
    write: (File) -> Unit,
) {
    val parent = checkNotNull(destination.absoluteFile.parentFile)
    check(parent.isDirectory || parent.mkdirs()) { "Cannot create database directory" }
    val stage = File.createTempFile(".dbflow-", ".db", parent)
    try {
        write(stage)
        check(stage.length() >= 512) { "Empty database snapshot" }
        validate(stage)
        check(listOf("-wal", "-shm", "-journal").none { File(destination.path + it).exists() }) {
            "Close the database and recover any pending journal before restoring"
        }
        replace(stage, destination)
    } finally {
        stage.delete()
        for (suffix in listOf("-wal", "-shm", "-journal")) File(stage.path + suffix).delete()
    }
}
