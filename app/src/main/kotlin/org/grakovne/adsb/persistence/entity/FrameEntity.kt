package org.grakovne.adsb.persistence.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One decoded DF17 frame, exactly one row per board observation: `(boot, block)` is
 * unique, so a journal replay after reconnect can never duplicate a frame.
 */
@Entity(
  tableName = "frames",
  indices = [Index(value = ["boot", "block"], unique = true), Index("icao")],
)
data class FrameEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val icao: String,
  val boot: String,
  val block: Long,
  /** Board monotonic capture time, milliseconds since receiver boot. */
  val capturedMs: Long,
  /** Phone-clock estimate of the capture moment; 0 when the board clock was never anchored. */
  val wallMs: Long = 0,
  val typeCode: Long,
  /** The 28-hex DF17 word as the receiver decoded it. */
  val word: String,
  val summary: String,
  val altitudeFt: Long? = null,
  val gsKt: Long? = null,
  val vsFpm: Long? = null,
)
