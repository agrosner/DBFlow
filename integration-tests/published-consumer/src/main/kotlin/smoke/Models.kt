package smoke

import com.dbflow5.annotation.Column
import com.dbflow5.annotation.Database
import com.dbflow5.annotation.PrimaryKey
import com.dbflow5.annotation.Table
import com.dbflow5.database.DBFlowDatabase
import com.dbflow5.database.config.DBPlatformSettings
import com.dbflow5.database.createDB

@Table(database = SmokeDatabase::class)
class User(
    @PrimaryKey var id: Int = 0,
    @Column var name: String? = null,
)

@Database(version = 1, tables = [User::class])
abstract class SmokeDatabase : DBFlowDatabase<SmokeDatabase>()

fun openSmokeDatabase(platformSettings: DBPlatformSettings): SmokeDatabase = createDB<SmokeDatabase>(platformSettings) {
    copy(name = "Smoke", inMemory = true)
}
