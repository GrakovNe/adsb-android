package org.grakovne.adsb.persistence.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One aircraft, merged from every frame the receiver ever sent. This table is the
 * traffic list and the map's source; trails live in [FrameEntity] and [PositionEntity].
 *
 * Timestamps: `*Ms` fields are the board's monotonic capture clock (the only clock
 * the receiver has); `*WallMs` fields are estimates anchored to the phone clock and
 * exist only for human-readable history.
 */
@Entity(tableName = "aircraft")
data class AircraftEntity(
  @PrimaryKey val icao: String,
  val callsign: String? = null,
  val firstSeenMs: Long = 0,
  val lastSeenMs: Long = 0,
  val lastSeenWallMs: Long = 0,
  val frameCount: Int = 0,
  val uniqueWords: Int = 0,
  val altitudeFt: Long? = null,
  val headingDeg: Double? = null,
  val airspeedKt: Long? = null,
  val speedType: String? = null,
  val vsFpm: Long? = null,
  val vsSource: String? = null,
  val gsKt: Long? = null,
  val trackDeg: Double? = null,
  val squawk: String? = null,
  val emergency: Long? = null,
  val apAltitudeFt: Long? = null,
  val qnhMbar: Double? = null,
  val apHeadingDeg: Double? = null,
  /** The receiver boot that produced the newest frame; null for legacy rows. */
  val boot: String? = null,
  val lat: Double? = null,
  val lon: Double? = null,
  val posCapturedMs: Long? = null,
)
