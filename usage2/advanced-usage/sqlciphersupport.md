# SQLCipher

Android only (API 23+). Add the SQLCipher artifact and swap the open helper. DBFlow uses the maintained `net.zetetic:sqlcipher-android` library. The DBFlow helper API is unchanged; if you previously imported SQLCipher classes directly, migrate imports from `net.sqlcipher.database` to `net.zetetic.database.sqlcipher`. Test opening existing encrypted databases with their current passphrases before rolling out the upgrade.

```toml
dbflow-sqlcipher = { module = "io.github.agrosner.dbflow5:sqlcipher", version.ref = "dbflow" }
```

```kotlin
commonMain.dependencies {
    implementation(libs.dbflow.lib)
}
androidMain.dependencies {
    implementation(libs.dbflow.sqlcipher)
}
```

```kotlin
val db = createDB<CipherDatabase>(context) {
    copy(
        name = "Secure",
        openHelperCreator = SQLCipherOpenHelper.createHelperCreator(context, secret = "your-secret"),
    )
}
```

Use the generated database the same as a normal one.

R8:

```
-keep class net.zetetic.database.** { *; }
-dontwarn net.zetetic.database.**
```
