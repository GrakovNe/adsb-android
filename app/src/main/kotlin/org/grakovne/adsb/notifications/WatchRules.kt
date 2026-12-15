package org.grakovne.adsb.notifications

import org.grakovne.adsb.traffic.WatchHit

/** What the app remembers about one watched aircraft between hits. */
data class WatchState(
  val lastHitAtMs: Long,
  val lastAltitudeFt: Long?,
)

/** What the notifier should do with a hit. */
sealed interface WatchDecision {
  data object Ignore : WatchDecision

  /** First sighting after an absence (or the very first frame for a new watch). */
  data object Detected : WatchDecision

  /** The aircraft changed altitude by at least the threshold since the last notice. */
  data class AltitudeChanged(
    val fromFt: Long,
    val toFt: Long,
  ) : WatchDecision
}

/**
 * The notification rules, free of Android: a watched flight raises "detected"
 * when it appears after [ABSENCE_MS] of silence (or immediately for a brand-new
 * watch), and "altitude changed" when it moves [ALTITUDE_DELTA_FT] or more since
 * the last notice. Both can be switched off independently.
 */
object WatchRules {
  const val ABSENCE_MS = 10 * 60 * 1000L
  const val ALTITUDE_DELTA_FT = 2000L

  fun decide(
    hit: WatchHit,
    previous: WatchState?,
    masterEnabled: Boolean,
    detectionEnabled: Boolean,
    altitudeChangeEnabled: Boolean,
    nowMs: Long,
  ): WatchDecision {
    if (!masterEnabled) return WatchDecision.Ignore

    val absent = previous == null || nowMs - previous.lastHitAtMs >= ABSENCE_MS
    if (absent && detectionEnabled) return WatchDecision.Detected

    if (altitudeChangeEnabled) {
      val to = hit.altitudeFt
      val from = previous?.lastAltitudeFt
      if (to != null && from != null && kotlin.math.abs(to - from) >= ALTITUDE_DELTA_FT) {
        return WatchDecision.AltitudeChanged(from, to)
      }
    }
    return WatchDecision.Ignore
  }

  /** The state to store after processing [hit], whatever the decision was. */
  fun nextState(
    hit: WatchHit,
    previous: WatchState?,
    nowMs: Long,
  ): WatchState =
    WatchState(
      lastHitAtMs = nowMs,
      lastAltitudeFt = hit.altitudeFt ?: previous?.lastAltitudeFt,
    )
}
