package org.grakovne.adsb.traffic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AircraftTest {
  @Test
  fun `no altitude points mean no range`() {
    assertNull(Aircraft(icao = "ABC123").altitudeRange)
  }

  @Test
  fun `range spans min to max regardless of order`() {
    val ac =
      Aircraft(
        icao = "ABC123",
        altitudes =
          listOf(
            AltPoint(1, 35_000, 4),
            AltPoint(2, 31_000, 4),
            AltPoint(3, 38_000, 4),
          ),
      )
    assertEquals(31_000L to 38_000L, ac.altitudeRange)
  }

  @Test
  fun `trend compares the last two altitude points`() {
    fun trend(vararg ft: Long) =
      Aircraft(
        icao = "ABC123",
        altitudes = ft.mapIndexed { i, v -> AltPoint(i.toLong(), v, 4) },
      ).altitudeTrend

    assertEquals(0, trend())
    assertEquals(0, trend(35_000))
    assertEquals(1, trend(35_000, 37_000))
    assertEquals(-1, trend(37_000, 35_000))
    assertEquals(0, trend(35_000, 35_000))
  }
}
