package org.grakovne.adsb.ui

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import org.grakovne.adsb.R
import org.grakovne.adsb.traffic.Aircraft
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class TimeAgoTest {
  private lateinit var context: Context

  @BeforeEach
  fun setUp() {
    // Kotlin varargs arrive at the mock as the raw Object[] in args[1].
    context =
      mockk {
        every { getString(R.string.traffic_ago_never) } returns "never"
        every { getString(R.string.traffic_ago_seconds, any()) } answers { "${(args[1] as Array<*>)[0]} s ago" }
        every { getString(R.string.traffic_ago_minutes, any()) } answers { "${(args[1] as Array<*>)[0]} min ago" }
        every { getString(R.string.traffic_ago_hours, any()) } answers { "${(args[1] as Array<*>)[0]} h ago" }
        every { getString(R.string.traffic_ago_days, any()) } answers { "${(args[1] as Array<*>)[0]} d ago" }
        every { getString(R.string.traffic_ago_previous) } returns "previous session"
        every { getString(R.string.traffic_ago_no_clock) } returns "—"
      }
  }

  @Test
  fun `zero or negative stamps read never`() {
    assertEquals("never", TimeAgo.format(context, 0, NOW))
    assertEquals("never", TimeAgo.format(context, -5, NOW))
  }

  @Test
  fun `buckets switch at minute hour and day boundaries`() {
    assertEquals("59 s ago", TimeAgo.format(context, NOW - 59_000, NOW))
    assertEquals("1 min ago", TimeAgo.format(context, NOW - 60_000, NOW))
    assertEquals("59 min ago", TimeAgo.format(context, NOW - 3_599_000, NOW))
    assertEquals("1 h ago", TimeAgo.format(context, NOW - 3_600_000, NOW))
    assertEquals("23 h ago", TimeAgo.format(context, NOW - 86_399_000, NOW))
    assertEquals("1 d ago", TimeAgo.format(context, NOW - 86_400_000, NOW))
  }

  @Test
  fun `future stamps clamp to zero seconds`() {
    assertEquals("0 s ago", TimeAgo.format(context, NOW + 10_000, NOW))
  }

  @Test
  fun `aircraft with a wall estimate age against it`() {
    // The wall path uses System.currentTimeMillis(), so anchor against the real clock.
    val ac = Aircraft(icao = "ABC123", lastSeenMs = 999, lastSeenWallMs = System.currentTimeMillis() - 120_000)
    assertEquals("2 min ago", TimeAgo.formatAircraft(context, ac))
  }

  @Test
  fun `the age advances with the now the caller passes`() {
    // The UI ticker supplies `now`; the age must follow it, not a frozen stamp.
    val ac = Aircraft(icao = "ABC123", lastSeenMs = 999, lastSeenWallMs = NOW - 59_000)
    assertEquals("59 s ago", TimeAgo.formatAircraft(context, ac, nowMs = NOW))
    assertEquals("1 min ago", TimeAgo.formatAircraft(context, ac, nowMs = NOW + 1_000))
  }

  @Test
  fun `aircraft from an older boot with no wall estimate say previous session`() {
    val ac = Aircraft(icao = "ABC123", lastSeenMs = 10, sessionStale = true)
    assertEquals("previous session", TimeAgo.formatAircraft(context, ac))
  }

  @Test
  fun `current-boot aircraft without a wall estimate show no fabricated age`() {
    // Ageing board stamps against the newest frame pins every age at zero;
    // without an anchor there is no truthful age, so none is shown.
    val ac = Aircraft(icao = "ABC123", lastSeenMs = NOW - 30_000)
    assertEquals("—", TimeAgo.formatAircraft(context, ac, nowMs = NOW))
  }

  private companion object {
    const val NOW = 1_700_000_000_000L
  }
}
