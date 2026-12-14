package org.grakovne.adsb.persistence.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A flight the user watches: kept across restarts and never pruned. */
@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
  @PrimaryKey val icao: String,
  val callsign: String? = null,
  val addedAtWallMs: Long = 0,
)
