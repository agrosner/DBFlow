package com.dbflow5.database

import com.dbflow5.database.migration.DefaultMigrator
import com.dbflow5.database.migration.Migrator
import com.dbflow5.delegates.databaseProperty

class JDBCOpenHelper(
    private val generatedDatabase: GeneratedDatabase,
    callback: DatabaseCallback?,
    migrator: Migrator = DefaultMigrator(JDBCMigrationFileHelper(), generatedDatabase),
    private val databaseHelperDelegate: DatabaseHelperDelegate = DatabaseHelperDelegate(
        callback,
        generatedDatabase,
        helper = DatabaseHelper(migrator, generatedDatabase),
        databaseBackup = DatabaseBackup(generatedDatabase),
    ),
) : OpenHelper, OpenHelperDelegate by databaseHelperDelegate {

    private val fileName = generatedDatabase.openHelperName?.let { name ->
        generatedDatabase.platformSettings.directory?.let { dir ->
            require(name == java.io.File(name).name) { "Database name must be a file name" }
            check(dir.isDirectory || dir.mkdirs()) { "Cannot create database directory" }
            java.io.File(dir, name).absolutePath
        } ?: name
    }

    private val connection by lazy {
        generatedDatabase.openHelperName?.let { name ->
            databaseHelperDelegate.movePrepackagedDB(checkNotNull(fileName), name)
        }
        JDBCConnection(
            name = fileName,
            version = generatedDatabase.databaseVersion,
            callback = object : JDBCConnectionCallback {
                override fun onOpen(db: JDBCConnectionWrapper) {
                    databaseHelperDelegate.onOpen(
                        JDBCDatabaseConnection(generatedDatabase, db)
                    )
                }

                override fun onCreate(db: JDBCConnectionWrapper) {
                    databaseHelperDelegate.onCreate(
                        JDBCDatabaseConnection(generatedDatabase, db)
                    )
                }

                override fun onUpgrade(
                    db: JDBCConnectionWrapper,
                    oldVersion: Int,
                    newVersion: Int
                ) {
                    databaseHelperDelegate.onUpgrade(
                        JDBCDatabaseConnection(generatedDatabase, db),
                        oldVersion, newVersion
                    )
                }

                override fun onDowngrade(
                    db: JDBCConnectionWrapper,
                    oldVersion: Int,
                    newVersion: Int
                ) {
                    databaseHelperDelegate.onDowngrade(
                        JDBCDatabaseConnection(generatedDatabase, db),
                        oldVersion, newVersion,
                    )
                }

                override fun onConfigure(db: JDBCConnectionWrapper) {
                    databaseHelperDelegate.onConfigure(
                        JDBCDatabaseConnection(generatedDatabase, db)
                    )
                }
            }
        )
    }

    override val database: JDBCDatabaseConnection by databaseProperty {
        JDBCDatabaseConnection(generatedDatabase, connection.writableDatabase)
    }

    override fun setWriteAheadLoggingEnabled(
        enabled: Boolean,
        connection: DatabaseConnection
    ) {
        connection.compileStatement(
            if (enabled) "PRAGMA journal_mode=WAL" else "PRAGMA journal_mode=TRUNCATE"
        ).let { statement ->
            try {
                statement.simpleQueryForString()
            } finally {
                statement.close()
            }
        }
    }

    override fun setDatabaseListener(callback: DatabaseCallback?) {
        databaseHelperDelegate.setDatabaseHelperListener(callback)
    }

    override fun close() {
        connection.close()
    }

    override fun delete() {
        connection.delete()
    }

    override val isOpen: Boolean
        get() = connection.isOpen
}

actual fun OpenHelper(db: GeneratedDatabase, callback: DatabaseCallback?): OpenHelper =
    JDBCOpenHelper(db, callback)
