package com.dbflow5.test

import java.io.File
import kotlin.test.Test

/** Export the actual generated table definition for the two browser consumers. */
class ExportWebSchemaTest {
    @Test
    fun exportSimpleModel() = DatabaseTestRule(TestDatabase_Database) {
        copy(inMemory = true)
    }.invoke {
        val file = File("build/web-schema/SimpleModel.sql")
        file.parentFile.mkdirs()
        file.writeText(modelAdapter<SimpleModel>().creationSQL.query)
    }
}
