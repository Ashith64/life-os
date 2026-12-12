package app.lifeos.core.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LifeOsDatabaseMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        LifeOsDatabase::class.java
    )

    @Test
    fun createV1Database_succeeds() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            assertTrue(db.isOpen)
        }
    }

    @Test
    fun migrate1To2_createsAppMetadataTable() {
        helper.createDatabase(TEST_DB, 1).close()
        helper.runMigrationsAndValidate(
            TEST_DB,
            2,
            true,
            app.lifeos.core.di.DatabaseModule.MIGRATION_1_2
        ).use { db ->
            assertTrue(db.isOpen)
        }
    }

    @Test
    fun migrate2To3_addsSleepQualityColumn() {
        helper.createDatabase(TEST_DB, 2).use { db ->
            db.execSQL(
                """
                INSERT INTO sleep_nights (
                    night_date, bed_ts, wake_ts, source, confidence, verified, awakenings, nap, engine_version
                ) VALUES ('2026-12-12', 1765470600000, 1765499400000, 'auto', 0.85, 0, 1, 0, 1)
                """.trimIndent()
            )
        }
        helper.runMigrationsAndValidate(
            TEST_DB,
            3,
            true,
            app.lifeos.core.di.DatabaseModule.MIGRATION_2_3
        ).use { db ->
            assertTrue(db.isOpen)
            db.query("SELECT night_date, quality FROM sleep_nights WHERE night_date = '2026-12-12'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.isNull(1))
            }
        }
    }

    @Test
    fun migrate1To3_succeeds() {
        helper.createDatabase(TEST_DB, 1).close()
        helper.runMigrationsAndValidate(
            TEST_DB,
            3,
            true,
            app.lifeos.core.di.DatabaseModule.MIGRATION_1_2,
            app.lifeos.core.di.DatabaseModule.MIGRATION_2_3
        ).use { db ->
            assertTrue(db.isOpen)
        }
    }

    @Test
    fun migrate3To4_addsTaskReminderColumns() {
        helper.createDatabase(TEST_DB, 3).use { db ->
            db.execSQL(
                """
                INSERT INTO task_templates (
                    title, category, recurrence, active, sort_order, created_ts
                ) VALUES ('Evening stretch', 'Health', 'DAILY', 1, 0, 1765470600000)
                """.trimIndent()
            )
        }
        helper.runMigrationsAndValidate(
            TEST_DB,
            4,
            true,
            app.lifeos.core.di.DatabaseModule.MIGRATION_3_4
        ).use { db ->
            assertTrue(db.isOpen)
            db.query(
                "SELECT reminder_enabled, reminder_hour, reminder_minute FROM task_templates WHERE title = 'Evening stretch'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
                assertEquals(8, cursor.getInt(1))
                assertEquals(0, cursor.getInt(2))
            }
        }
    }

    @Test
    fun migrate1To4_succeeds() {
        helper.createDatabase(TEST_DB, 1).close()
        helper.runMigrationsAndValidate(
            TEST_DB,
            4,
            true,
            app.lifeos.core.di.DatabaseModule.MIGRATION_1_2,
            app.lifeos.core.di.DatabaseModule.MIGRATION_2_3,
            app.lifeos.core.di.DatabaseModule.MIGRATION_3_4
        ).use { db ->
            assertTrue(db.isOpen)
        }
    }

    private companion object {
        const val TEST_DB = "life_os_migration_test.db"
    }
}
