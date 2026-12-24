package com.dbflow5.config

import com.dbflow5.database.config.DBPlatformSettings

enum class JournalMode {
    Automatic,
    Truncate,
    WriteAheadLogging;

    fun adjustIfAutomatic(settings: DBPlatformSettings): JournalMode = when (this) {
        Automatic -> if (settings.isLowRamDevice) Truncate else WriteAheadLogging
        else -> this
    }
}
