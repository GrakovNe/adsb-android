package org.grakovne.adsb.persistence

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The exported Room schemas must stay loadable and migratable: this is what
 * catches a schema change that forgot its migration. The schemas live in
 * `app/schemas` and are bundled into the androidTest APK as assets.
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
      .createDatabase("$TEST_DB-v1", 1)
      .use { db ->
        val tables = tableNames(db)
        assertEquals(
          setOf(
            "aircraft",
            "frames",
            "positions",
            "subscriptions",
            "android_metadata",
            "room_master_table",
            // frames uses an autoGenerate primary key, so SQLite adds its sequence table.
            "sqlite_sequence",
          ),
          tables,
        )
      }
  }

  @Test
  fun version2SchemaAddsTheBootColumn() {
    helper
      .createDatabase("$TEST_DB-v2", 2)
      .use { db ->
        val columns =
          buildList {
            db.query("PRAGMA table_info(aircraft)").use { cursor ->
              while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
          }
        assertEquals(true, columns.contains("boot"))
      }
  }

  @Test
  fun migration1To2PreservesRowsAndUnlocksTheBootColumn() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val name = "$TEST_DB-migrate"
    context.deleteDatabase(name)

    // A v1 database as an older build would have left behind.
    val db = helper.createDatabase(name, 1)
    db.execSQL(
      "INSERT INTO aircraft (icao, callsign, firstSeenMs, lastSeenMs, lastSeenWallMs, frameCount, uniqueWords) " +
        "VALUES ('ABC123', 'RYR9JW', 1, 2, 0, 5, 5)",
    )
    db.close()

    // The production database builder applies MIGRATION_1_2 on open.
    val room =
      Room
        .databaseBuilder(context, AdsbDatabase::class.java, name)
        .addMigrations(AdsbDatabase.MIGRATION_1_2)
        .build()
    room.openHelper.writableDatabase

    val migratedBoot =
      runBlocking {
        val row = room.aircraftDao().get("ABC123")
        assertNotNull(row)
        assertEquals("RYR9JW", row!!.callsign)
        assertNull(row.boot) // old rows simply have no boot

        room.aircraftDao().upsert(row.copy(boot = "e259ca91"))
        room.aircraftDao().get("ABC123")!!.boot
      }
    assertEquals("e259ca91", migratedBoot)

    room.close()
    context.deleteDatabase(name)
  }

  private fun tableNames(db: androidx.sqlite.db.SupportSQLiteDatabase): Set<String> {
    val out = mutableSetOf<String>()
    db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
      while (cursor.moveToNext()) out.add(cursor.getString(0))
    }
    return out
  }

  private companion object {
    const val TEST_DB = "test-db"
  }
}
