package org.grakovne.adsb.traffic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A restart seeds the fold from the database. These tests pin the merge rules:
 * live state wins over older rows, unique-word sets are restored, reset wipes.
 */
class TrafficStoreSeedTest {
  private fun aircraft(
    icao: String,
    lastSeenMs: Long,
    callsign: String? = null,
    frameCount: Int = 1,
  ) = Aircraft(
    icao = icao,
    callsign = callsign,
    firstSeenMs = lastSeenMs - 1000,
    lastSeenMs = lastSeenMs,
    frameCount = frameCount,
    uniqueWords = frameCount,
  )

  @Test
  fun `seed restores aircraft the fold does not know`() {
    val store = TrafficStoreImpl()
    store.seed(listOf(aircraft("ABC123", 5000, "RYR9JW", 7)))

    val ac = store.aircraft("ABC123")
    assertNotNull(ac)
    assertEquals("RYR9JW", ac!!.callsign)
    assertEquals(7, ac.frameCount)
    assertEquals(5000L, ac.lastSeenMs)
    assertEquals(1, store.snapshot.value.aircraft.size)
  }

  @Test
  fun `seed restores the unique-word set so counters survive the restart`() {
    val store = TrafficStoreImpl()
    store.seed(
      listOf(aircraft("ABC123", 5000, frameCount = 3)),
      knownWords = mapOf("ABC123" to setOf("8d151f110035c000000000157df1", "8d15206b234d64b6cb3820a0d402", "aaaabbbbccccdddd00000000")),
    )
    assertEquals(3, store.aircraft("ABC123")!!.uniqueWords)
  }

  @Test
  fun `seed restores the altitude trail`() {
    val store = TrafficStoreImpl()
    val withAltitude =
      Aircraft(
        icao = "ABC123",
        firstSeenMs = 4000,
        lastSeenMs = 5000,
        frameCount = 2,
        uniqueWords = 2,
        altitudes = listOf(AltPoint(4000, 9000, 11), AltPoint(5000, 9500, 11)),
      )
    store.seed(listOf(withAltitude))

    val ac = store.aircraft("ABC123")!!
    assertEquals(2, ac.altitudes.size)
    assertEquals(9500L, ac.altitudes.last().ft)
  }

  @Test
  fun `seed never overwrites newer live state`() {
    val store = TrafficStoreImpl()
    // Live ingest first (this boot), then a seed carrying an older row.
    val live =
      Aircraft(
        icao = "ABC123",
        callsign = "LIVE",
        firstSeenMs = 100,
        lastSeenMs = 9000,
        frameCount = 2,
        uniqueWords = 2,
      )
    store.seed(listOf(live))
    store.seed(listOf(aircraft("ABC123", 5000, "OLD", 99)))

    val ac = store.aircraft("ABC123")
    assertEquals("LIVE", ac!!.callsign)
    assertEquals(2, ac.frameCount)
  }

  @Test
  fun `reset wipes aircraft and counters but keeps the store usable`() {
    val store = TrafficStoreImpl()
    val line =
      """{"boot":"e259ca91","block":1,"uptime_ms":100,"capture_ms":[99,99],"df17":"8d15206b234d64b6cb3820a0d402"}"""
    val record =
      kotlinx.serialization.json.Json
        .decodeFromString<org.grakovne.adsb.channel.receiver.SxLogRecord>(line)
    store.ingest(record, line, 1_000L)
    assertTrue(
      store.snapshot.value.aircraft
        .isNotEmpty(),
    )

    store.reset()
    assertTrue(
      store.snapshot.value.aircraft
        .isEmpty(),
    )
    assertEquals(0, store.snapshot.value.packetRecords)
    assertNull(store.aircraft("15206B"))

    // Still ingests after a reset.
    assertTrue(store.ingest(record, line, 2_000L))
    assertNotNull(store.aircraft("15206B"))
  }
}
