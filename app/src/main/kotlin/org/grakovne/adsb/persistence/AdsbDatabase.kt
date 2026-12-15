package org.grakovne.adsb.persistence

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.grakovne.adsb.persistence.dao.AircraftDao
import org.grakovne.adsb.persistence.dao.FrameDao
import org.grakovne.adsb.persistence.dao.PositionDao
import org.grakovne.adsb.persistence.dao.SubscriptionDao
import org.grakovne.adsb.persistence.entity.AircraftEntity
import org.grakovne.adsb.persistence.entity.FrameEntity
import org.grakovne.adsb.persistence.entity.PositionEntity
import org.grakovne.adsb.persistence.entity.SubscriptionEntity

@Database(
  entities = [
    AircraftEntity::class,
    FrameEntity::class,
    PositionEntity::class,
    SubscriptionEntity::class,
  ],
  version = 2,
  exportSchema = true,
)
abstract class AdsbDatabase : RoomDatabase() {
  abstract fun aircraftDao(): AircraftDao

  abstract fun frameDao(): FrameDao

  abstract fun positionDao(): PositionDao

  abstract fun subscriptionDao(): SubscriptionDao

  companion object {
    const val NAME = "adsb.db"

    /** v2 added the per-aircraft receiver boot id; older rows simply have none. */
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE aircraft ADD COLUMN boot TEXT")
        }
      }
  }
}
