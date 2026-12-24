package com.dbflow5.database

import com.dbflow5.database.migration.MigrationFileHelper
import com.dbflow5.database.migration.executeSqlScript
import com.dbflow5.database.migration.migrationIndex
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSBundle
import platform.Foundation.NSProcessInfo

internal fun bundledResource(name: String): Path? {
    val resourceDir = NSProcessInfo.processInfo.environment["DBFLOW_RESOURCES_DIR"] as? String
    return listOfNotNull(resourceDir, NSBundle.mainBundle.resourcePath)
        .map { it.toPath() / name }.firstOrNull(FileSystem.SYSTEM::exists)
}

class NativeMigrationFileHelper : MigrationFileHelper {
    override fun getListFiles(dbMigrationPath: String): List<String> {
        val dir = bundledResource(dbMigrationPath) ?: return emptyList()
        val index = dir / "index-v1.txt"
        val fs = FileSystem.SYSTEM
        if (fs.exists(index)) return migrationIndex(fs.read(index) { readUtf8() })
        return fs.list(dir).map { it.name }.filter { it.endsWith(".sql") }
    }

    override fun executeMigration(fileName: String, dbFunction: (String) -> Unit) {
        val path = checkNotNull(bundledResource(fileName)) { "Missing migration $fileName" }
        executeSqlScript(FileSystem.SYSTEM.read(path) { readUtf8() }, dbFunction)
    }
}
