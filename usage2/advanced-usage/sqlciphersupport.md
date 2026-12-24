# SQLCipher

Add [the SQLCipher integration](../android.md) to the Android source set
(API 23+). Pass the database passphrase at runtime.

```kotlin
import android.content.Context
import com.dbflow5.database.createDB
import com.dbflow5.sqlcipher.SQLCipherOpenHelper

fun openEncryptedDatabase(context: Context, passphrase: String): AppDatabase {
    val app = context.applicationContext
    return createDB<AppDatabase>(app) {
        copy(
            name = "Secure",
            openHelperCreator = SQLCipherOpenHelper.createHelperCreator(app, passphrase),
        )
    }
}
```

Keep passphrases out of source files and logs. The helper loads the SQLCipher
native library. If your app uses SQLCipher APIs directly, update imports from
`net.sqlcipher.database` to `net.zetetic.database.sqlcipher` and test an
existing encrypted database before shipping.
