package com.dbflow5.database

import co.touchlab.sqliter.DatabaseConfiguration
import co.touchlab.sqliter.DatabaseFileContext
import co.touchlab.sqliter.createDatabaseManager
import co.touchlab.sqliter.deleteDatabase
import com.dbflow5.database.migration.DefaultMigrator
import com.dbflow5.database.migration.Migrator
import com.dbflow5.delegates.databaseProperty

class NativeOpenHelper(
    private val generatedDatabase: GeneratedDatabase,
    callback: DatabaseCallback?,
    migrator: Migrator = DefaultMigrator(
        NativeMigrationFileHelper(), generatedDatabase,
        useTransactions = false
    ),
    private val databaseHelperDelegate: DatabaseHelperDelegate = DatabaseHelperDelegate(
        callback,
        generatedDatabase,
        helper = DatabaseHelper(migrator, generatedDatabase),
        databaseBackup = DatabaseBackup(generatedDatabase),
    ),
) : OpenHelper, OpenHelperDelegate by databaseHelperDelegate {

    private val configuration = DatabaseConfiguration(
        name = generatedDatabase.openHelperName,
        version = generatedDatabase.databaseVersion,
        extendedConfig = DatabaseConfiguration.Extended(
            foreignKeyConstraints = generatedDatabase.isForeignKeysSupported,
        ),
        create = { connection ->
            databaseHelperDelegate.onCreate(
                NativeDatabaseConnection(generatedDatabase, connection)
            )
        },
        upgrade = { connection, oldVersion, newVersion ->
            databaseHelperDelegate.onUpgrade(
                NativeDatabaseConnection(generatedDatabase, connection), oldVersion, newVersion
            )
        },
        inMemory = generatedDatabase.isInMemory,
    )
    private val manager = createDatabaseManager(
        configuration.also {
            generatedDatabase.openHelperName?.let { name ->
                databaseHelperDelegate.movePrepackagedDB(name, name)
            }
        }
    )

    private var currentConnection: NativeDatabaseConnection? = null

    override val database by databaseProperty(
        onOpen = { db ->
            databaseHelperDelegate.onOpen(db)
        }
    ) {
        NativeDatabaseConnection(generatedDatabase, manager.createSingleThreadedConnection())
            .also { currentConnection = it }
    }

    override val isOpen: Boolean
        get() = currentConnection?.isOpen == true

    override fun setWriteAheadLoggingEnabled(enabled: Boolean, connection: DatabaseConnection) {
        if (generatedDatabase.isInMemory) return
        val statement = connection.compileStatement(
            if (enabled) "PRAGMA journal_mode=WAL" else "PRAGMA journal_mode=TRUNCATE"
        )
        try {
            statement.simpleQueryForString()
        } finally {
            statement.close()
        }
    }

    override fun setDatabaseListener(callback: DatabaseCallback?) {
        databaseHelperDelegate.setDatabaseHelperListener(callback)
    }

    override fun close() {
        val connection = currentConnection ?: return
        if (connection.isOpen) {
            connection.db.close()
        }
    }

    override fun delete() {
        DatabaseFileContext.deleteDatabase(configuration)
    }
}

actual fun OpenHelper(db: GeneratedDatabase, callback: DatabaseCallback?): OpenHelper =
    NativeOpenHelper(db, callback)
