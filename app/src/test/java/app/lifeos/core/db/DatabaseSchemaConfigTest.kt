package app.lifeos.core.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DatabaseSchemaConfigTest {

    @Test
    fun databaseConstants_matchV2Contract() {
        assertEquals("life_os.db", LifeOsDatabase.DATABASE_NAME)
        assertEquals(2, LifeOsDatabase.SCHEMA_VERSION)
    }

    @Test
    fun exportedV2SchemaJson_existsAndContainsAllElevenTables() {
        val schemaFile = File("schemas/app.lifeos.core.db.LifeOsDatabase/2.json")
        assertTrue(
            "Expected Room exported schema at ${schemaFile.absolutePath}",
            schemaFile.exists()
        )

        val content = schemaFile.readText(Charsets.UTF_8)
        val expectedTables = listOf(
            "events",
            "task_templates",
            "task_instances",
            "journal_questions",
            "journal_entries",
            "attachments",
            "sleep_nights",
            "daily_rollups",
            "sync_state",
            "pending_drive_deletes",
            "app_metadata"
        )

        expectedTables.forEach { tableName ->
            assertTrue(
                "Exported schema is missing table '$tableName'",
                content.contains("\"tableName\": \"$tableName\"")
            )
        }
    }
}
