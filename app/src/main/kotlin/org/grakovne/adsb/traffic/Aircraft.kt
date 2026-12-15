package org.grakovne.adsb.traffic

import kotlinx.coroutines.flow.StateFlow
import org.grakovne.adsb.channel.receiver.SxLogRecord

data class LatLon(
  val lat: Double,
  val lon: Double,
  val capturedAtMs: Long,
)

data class AltPoint(
  val capturedAtMs: Long,
  val ft: Long,
  val typeCode: Long,
)

/** One row of the per-aircraft frame table. */
data class FrameView(
  val capturedAtMs: Long,
  val typeCode: Long,
  val summary: String,
  val word: String,
)

/** Everything the app knows about one ICAO address, merged from all frames seen. */
data class Aircraft(
  val icao: String,
  val callsign: String? = null,
  val firstSeenMs: Long = 0,
  val lastSeenMs: Long = 0,
  val frameCount: Int = 0,
  val uniqueWords: Int = 0,
  val altitudes: List<AltPoint> = emptyList(),
  val heading: Double? = null,
  val airspeed: Long? = null,
  val speedType: String? = null,
  val verticalSpeed: Long? = null,
  val vsSource: String? = null,
  val groundSpeed: Long? = null,
  val track: Double? = null,
  val squawk: String? = null,
  val emergency: Long? = null,
  val apAltitude: Long? = null,
  val qnh: Double? = null,
  val apHeading: Double? = null,
  val position: LatLon? = null,
  val tcCounts: Map<Long, Int> = emptyMap(),
  val recentFrames: List<FrameView> = emptyList(),
  /** True when the user watches this flight; merged in from the subscription table. */
  val watched: Boolean = false,
  /** Phone-clock estimate of [lastSeenMs]; 0 until the board clock is anchored. */
  val lastSeenWallMs: Long = 0,
  /** The receiver boot this aircraft's newest frame came from; null when unknown. */
  val boot: String? = null,
  /**
   * True when the newest frame is from an older receiver boot and no wall-clock
   * estimate survived: ages would lie (the board clock restarted), so the UI says
   * "previous session" instead.
   */
  val sessionStale: Boolean = false,
) {
  val altitudeRange: Pair<Long, Long>?
    get() = altitudes.map { it.ft }.let { if (it.isEmpty()) null else it.min() to it.max() }

  /** Altitude trend from the last two altitude points: +1 climb, -1 descent. */
  val altitudeTrend: Int
    get() =
      if (altitudes.size < 2) {
        0
      } else {
        val a = altitudes.last().ft
        val b = altitudes[altitudes.size - 2].ft
        if (a > b) {
          1
        } else if (a < b) {
          -1
        } else {
          0
        }
      }
}

data class TrafficSnapshot(
  val aircraft: List<Aircraft> = emptyList(),
  val packetRecords: Int = 0,
  val noiseRecords: Int = 0,
  val newSinceLastDump: Int = 0,
  val lastDumpAtMs: Long? = null,
  /**
   * The newest board capture time seen so far, in the board's monotonic
   * capture_ms scale. Age stamps are measured against this, never against the
   * phone wall clock: the two clocks have no shared epoch, so subtracting one
   * from the other yields nonsense like "499216 hours ago".
   */
  val boardNowMs: Long = 0,
)

/** Merges decoded journal records into per-aircraft state and publishes snapshots. */
interface TrafficStore {
  val snapshot: StateFlow<TrafficSnapshot>

  /**
   * Returns true when the record was new (not seen in an earlier dump).
   * [freshEpoch] false marks a record from a different receiver boot: its
   * monotonic stamps belong to an unrelated epoch and must not redefine the
   * aircraft's last-seen time.
   */
  fun ingest(
    record: SxLogRecord,
    raw: String,
    receivedAtMs: Long,
    freshEpoch: Boolean = true,
  ): Boolean

  /** Called when the board finishes a journal dump (SXEND), resets the "new" counter. */
  fun noteDumpEnd()

  /**
   * Restores aircraft persisted by an earlier session, merged by ICAO: a row the
   * fold already knows about at least as recently is left untouched. [knownWords]
   * carries the distinct DF17 words per ICAO so the unique-word counters survive
   * the restart too.
   */
  fun seed(
    restored: List<Aircraft>,
    knownWords: Map<String, Set<String>> = emptyMap(),
  )

  /** Drops all folded state (the "clear traffic" action); subscriptions live elsewhere. */
  fun reset()

  fun aircraft(icao: String): Aircraft?
}
