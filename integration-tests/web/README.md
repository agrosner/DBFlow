# Browser prototype

This standalone project tests SQLite Wasm from Kotlin/JS and Kotlin/Wasm.
Both targets compile DBFlow core and the same annotated SimpleModel.
The JVM test exports its generated table definition. The browser uses that
SQL and maps rows in Kotlin. The full adapter and transaction APIs in lib
still require a synchronous driver.

Run from the repository root with JDK 21, the Android SDK and Node.js installed.

```sh
./gradlew :tests:jvmTest --tests '*ExportWebSchemaTest' --no-configuration-cache
./gradlew -p integration-tests/web jsBrowserDevelopmentWebpack wasmJsBrowserDevelopmentWebpack
cd integration-tests/web
npm install --ignore-scripts --no-save @sqlite.org/sqlite-wasm@3.55.0-build1 playwright@1.58.2
npx --no-install playwright install chromium firefox webkit
node check.mjs
```

The worker accepts one persistent owner per origin. An unavailable storage
backend or a second owner causes open to fail. Use the in-memory mode
explicitly. Bind large integer IDs as decimal text and select them with
`CAST(id AS TEXT)` to preserve precision across the JavaScript bridge.
