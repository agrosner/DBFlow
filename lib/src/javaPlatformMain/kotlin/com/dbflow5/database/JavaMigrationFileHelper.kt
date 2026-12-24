package com.dbflow5.database

import com.dbflow5.database.migration.MigrationFileHelper
import com.dbflow5.database.migration.executeSqlScript
import java.io.InputStream

interface JavaMigrationFileHelper : MigrationFileHelper {
    fun openFileStream(fileName: String): InputStream

    override fun executeMigration(fileName: String, dbFunction: (String) -> Unit) {
        // Read failures must abort the surrounding schema transaction.
        val script = openFileStream(fileName).bufferedReader().use { it.readText() }
        executeSqlScript(script, dbFunction)
    }
}
