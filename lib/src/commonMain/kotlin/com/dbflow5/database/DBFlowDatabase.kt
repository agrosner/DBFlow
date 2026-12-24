package com.dbflow5.database

import com.dbflow5.adapter.DBRepresentable
import com.dbflow5.adapter.ModelAdapter
import com.dbflow5.adapter.QueryRepresentable
import com.dbflow5.adapter.ViewAdapter
import com.dbflow5.annotation.Database
import com.dbflow5.annotation.opts.DelicateDBFlowApi
import com.dbflow5.annotation.opts.InternalDBFlowApi
import com.dbflow5.config.FlowLog
import com.dbflow5.config.JournalMode
import com.dbflow5.database.config.DBPlatformSettings
import com.dbflow5.database.config.DBSettings
import com.dbflow5.database.migration.Migration
import com.dbflow5.database.scope.ReadableDatabaseScope
import com.dbflow5.database.scope.WritableDatabaseScope
import com.dbflow5.mpp.Closeable
import com.dbflow5.observing.TableObserver
import com.dbflow5.observing.notifications.ModelNotifier
import com.dbflow5.query.CountResultFactory
import com.dbflow5.query.ExecutableQuery
import com.dbflow5.query.SelectResult
import com.dbflow5.transaction.CallbackDispatcher
import com.dbflow5.transaction.SuspendableTransaction
import com.dbflow5.transaction.Transaction
import com.dbflow5.transaction.TransactionDispatcher
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.atomicfu.locks.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlin.reflect.KClass

interface GeneratedDatabase : DatabaseConnection, Closeable {
    override val generatedDatabase: GeneratedDatabase
        get() = this

    val platformSettings: DBPlatformSettings

    @InternalDBFlowApi
    val transactionDispatcher: TransactionDispatcher

    @InternalDBFlowApi
    val callbackDispatcher: CallbackDispatcher

    @InternalDBFlowApi
    val threadLocalTransaction: ThreadLocalTransaction

    @InternalDBFlowApi
    val modelNotifier: ModelNotifier

    @InternalDBFlowApi
    val enqueueScope: CoroutineScope

    val writableScope: WritableDatabaseScope<GeneratedDatabase>

    val readableScope: ReadableDatabaseScope<GeneratedDatabase>

    @InternalDBFlowApi
    val isInMemory: Boolean

    val databaseFileName: String

    /**
     * If null is returned, the DB is assumed in memory.
     */
    val openHelperName: String?
        get() = databaseFileName.takeIf { !isInMemory }

    val databaseName: String

    /**
     * The current database version expected.
     */
    val databaseVersion: Int

    val writableDatabase: DatabaseConnection

    @InternalDBFlowApi
    val tableObserver: TableObserver<*>

    /**
     * True if the [Database.foreignKeyConstraintsEnforced] annotation is true.
     */
    @InternalDBFlowApi
    val isForeignKeysSupported: Boolean

    @InternalDBFlowApi
    val throwExceptionsOnCreate: Boolean

    @InternalDBFlowApi
    val tables: List<KClass<*>>

    @InternalDBFlowApi
    val views: List<KClass<*>>

    @InternalDBFlowApi
    val queries: List<KClass<*>>

    @InternalDBFlowApi
    val migrations: Map<Int, List<Migration>>

    override fun close()

    fun destroy()
}

/**
 * Description: The main interface that all Database implementations extend from. Use this to
 * pass in for operations and [Transaction].
 */
abstract class DBFlowDatabase<DB : DBFlowDatabase<DB>> : GeneratedDatabase,
    WritableDatabaseScope<DB> {

    /**
     * Created by code generation. Do not implement this directly.
     */
    @InternalDBFlowApi
    abstract val settings: DBSettings

    private var scopedAdapters: Map<KClass<*>, QueryRepresentable<*>> = emptyMap()

    @InternalDBFlowApi
    protected fun installAdapters(vararg adapters: QueryRepresentable<*>) {
        scopedAdapters = adapters.associateBy { it.type }
    }

    @InternalDBFlowApi
    private val modelAdapters: List<ModelAdapter<*>> by lazy {
        tables.map { scopedAdapters[it] as? ModelAdapter<*> ?: DatabaseObjectLookup.getModelAdapter(it) }
    }

    @InternalDBFlowApi
    private val viewAdapters: List<ViewAdapter<*>> by lazy {
        views.map { scopedAdapters[it] as? ViewAdapter<*> ?: DatabaseObjectLookup.getViewAdapter(it) }
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> viewAdapter(type: KClass<T>): ViewAdapter<T> =
        (scopedAdapters[type] ?: viewAdapters.firstOrNull { it.type == type }) as? ViewAdapter<T>
            ?: throw IllegalArgumentException("View is not registered on $databaseName")

    /** Only tables declared on this database participate in lookup. */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> modelAdapter(type: KClass<T>): ModelAdapter<T> =
        (scopedAdapters[type] ?: modelAdapters.firstOrNull { it.type == type }) as? ModelAdapter<T>
            ?: throw IllegalArgumentException("Table is not registered on $databaseName")

    inline fun <reified T : Any> modelAdapter(): ModelAdapter<T> = modelAdapter(T::class)

    private val migrationMap = hashMapOf<Int, MutableList<Migration>>()

    /**
     * Allows for the app to listen for database changes.
     */
    private val callback: DatabaseCallback?
        get() = settings.databaseCallback

    override val platformSettings: DBPlatformSettings
        get() = settings.platformSettings

    override val db: DB
        get() = this as DB

    /**
     * Used when resetting the DB
     */
    private var isResetting = false

    /**
     * Coroutine dispatcher, TODO: move to constructor / config.
     */
    override val transactionDispatcher: TransactionDispatcher by lazy {
        settings.transactionDispatcherFactory.create()
    }

    @InternalDBFlowApi
    override val callbackDispatcher: CallbackDispatcher by lazy {
        settings.callbackDispatcherFactory.create()
    }

    @InternalDBFlowApi
    override val threadLocalTransaction: ThreadLocalTransaction = ThreadLocalTransaction()

    private var activeScope: CoroutineScope? = null
    override val enqueueScope: CoroutineScope
        get() = closeLock.withLock {
            activeScope ?: CoroutineScope(transactionDispatcher.dispatcher).also { activeScope = it }
        }

    override val migrations: Map<Int, List<Migration>>
        get() = migrationMap

    override val writableScope: WritableDatabaseScope<GeneratedDatabase> by lazy {
        WritableDatabaseScope(
            this
        )
    }
    override val readableScope: ReadableDatabaseScope<GeneratedDatabase> by lazy {
        ReadableDatabaseScope(this)
    }

    val closeLock = reentrantLock()

    override val isOpen: Boolean
        get() = openHelper.isOpen

    val openHelper: OpenHelper by lazy {
        settings.openHelperCreator.createHelper(this, internalCallback)
    }

    private fun onOpenWithConfig(settings: DBSettings, helper: OpenHelper, db: DatabaseConnection) {
        val journal = settings.journalMode.adjustIfAutomatic(settings.platformSettings)
        helper.setWriteAheadLoggingEnabled(journal == JournalMode.WriteAheadLogging, db)
    }

    override val writableDatabase: DatabaseConnection
        get() = openHelper.database

    /**
     * @return The name of this database as defined in [Database]
     */
    override val databaseName: String
        get() = settings.name

    /**
     * @return The file name that this database points to
     */
    override val databaseFileName: String
        get() = databaseName + databaseExtensionName

    /**
     * @return the extension for the file name.
     */
    val databaseExtensionName: String
        get() = settings.databaseExtensionName

    /**
     * @return True if the database will reside in memory.
     */
    override val isInMemory: Boolean
        get() = settings.inMemory

    override val throwExceptionsOnCreate: Boolean
        get() = settings.throwExceptionsOnCreate

    /**
     * @return True if the database is ok. If backups are enabled, we restore from backup and will
     * override the return value if it replaces the main DB.
     */
    val isDatabaseIntegrityOk: Boolean
        get() = openHelper.isDatabaseIntegrityOk

    /**
     * Returns the associated table observer that tracks changes to tables during transactions on
     * the DB.
     */
    override val tableObserver: TableObserver<*> by lazy {
        // observe all tables
        TableObserver(this as DB, adapters = modelAdapters.toMutableList<DBRepresentable<*>>()
            .apply { addAll(viewAdapters) })
    }

    protected fun addMigration(version: Int, migration: Migration) {
        val list = migrationMap.getOrPut(version) { arrayListOf() }
        list += migration
    }

    override val modelNotifier: ModelNotifier by lazy {
        settings.modelNotifierFactory.create()
    }

    /**
     * Deletes the underlying database and destroys it.
     */
    override fun destroy() {
        if (!isResetting) {
            isResetting = true
            try {
                close()
                openHelper.delete()
            } finally {
                isResetting = false
            }
        }
    }

    /**
     * Closes the DB and stops the [TransactionDispatcher]
     */
    override fun close() {
        closeLock.withLock {
            activeScope?.cancel()
            activeScope = null
            if (openHelper.isOpen) tableObserver.reset()
            openHelper.close()
        }
    }

    /** Prefer [createBackup] when the caller needs to observe completion or errors. */
    fun backupDatabase() {
        enqueueScope.launch { createBackup() }
    }

    /** SQLite snapshots include committed changes still in the WAL. */
    suspend fun createBackup() = kotlinx.coroutines.withContext(transactionDispatcher.dispatcher) {
        closeLock.withLock { check(!isInTransaction) { "Cannot back up during a transaction" } }
        openHelper.backupDB()
    }

    /** Close every connection first. A missing backup returns false. */
    fun restoreBackup(): Boolean = closeLock.withLock {
        check(!isOpen) { "Close the database before restoring" }
        val delegate = openHelper.delegate ?: throw UnsupportedOperationException("Restore unavailable")
        delegate.restoreBackUp()
    }

    override val version: Int
        get() = writableDatabase.version

    override fun execute(query: String) = writableDatabase.execute(query)

    override suspend fun <R> executeTransaction(dbFn: suspend DatabaseConnection.() -> R): R {
        tableObserver.syncTriggers(writableDatabase)
        return writableDatabase.executeTransaction {
            dbFn().also { coroutineContext.ensureActive() }
        }.also {
            if (!isInTransaction) {
                FlowLog.log(FlowLog.Level.D, "Enqueing update check")
                tableObserver.enqueueTableUpdateCheck()
            } else {
                FlowLog.log(
                    FlowLog.Level.D,
                    "Not enqueing update check since already in transaction"
                )
            }
        }
    }

    override fun compileStatement(rawQuery: String): DatabaseStatement =
        writableDatabase.compileStatement(rawQuery)

    override fun rawQuery(query: String): FlowCursor =
        writableDatabase.rawQuery(query)

    override val isInTransaction: Boolean
        get() = writableDatabase.isInTransaction

    override suspend fun <Table : Any> ExecutableQuery<SelectResult<Table>>.singleOrNull(): Table? =
        writableScope.run { singleOrNull() }

    override suspend fun <Table : Any> ExecutableQuery<SelectResult<Table>>.single(): Table =
        writableScope.run { single() }


    override suspend fun <Table : Any> ExecutableQuery<SelectResult<Table>>.list(): List<Table> =
        writableScope.run { list() }


    override suspend fun <Table : Any, OtherTable : Any>
        ExecutableQuery<SelectResult<Table>>.singleOrNull(
        adapter: QueryRepresentable<OtherTable>
    ): OtherTable? =
        writableScope.run { singleOrNull(adapter) }

    override suspend fun <Table : Any, OtherTable : Any>
        ExecutableQuery<SelectResult<Table>>.single(
        adapter: QueryRepresentable<OtherTable>
    ): OtherTable =
        writableScope.run { single(adapter) }

    override suspend fun <Table : Any, OtherTable : Any>
        ExecutableQuery<SelectResult<Table>>.list(
        adapter: QueryRepresentable<OtherTable>
    ): List<OtherTable> =
        writableScope.run { list(adapter) }

    @DelicateDBFlowApi
    override suspend fun <Table : Any> ExecutableQuery<SelectResult<Table>>.cursor(): FlowCursor =
        writableScope.run { cursor() }

    override suspend fun ExecutableQuery<CountResultFactory.Count>.hasData(): Boolean =
        writableScope.run { hasData() }

    override suspend fun <Table : Any> ModelAdapter<Table>.exists(model: Table): Boolean =
        writableScope.run { exists(model) }

    override suspend fun <Result> ExecutableQuery<Result>.execute(): Result =
        writableScope.run { execute() }

    override suspend fun <T : Any> ModelAdapter<T>.save(model: T): T =
        writableScope.run { save(model) }

    override suspend fun <T : Any> ModelAdapter<T>.saveAll(models: Collection<T>): Collection<T> =
        writableScope.run { saveAll(models) }

    override suspend fun <T : Any> ModelAdapter<T>.insert(model: T): T =
        writableScope.run { insert(model) }

    override suspend fun <T : Any> ModelAdapter<T>.insertAll(models: Collection<T>): Collection<T> =
        writableScope.run { insertAll(models) }

    override suspend fun <T : Any> ModelAdapter<T>.update(model: T): T =
        writableScope.run { update(model) }

    override suspend fun <T : Any> ModelAdapter<T>.updateAll(models: Collection<T>): Collection<T> =
        writableScope.run { updateAll(models) }

    override suspend fun <T : Any> ModelAdapter<T>.delete(model: T): T =
        writableScope.run { delete(model) }

    override suspend fun <T : Any> ModelAdapter<T>.deleteAll(models: Collection<T>): Collection<T> =
        writableScope.run { deleteAll(models) }

    private val internalCallback: DatabaseCallback = object : DatabaseCallback {
        override fun onOpen(db: DatabaseConnection) {
            onOpenWithConfig(settings, openHelper, db)
            tableObserver.construct(db)
            callback?.onOpen(db)
        }

        override fun onCreate(db: DatabaseConnection) {
            callback?.onCreate(db)
        }

        override fun onUpgrade(db: DatabaseConnection, oldVersion: Int, newVersion: Int) {
            callback?.onUpgrade(db, oldVersion, newVersion)
        }

        override fun onDowngrade(
            db: DatabaseConnection,
            oldVersion: Int,
            newVersion: Int
        ) {
            callback?.onDowngrade(db, oldVersion, newVersion)
        }

        override fun onConfigure(db: DatabaseConnection) {
            callback?.onConfigure(db)
        }
    }
}

fun <DB : GeneratedDatabase, R : Any?> DB.beginTransactionAsync(transaction: SuspendableTransaction<DB, R>):
    Transaction.Builder<DB, R> =
    Transaction.Builder(transaction, this)

/**
 * Runs the transaction within the [TransactionDispatcher]
 */
suspend fun <DB : GeneratedDatabase, R> DB.executeTransactionOnDispatcher(transaction: SuspendableTransaction<DB, R>): R =
    transactionDispatcher.executeTransaction(this, transaction)

/**
 * Enqueues the transaction without waiting for the result.
 */
fun <DB : GeneratedDatabase, R> DB.enqueueTransaction(transaction: SuspendableTransaction<DB, R>): Job {
    return enqueueScope.launch {
        executeTransactionOnDispatcher(transaction)
    }
}

@Suppress("unchecked_cast")
internal suspend fun <DB : GeneratedDatabase, R> WritableDatabaseScope<DB>.executeTransactionForResult(
    transaction: SuspendableTransaction<DB, R>
): R {
    // if we use transaction, let the class define if we want DB transaction.
    return if (transaction is Transaction<*, *>) {
        transaction.run { this@executeTransactionForResult.execute() } as R
    } else {
        db.executeTransaction {
            transaction.run { this@executeTransactionForResult.execute() }
        }
    }
}

/**
 * Runs the [fn] block within the [WritableDatabaseScope] asynchronously using coroutines.
 * Enables DB writing which may block until ability to write.
 */
suspend inline fun <reified DB : GeneratedDatabase, R> DB.writableTransaction(
    crossinline fn: suspend DB.() -> R
): R = executeTransactionOnDispatcher { fn() }

/**
 * Runs the [fn] block within the [ReadableDatabaseScope] asynchronously using coroutines.
 * Only allows readable operations such as queries.
 */
suspend inline fun <reified DB : GeneratedDatabase, R> DB.readableTransaction(
    crossinline fn: suspend ReadableDatabaseScope<DB>.() -> R
): R = executeTransactionOnDispatcher { fn() }

/** Run a read using the same typed database receiver as [write]. */
suspend fun <DB : DBFlowDatabase<DB>, R> DB.read(
    block: suspend ReadableDatabaseScope<DB>.() -> R
): R = executeTransactionOnDispatcher { block(ReadableDatabaseScope(this@read)) }

suspend fun <DB : DBFlowDatabase<DB>, R> DB.write(
    block: suspend WritableDatabaseScope<DB>.() -> R
): R = executeTransactionOnDispatcher { block(this) }
