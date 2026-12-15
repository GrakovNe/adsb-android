package org.grakovne.adsb.notifications

import org.grakovne.adsb.traffic.WatchHit
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The watched-flight notification rules, exhaustively. */
class WatchRulesTest {
  private fun hit(
    icao: String = "40621D",
    altitudeFt: Long? = 10_000L,
  ) = WatchHit(icao, "KLM1023", altitudeFt, 0, 0)

  private val now = 1_700_000_000_000L

  @Test
  fun `a brand-new watch detects on the first frame`() {
    val decision =
      WatchRules.decide(hit(), null, masterEnabled = true, detectionEnabled = true, altitudeChangeEnabled = false, nowMs = now)
    assertEquals(WatchDecision.Detected, decision)
  }

  @Test
  fun `a hit inside the absence window is not a detection`() {
    val previous = WatchState(lastHitAtMs = now - 60_000, lastAltitudeFt = 10_000L)
    val decision =
      WatchRules.decide(hit(), previous, masterEnabled = true, detectionEnabled = true, altitudeChangeEnabled = false, nowMs = now)
    assertEquals(WatchDecision.Ignore, decision)
  }

  @Test
  fun `a hit after the absence window detects again`() {
    val previous = WatchState(lastHitAtMs = now - WatchRules.ABSENCE_MS - 1, lastAltitudeFt = 10_000L)
    val decision =
      WatchRules.decide(hit(), previous, masterEnabled = true, detectionEnabled = true, altitudeChangeEnabled = false, nowMs = now)
    assertEquals(WatchDecision.Detected, decision)
  }

  @Test
  fun `detection off suppresses the re-detection but altitude still fires`() {
    val previous = WatchState(lastHitAtMs = now - WatchRules.ABSENCE_MS - 1, lastAltitudeFt = 10_000L)
    val decision =
      WatchRules.decide(
        hit(altitudeFt = 13_000L),
        previous,
        masterEnabled = true,
        detectionEnabled = false,
        altitudeChangeEnabled = true,
        nowMs = now,
      )
    assertEquals(WatchDecision.AltitudeChanged(10_000L, 13_000L), decision)
  }

  @Test
  fun `altitude change below the threshold is silent`() {
    val previous = WatchState(lastHitAtMs = now - 60_000, lastAltitudeFt = 10_000L)
    val decision =
      WatchRules.decide(
        hit(altitudeFt = 11_500L),
        previous,
        masterEnabled = true,
        detectionEnabled = true,
        altitudeChangeEnabled = true,
        nowMs = now,
      )
    assertEquals(WatchDecision.Ignore, decision)
  }

  @Test
  fun `altitude change at the threshold fires in both directions`() {
    val previous = WatchState(lastHitAtMs = now - 60_000, lastAltitudeFt = 10_000L)
    val up =
      WatchRules.decide(
        hit(altitudeFt = 10_000L + WatchRules.ALTITUDE_DELTA_FT),
        previous,
        masterEnabled = true,
        detectionEnabled = true,
        altitudeChangeEnabled = true,
        nowMs = now,
      )
    val down =
      WatchRules.decide(
        hit(altitudeFt = 10_000L - WatchRules.ALTITUDE_DELTA_FT),
        previous,
        masterEnabled = true,
        detectionEnabled = true,
        altitudeChangeEnabled = true,
        nowMs = now,
      )
    assertEquals(WatchDecision.AltitudeChanged(10_000L, 12_000L), up)
    assertEquals(WatchDecision.AltitudeChanged(10_000L, 8_000L), down)
  }

  @Test
  fun `master switch off silences everything`() {
    val previous = WatchState(lastHitAtMs = now - WatchRules.ABSENCE_MS - 1, lastAltitudeFt = 10_000L)
    val decision =
      WatchRules.decide(
        hit(altitudeFt = 30_000L),
        previous,
        masterEnabled = false,
        detectionEnabled = true,
        altitudeChangeEnabled = true,
        nowMs = now,
      )
    assertEquals(WatchDecision.Ignore, decision)
  }

  @Test
  fun `a frame without altitude never fires the altitude rule`() {
    val previous = WatchState(lastHitAtMs = now - 60_000, lastAltitudeFt = 10_000L)
    val decision =
      WatchRules.decide(
        hit(altitudeFt = null),
        previous,
        masterEnabled = true,
        detectionEnabled = false,
        altitudeChangeEnabled = true,
        nowMs = now,
      )
    assertEquals(WatchDecision.Ignore, decision)
  }

  @Test
  fun `state keeps the last known altitude across frames without one`() {
    val previous = WatchState(lastHitAtMs = now - 60_000, lastAltitudeFt = 10_000L)
    val next = WatchRules.nextState(hit(altitudeFt = null), previous, now)
    assertEquals(now, next.lastHitAtMs)
    assertEquals(10_000L, next.lastAltitudeFt)
  }

  @Test
  fun `absence window boundary counts as absent`() {
    // Exactly ABSENCE_MS since the last hit: the rule is >=, so this detects.
    val previous = WatchState(lastHitAtMs = now - WatchRules.ABSENCE_MS, lastAltitudeFt = 10_000L)
    val decision =
      WatchRules.decide(
        hit(),
        previous,
        masterEnabled = true,
        detectionEnabled = true,
        altitudeChangeEnabled = false,
        nowMs = now,
      )
    assertEquals(WatchDecision.Detected, decision)
  }
}
