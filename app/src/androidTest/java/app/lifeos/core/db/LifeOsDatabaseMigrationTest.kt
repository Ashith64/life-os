package app.lifeos.core.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

    private companion object {
        const val TEST_DB = "life_os_migration_test.db"
    }
}
