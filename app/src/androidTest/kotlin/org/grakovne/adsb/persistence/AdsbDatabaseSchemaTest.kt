package org.grakovne.adsb.persistence

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The exported Room schema must stay loadable by Room's own migration tooling —
 * this is what catches a schema change that forgot its migration. The schemas live
 * in `app/schemas` and are bundled into the androidTest APK as assets.
 */
@RunWith(AndroidJUnit4::class)
class AdsbDatabaseSchemaTest {
  @get:Rule
  val helper =
    MigrationTestHelper(
      InstrumentationRegistry.getInstrumentation(),
      AdsbDatabase::class.java.canonicalName,
      FrameworkSQLiteOpenHelperFactory(),
    )

  @Test
  fun version1SchemaCreatesEveryTable() {
    helper
      .createDatabase(TEST_DB, 1)
      .use { db ->
        val tables =
          db
            .query("SELECT name FROM sqlite_master WHERE type = 'table'")
            .use { cursor ->
              buildList {
                while (cursor.moveToNext()) add(cursor.getString(0))
              }
            }
        assertEquals(
          setOf("aircraft", "frames", "positions", "subscriptions", "android_metadata", "room_master_table"),
          tables.toSet(),
        )
      }
  }

  private companion object {
    const val TEST_DB = "test-db"
  }
}
