package org.grakovne.adsb.export

import kotlinx.serialization.json.Json
import org.grakovne.adsb.persistence.entity.AircraftEntity
import org.grakovne.adsb.persistence.entity.FrameEntity
import org.grakovne.adsb.persistence.entity.PositionEntity
import org.grakovne.adsb.persistence.entity.SubscriptionEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DumpBuilderTest {
  private val json = Json

  private fun input(
    aircraft: List<AircraftEntity> = listOf(row, otherRow),
    frames: List<FrameEntity> = listOf(frame, otherFrame),
    positions: List<PositionEntity> = listOf(position),
    subscriptions: List<SubscriptionEntity> = listOf(sub),
    watched: Set<String> = setOf(row.icao),
  ) = DumpInput(
    appVersion = "1.0.0-test",
    exportedAtMs = 2_000L,
    sessionPackets = 42,
    sessionNoise = 7,
    lastDumpAtMs = 1_500L,
    receiverHost = "192.168.1.86",
    receiverPort = 3333,
    receiverBootId = "e259ca91",
    receiverStatus = mapOf("ready" to "1", "log" to "512"),
    aircraft = aircraft,
    frames = frames,
    positions = positions,
    subscriptions = subscriptions,
    watchedIcaos = watched,
  )

  @Test
  fun `document carries receiver and session metadata`() {
    val doc = DumpBuilder.document(input())
    assertEquals("pocket-adsb-dump", doc.format)
    assertEquals(1, doc.formatVersion)
    assertEquals(2_000L, doc.exportedAtMs)
    assertEquals("192.168.1.86", doc.receiver?.host)
    assertEquals(3333, doc.receiver?.port)
    assertEquals("e259ca91", doc.receiver?.bootId)
    assertEquals("1", doc.receiver?.status?.get("ready"))
    assertEquals(42, doc.session.packets)
    assertEquals(7, doc.session.noise)
    assertEquals(1_500L, doc.session.lastDumpAtMs)
  }

  @Test
  fun `frames and positions are grouped per aircraft`() {
    val doc = DumpBuilder.document(input())
    val ac = doc.aircraft.single { it.icao == "ABC123" }
    assertEquals(listOf("A1", "A2"), ac.frames.map { it.word })
    assertEquals(1, ac.positions.size)
    assertEquals(50.5, ac.positions.single().lat)
    // The other aircraft's rows must not leak in.
    val other = doc.aircraft.single { it.icao == "DEF456" }
    assertTrue(other.frames.isEmpty())
  }

  @Test
  fun `latest snapshot comes from the aircraft row, position from lat lon`() {
    val doc = DumpBuilder.document(input())
    val ac = doc.aircraft.single { it.icao == "ABC123" }
    assertEquals(35_000L, ac.latest.altitudeFt)
    assertEquals(240L, ac.latest.gsKt)
    assertEquals("7700", ac.latest.squawk)
    assertNotNull(ac.latest.position)
    assertEquals(50.5, ac.latest.position!!.lat)
    assertEquals(1_000L, ac.latest.position!!.capturedMs)
  }

  @Test
  fun `watched flag and watchlist are exported`() {
    val doc = DumpBuilder.document(input())
    assertTrue(doc.aircraft.single { it.icao == "ABC123" }.watched)
    assertEquals("ABC123", doc.watchlist.single().icao)
    assertEquals(900L, doc.watchlist.single().addedAtWallMs)
  }

  @Test
  fun `position is omitted when only one of lat lon is present`() {
    val row = row.copy(lat = 50.5, lon = null)
    val doc = DumpBuilder.document(input(aircraft = listOf(row)))
    assertNull(
      doc.aircraft
        .single()
        .latest.position,
    )
  }

  @Test
  fun `build produces re-parsable JSON with the same shape`() {
    val text = DumpBuilder.build(input())
    val parsed = json.decodeFromString<DumpDocument>(text)
    val ac = parsed.aircraft.single { it.icao == "ABC123" }
    assertEquals(listOf("A1", "A2"), ac.frames.map { it.word })
    assertTrue(text.contains("\"formatVersion\": 1"))
  }

  @Test
  fun `buildAircraft slices one aircraft and uppercases the lookup`() {
    val text = DumpBuilder.buildAircraft(input(), "abc123")
    assertNotNull(text)
    val doc = json.decodeFromString<DumpDocument>(text!!)
    assertEquals(1, doc.aircraft.size)
    assertEquals("ABC123", doc.aircraft.single().icao)
  }

  @Test
  fun `buildAircraft returns null for an unknown icao`() {
    assertNull(DumpBuilder.buildAircraft(input(), "ZZZ999"))
  }

  private val row =
    AircraftEntity(
      icao = "ABC123",
      callsign = "RYR9JW",
      firstSeenMs = 100L,
      lastSeenMs = 1_000L,
      lastSeenWallMs = 5_000L,
      frameCount = 2,
      uniqueWords = 2,
      altitudeFt = 35_000L,
      gsKt = 240L,
      squawk = "7700",
      boot = "e259ca91",
      lat = 50.5,
      lon = 30.5,
      posCapturedMs = 1_000L,
    )

  private val otherRow = row.copy(icao = "DEF456", callsign = null)

  private val frame =
    FrameEntity(icao = "ABC123", boot = "e259ca91", block = 1, capturedMs = 900L, typeCode = 17, word = "A1", summary = "DF17")
  private val otherFrame =
    FrameEntity(icao = "ABC123", boot = "e259ca91", block = 2, capturedMs = 1_000L, typeCode = 17, word = "A2", summary = "DF17")

  private val position = PositionEntity(icao = "ABC123", capturedMs = 1_000L, wallMs = 5_000L, lat = 50.5, lon = 30.5)

  private val sub = SubscriptionEntity(icao = "ABC123", callsign = "RYR9JW", addedAtWallMs = 900L)
}
