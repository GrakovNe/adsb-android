package org.grakovne.adsb.traffic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The board clock has no wall time; these are the anchors that give history a time of day. */
class BoardClockTest {
  @Test
  fun `without an anchor no wall time is invented`() {
    val clock = BoardClock()
    assertFalse(clock.isAnchored)
    assertNull(clock.wallFor(12_345L))
    assertNull(clock.wallFor(null))
  }

  @Test
  fun `a record older than the anchor maps back in wall time`() {
    val clock = BoardClock()
    // Board says: now = 100_000 ms uptime; phone says: that moment is 12:00:00.
    val wallNow = 1_700_000_000_000L
    clock.note(boardNowMs = 100_000L, wallMs = wallNow)

    // A capture from 30 s earlier boards happened 30 s earlier on the phone too.
    assertEquals(wallNow - 30_000L, clock.wallFor(70_000L))
    assertEquals(wallNow, clock.wallFor(100_000L))
    assertTrue(clock.isAnchored)
  }

  @Test
  fun `the newest anchor wins and older notes never rewind the clock`() {
    val clock = BoardClock()
    clock.note(boardNowMs = 100_000L, wallMs = 1_000L)
    clock.note(boardNowMs = 200_000L, wallMs = 2_000L)
    // A late-arriving line carrying an older board stamp must not move the anchor back.
    clock.note(boardNowMs = 150_000L, wallMs = 9_999L)

    assertEquals(2_000L - (200_000L - 190_000L), clock.wallFor(190_000L))
  }

  @Test
  fun `a null capture time has no estimate`() {
    val clock = BoardClock()
    clock.note(boardNowMs = 100L, wallMs = 500L)
    assertNull(clock.wallFor(null))
  }

  @Test
  fun `a rebooted board restarts the epoch and re-anchors`() {
    val clock = BoardClock()
    clock.note(boardNowMs = 100_000L, wallMs = 1_000L)
    // The board rebooted: its monotonic clock is back near zero. Without the
    // reset every new-boot note would be rejected as "older" and wallFor
    // would keep converting through the old epoch, yielding negative walls.
    clock.resetForBoot()
    clock.note(boardNowMs = 300L, wallMs = 500_000L)
    assertEquals(500_000L - (300L - 100L), clock.wallFor(100L))
  }
}
