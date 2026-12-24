package com.dbflow5.database.migration

// SQLite terminates a trigger with "; END ;". A CASE ... END expression
// inside its body does not start immediately after a statement separator.
internal fun executeSqlScript(sql: String, execute: (String) -> Unit) {
    var start = 0
    var i = 0
    var hasSql = false
    var prefix = true
    var create = false
    var trigger = false
    var afterSeparator = false
    var triggerEnd = false

    fun token(word: String) {
        hasSql = true
        triggerEnd = afterSeparator && word == "END"
        afterSeparator = false
        if (prefix) {
            when {
                !create && word == "CREATE" -> create = true
                create && (word == "TEMP" || word == "TEMPORARY") -> Unit
                else -> {
                    trigger = create && word == "TRIGGER"
                    prefix = false
                }
            }
        }
    }

    fun flush(end: Int) {
        if (hasSql) execute(sql.substring(start, end).trim())
        start = end + 1
        hasSql = false
        create = false
        prefix = true
        trigger = false
        triggerEnd = false
        afterSeparator = false
    }

    while (i < sql.length) {
        val ch = sql[i++]
        when {
            ch.isWhitespace() || ch == '\uFEFF' -> Unit
            ch == '-' && sql.getOrNull(i) == '-' ->
                i = sql.indexOf('\n', i).takeIf { it >= 0 } ?: sql.length
            ch == '/' && sql.getOrNull(i) == '*' -> {
                val end = sql.indexOf("*/", i + 1)
                require(end >= 0) { "Unterminated SQL comment" }
                i = end + 2
            }
            ch == ';' -> if (trigger && !triggerEnd) afterSeparator = true else flush(i - 1)
            ch == '\'' || ch == '"' || ch == '`' || ch == '[' -> {
                token("")
                val close = if (ch == '[') ']' else ch
                while (true) {
                    val end = sql.indexOf(close, i)
                    require(end >= 0) { "Unterminated quoted SQL token" }
                    i = end + 1
                    if (ch == '[' || sql.getOrNull(i) != close) break
                    i++
                }
            }
            ch.isLetter() -> {
                val from = i - 1
                while (i < sql.length && (sql[i].isLetterOrDigit() || sql[i] == '_')) i++
                token(sql.substring(from, i).uppercase())
            }
            else -> token("")
        }
    }
    require(!trigger || triggerEnd) { "Incomplete SQL trigger" }
    flush(sql.length)
}

internal fun migrationIndex(contents: String): List<String> =
    contents.lineSequence().filter { it.isNotBlank() }.map { name ->
        require(name.matches(Regex("[0-9]+[.]sql"))) { "Invalid migration index entry" }
        name
    }.distinct().toList()
