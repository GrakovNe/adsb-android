package org.grakovne.adsb.traffic

import kotlinx.serialization.json.Json
import org.grakovne.adsb.channel.receiver.SxLogRecord
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Store-level tests over real records from the 24h journal dump. */
class TrafficStoreImplTest {
  private val json =
    Json {
      ignoreUnknownKeys = true
      isLenient = true
      coerceInputValues = true
    }

  // Real journal lines: a TC0 altitude-only report and a TC4 callsign report.
  private val tc0Line =
    "SXLOG {\"boot\":\"e259ca91\",\"block\":954769,\"uptime_ms\":58054288,\"capture_ms\":[57980648,57980649],\"df17\":\"8d151f110035c000000000157df1\",\"rank\":1}"
  private val svrLine =
    "SXLOG {\"boot\":\"e259ca91\",\"block\":1033927,\"uptime_ms\":62786922,\"capture_ms\":[62758722,62758722],\"df17\":\"8d15206b234d64b6cb3820a0d402\",\"rank\":9}"

  private fun record(line: String): SxLogRecord = json.decodeFromString(line.removePrefix("SXLOG "))

  @Test
  fun `tc0 record lands as altitude 9700 ft on the right icao`() {
    val store = TrafficStoreImpl()
    val isNew = store.ingest(record(tc0Line), tc0Line, 1_000L)
    assertTrue(isNew)

    val ac = store.aircraft("151F11")
    assertNotNull(ac)
    assertEquals(9700L, ac!!.altitudes.last().ft)
    assertEquals(1, ac.tcCounts[0L])
    assertEquals(1, ac.frameCount)
  }

  @Test
  fun `tc4 record carries the SVR623 callsign`() {
    val store = TrafficStoreImpl()
    store.ingest(record(svrLine), svrLine, 1_000L)

    val ac = store.aircraft("15206B")
    assertNotNull(ac)
    assertEquals("SVR623", ac!!.callsign)
  }

  @Test
  fun `the same journal line is ingested only once`() {
    val store = TrafficStoreImpl()
    assertTrue(store.ingest(record(tc0Line), tc0Line, 1_000L))
    assertFalse(store.ingest(record(tc0Line), tc0Line, 2_000L))

    assertEquals(1, store.aircraft("151F11")!!.frameCount)
    assertEquals(1, store.snapshot.value.packetRecords)
  }

  @Test
  fun `noise records are counted but create no aircraft`() {
    val store = TrafficStoreImpl()
    val noise =
      "SXLOG {\"boot\":\"e259ca91\",\"raw\":\"bdc0bcb9\",\"quiet_code\":193}"
    assertTrue(store.ingest(record(noise), noise, 1_000L))
    assertFalse(store.ingest(record(noise), noise, 2_000L))

    assertEquals(1, store.snapshot.value.noiseRecords)
    assertTrue(
      store.snapshot.value.aircraft
        .isEmpty(),
    )
  }

  @Test
  fun `dump end resets the new counter`() {
    val store = TrafficStoreImpl()
    store.ingest(record(tc0Line), tc0Line, 1_000L)
    store.ingest(record(svrLine), svrLine, 1_001L)
    assertEquals(2, store.snapshot.value.newSinceLastDump)

    store.noteDumpEnd()
    assertEquals(0, store.snapshot.value.newSinceLastDump)
    assertNotNull(store.snapshot.value.lastDumpAtMs)
  }

  @Test
  fun `boardNowMs tracks the newest board capture time, not the wall clock`() {
    val store = TrafficStoreImpl()
    // capture_ms 57980649 (tc0) and 62758722 (svr) are board monotonic values.
    store.ingest(record(tc0Line), tc0Line, 1_000L)
    store.ingest(record(svrLine), svrLine, 1_001L)

    val snap = store.snapshot.value
    assertEquals(62758722L, snap.boardNowMs)

    val list = snap.aircraft
    // The newest aircraft sits exactly at the reference (zero age)...
    assertEquals(0L, snap.boardNowMs - list.first().lastSeenMs)
    // ...and the older one lags by the board-time gap between the two captures.
    assertEquals(62758722L - 57980649L, snap.boardNowMs - list.last().lastSeenMs)
  }

  @Test
  fun `aircraft lookup is case-insensitive and unknown icao returns null`() {
    val store = TrafficStoreImpl()
    store.ingest(record(svrLine), svrLine, 1_000L)
    assertNotNull(store.aircraft("15206b"))
    assertNull(store.aircraft("000000"))
  }
}
