package org.grakovne.adsb.persistence.entity

import androidx.room.Entity

/**
 * A resolved (CPR-decoded) position, the trail the map draws. One row per capture
 * moment per aircraft; replays collide on the primary key and are ignored.
 */
@Entity(tableName = "positions", primaryKeys = ["icao", "capturedMs"])
data class PositionEntity(
  val icao: String,
  val capturedMs: Long,
  val wallMs: Long = 0,
  val lat: Double,
  val lon: Double,
)
