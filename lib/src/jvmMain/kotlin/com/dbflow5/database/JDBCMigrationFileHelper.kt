package com.dbflow5.database

import com.dbflow5.database.migration.migrationIndex
import java.io.File
import java.io.InputStream
import java.net.JarURLConnection

class JDBCMigrationFileHelper : JavaMigrationFileHelper {
    private val loader = Thread.currentThread().contextClassLoader ?: javaClass.classLoader

    override fun getListFiles(dbMigrationPath: String): List<String> {
        val names = linkedSetOf<String>()
        loader.getResources("$dbMigrationPath/index-v1.txt").toList().forEach { index ->
            names += migrationIndex(index.openStream().bufferedReader().use { it.readText() })
        }
        // Support older jars with explicit directory entries and exploded classes.
        loader.getResources(dbMigrationPath).toList().forEach { url ->
            when (url.protocol) {
                "file" -> File(url.toURI()).listFiles()?.forEach { names += it.name }
                "jar" -> {
                    val jar = url.openConnection() as JarURLConnection
                    jar.useCaches = false
                    jar.jarFile.use { file ->
                        file.entries().asSequence().map { it.name }
                            .filter { it.startsWith("$dbMigrationPath/") }
                            .map { it.removePrefix("$dbMigrationPath/") }
                            .filterNot { '/' in it }.forEach { names += it }
                    }
                }
            }
        }
        return names.filter { it.endsWith(".sql") }
    }

    override fun openFileStream(fileName: String): InputStream =
        checkNotNull(loader.getResourceAsStream(fileName)) { "Missing migration $fileName" }
}
