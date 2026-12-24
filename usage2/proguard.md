# R8 and ProGuard

The compiler plugin rewrites `createDB` to call the generated database factory
directly. This path does not use reflective discovery of a `DatabaseHolderFactory`.

Test a minified Android build by opening a database, saving a row and reading
it back. If you use [SQLCipher](advanced-usage/sqlciphersupport.md), include an
encrypted database in that test. Check the rules packaged with your SQLCipher
version before adding app-specific keep rules.
