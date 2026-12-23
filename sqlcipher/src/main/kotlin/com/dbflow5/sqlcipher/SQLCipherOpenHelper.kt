package com.dbflow5.sqlcipher

import android.content.Context
import com.dbflow5.database.AndroidMigrationFileHelper
import com.dbflow5.database.DatabaseBackup
import com.dbflow5.database.DatabaseCallback
import com.dbflow5.database.DatabaseConnection
import com.dbflow5.database.DatabaseHelper
import com.dbflow5.database.DatabaseHelperDelegate
import com.dbflow5.database.GeneratedDatabase
import com.dbflow5.database.OpenHelper
import com.dbflow5.database.OpenHelperCreator
import com.dbflow5.database.OpenHelperDelegate
import com.dbflow5.database.config.DBSettings
import com.dbflow5.database.migration.DefaultMigrator
import com.dbflow5.database.migration.Migrator
import com.dbflow5.delegates.databaseProperty
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper

/**
 * Description: The replacement [OpenHelper] for SQLCipher. Specify a subclass of this is [DBSettings]
 * of your database to get it to work with specifying the secret you use for the databaseForTable.
 */
class SQLCipherOpenHelper(
    private val context: Context,
    private val generatedDatabase: GeneratedDatabase,
    /**
     * @return The SQLCipher secret for opening this database.
     */
    secret: String,
    callback: DatabaseCallback?,
    migrator: Migrator = DefaultMigrator(AndroidMigrationFileHelper(context), generatedDatabase),
    override val delegate: DatabaseHelperDelegate =
        DatabaseHelperDelegate(
            callback, generatedDatabase,
            helper = DatabaseHelper(migrator, generatedDatabase),
            databaseBackup = DatabaseBackup(context, generatedDatabase)
        ),
) : SQLiteOpenHelper(
    context,
    generatedDatabase.openHelperName,
    secret,
    null,
    generatedDatabase.databaseVersion,
    0,
    null,
    null,
    false,
), OpenHelper, OpenHelperDelegate by delegate {

    private val _databaseName = generatedDatabase.databaseFileName

    override val isDatabaseIntegrityOk: Boolean
        get() = delegate.isDatabaseIntegrityOk

    private var openedDatabase: SQLCipherDatabaseConnection? = null

    override val database: SQLCipherDatabaseConnection by databaseProperty {
        SQLCipherDatabaseConnection.from(writableDatabase as SQLiteDatabase, generatedDatabase)
            .also { openedDatabase = it }
    }

    /**
     * Reading [database] reopens a closed database, so ask the last opened
     * connection instead.
     */
    override val isOpen: Boolean
        get() = openedDatabase?.isOpen ?: false

    override fun setWriteAheadLoggingEnabled(enabled: Boolean, connection: DatabaseConnection) {
        setWriteAheadLoggingEnabled(enabled)
    }

    override suspend fun performRestoreFromBackup() {
        delegate.performRestoreFromBackup()
    }

    override suspend fun backupDB() {
        delegate.backupDB()
    }

    /**
     * Set a listener to listen for specific DB events and perform an action before we execute this classes
     * specific methods.
     *
     * @param callback
     */
    override fun setDatabaseListener(callback: DatabaseCallback?) {
        delegate.setDatabaseHelperListener(callback)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        delegate.onConfigure(SQLCipherDatabaseConnection.from(db, generatedDatabase))
    }

    override fun onCreate(db: SQLiteDatabase) {
        delegate.onCreate(SQLCipherDatabaseConnection.from(db, generatedDatabase))
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        delegate.onUpgrade(
            SQLCipherDatabaseConnection.from(db, generatedDatabase),
            oldVersion,
            newVersion
        )
    }

    override fun onOpen(db: SQLiteDatabase) {
        delegate.onOpen(SQLCipherDatabaseConnection.from(db, generatedDatabase))
    }

    override fun close() {
        super.close()
    }

    override fun delete() {
        context.deleteDatabase(_databaseName)
    }

    companion object {
        init {
            System.loadLibrary("sqlcipher")
        }

        /**
         * Provides a handy interface for [OpenHelperCreator] usage.
         */
        @JvmStatic
        fun createHelperCreator(context: Context, secret: String): OpenHelperCreator =
            OpenHelperCreator { db, callback ->
                SQLCipherOpenHelper(context, db, callback = callback, secret = secret)
            }
    }

}
