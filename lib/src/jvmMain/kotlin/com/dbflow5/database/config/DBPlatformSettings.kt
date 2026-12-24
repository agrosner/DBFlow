package com.dbflow5.database.config

import com.dbflow5.database.DBFlowDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.File

actual data class DBPlatformSettings @JvmOverloads constructor(
    /**
     * Used for ability to use Write Ahead Logging
     *
     * What should we consider here?
     */
    actual val isLowRamDevice: Boolean = false,
    actual val transactionCoroutineDispatcher: CoroutineDispatcher =
        Dispatchers.IO.limitedParallelism(1),
    actual val callbackDispatcher: CoroutineDispatcher = Dispatchers.Default,
    val directory: File? = null,
)

/**
 * Creates new [DBFlowDatabase] with settings.
 */
fun <DB : DBFlowDatabase<DB>> DBCreator<DB>.create(
    dbSettings: DBSettings.() -> DBSettings
) = create(DBPlatformSettings(), dbSettings)
