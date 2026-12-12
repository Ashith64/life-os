package app.lifeos.core.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DatabaseSchemaConfigTest {

    @Test
    fun databaseConstants_matchV4Contract() {
        assertEquals("life_os.db", LifeOsDatabase.DATABASE_NAME)
        assertEquals(4, LifeOsDatabase.SCHEMA_VERSION)
    }

    @Test
    fun exportedV4SchemaJson_existsAndContainsAllElevenTablesAndReminderColumns() {
        val schemaFile = File("schemas/app.lifeos.core.db.LifeOsDatabase/4.json")
        assertTrue(
            "Expected Room exported schema at ${schemaFile.absolutePath}",
            schemaFile.exists()
        )

        val content = schemaFile.readText(Charsets.UTF_8)
        assertTrue(
            "Exported v4 schema should contain sleep_nights.quality column",
            content.contains("\"columnName\": \"quality\"")
        )
        assertTrue(
            "Exported v4 schema should contain task_templates.reminder_enabled column",
            content.contains("\"columnName\": \"reminder_enabled\"")
        )
        assertTrue(
            "Exported v4 schema should contain task_templates.reminder_hour column",
            content.contains("\"columnName\": \"reminder_hour\"")
        )
        assertTrue(
            "Exported v4 schema should contain task_templates.reminder_minute column",
            content.contains("\"columnName\": \"reminder_minute\"")
        )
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
