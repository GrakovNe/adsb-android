package org.grakovne.adsb.channel.receiver

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Parser tests against lines shaped exactly like the firmware prints them:
 * `main/app.c` (status/clock/df11/import), `main/observation.c` (JSON),
 * `main/wifi_console.c` (wifi), `main/storage.c` (SXLOG/SXEND).
 */
class SxLineParserTest {
  private val json =
    Json {
      ignoreUnknownKeys = true
      isLenient = true
      coerceInputValues = true
    }

  private val packetRecord =
    """{"boot":"e259ca91","block":1033927,"uptime_ms":62786922,"capture_ms":[62758722,62758722],"signal_hz":1090000000,"dial_hz":1090000000,"quiet_code":193,"trigger_code":188,"anchor":68,"preamble_score":7257,"trigger_samples":80,"history_samples":84,"trigger_stride":1,"sampler":"onchip","deferred_drops":9273,"raw":"c0c5","df17":"8d15206b234d64b6cb3820a0d402","rank":9,"model":"1090 MHz RF","test_count":0}"""

  // ------------------------------------------------------------- SXSTATUS

  @Test
  fun `parses a real SXSTATUS line`() {
    val line =
      "SXSTATUS e259ca91 ready=1 bursts=12345 polls=987654 queue_peak=3 queue_full=0 " +
        "filtered=42 idle_polls=7 rearm_max_us=260 retries=0 deferred_drops=8783 log=1 oled=1 " +
        "dial=1090000000 saved=0 menu=0 scope_cols=0 scope_samples=0 rssi_code=-1 peak_code=-1 " +
        "scope_hits=0 wave_block=0 zoom=0 decoder_ram=internal"
    val status = SxLineParser.parseStatus(line, 1_700_000_000_000)
    assertNotNull(status)
    assertEquals("e259ca91", status!!.bootId)
    assertEquals(987654L, status.long("polls"))
    assertEquals(8783L, status.long("deferred_drops"))
    assertEquals("internal", status.fields["decoder_ram"])
    assertTrue(status.isReady)
  }

  @Test
  fun `status ready flag parses both ways`() {
    val ready = SxLineParser.parseStatus("SXSTATUS abc123 ready=1 bursts=0", 0)
    val notReady = SxLineParser.parseStatus("SXSTATUS abc123 ready=0 bursts=0", 0)
    assertTrue(ready!!.isReady)
    assertEquals(false, notReady!!.isReady)
  }

  @Test
  fun `ignores lines that are not status`() {
    assertNull(SxLineParser.parseStatus("SXWIFI apsta up", 0))
    assertNull(SxLineParser.parseStatus("SXEND", 0))
    assertNull(SxLineParser.parseStatus("SXSTATUS", 0))
  }

  // ------------------------------------------------------------- SXOBS / SXSUPPORT / SXLOG

  @Test
  fun `parses a live SXOBS line with the board now prefix`() {
    val event = SxLineParser.parse("SXOBS 62786922 $packetRecord", 1_700_000_000_000, json)
    assertTrue(event is SxEvent.Observation)
    val observation = event as SxEvent.Observation
    assertEquals(62786922L, observation.boardNowMs)
    assertEquals("8d15206b234d64b6cb3820a0d402", observation.record.df17)
    assertEquals(1033927L, observation.record.block)
    assertTrue(observation.record.isPacket)
    assertEquals(62758722L, observation.record.captureMsValue)
  }

  @Test
  fun `parses a SXSUPPORT record`() {
    val support =
      """{"boot":"e259ca91","block":7,"uptime_ms":100,"capture_ms":[99,99],"raw":"c0","df11_support":"a1b2c3d4e5f607","stack_index":2,"stack_size":5,"rank":3,"model":"repeated DF17","test_count":0}"""
    val event = SxLineParser.parse("SXSUPPORT 100 $support", 0, json)
    assertTrue(event is SxEvent.Observation)
    val record = (event as SxEvent.Observation).record
    assertEquals("a1b2c3d4e5f607", record.df11Support)
    assertEquals(2L, record.stackIndex)
    assertEquals(5L, record.stackSize)
  }

  @Test
  fun `parses a journal SXLOG line without a board now prefix`() {
    val event = SxLineParser.parse("SXLOG $packetRecord", 0, json)
    assertTrue(event is SxEvent.Observation)
    assertNull((event as SxEvent.Observation).boardNowMs)
    assertEquals("8d15206b234d64b6cb3820a0d402", event.record.df17)
  }

  @Test
  fun `detects log lines and end marker`() {
    assertTrue(SxLineParser.isLog("SXLOG {\"boot\":\"e259ca91\"}"))
    assertEquals("{\"boot\":\"e259ca91\"}", SxLineParser.logPayload("SXLOG {\"boot\":\"e259ca91\"}"))
    assertEquals(SxEvent.DumpEnd, SxLineParser.parse("SXEND", 0, json))
  }

  @Test
  fun `a broken observation payload becomes a parse error, not a crash`() {
    val event = SxLineParser.parse("SXOBS 100 {not json", 0, json)
    assertTrue(event is SxEvent.ParseError)
  }

  // ------------------------------------------------------------- SXCLOCK / SXDF11

  @Test
  fun `parses the 60 second SXCLOCK heartbeat`() {
    // Firmware: SXCLOCK <boot> <now> <bursts> <polls> <restarts> <high_water> <full_queue> 0 <deferred>
    val event = SxLineParser.parse("SXCLOCK e259ca91 62786922 100 200 0 3 0 0 8783", 0, json)
    assertTrue(event is SxEvent.Clock)
    val clock = (event as SxEvent.Clock).clock
    assertEquals("e259ca91", clock.bootId)
    assertEquals(62786922L, clock.nowMs)
    assertEquals(100L, clock.bursts)
    assertEquals(200L, clock.polls)
    assertEquals(3L, clock.queuePeak)
    assertEquals(8783L, clock.deferredDrops)
  }

  @Test
  fun `a short SXCLOCK line is not a clock`() {
    assertNull(SxLineParser.parse("SXCLOCK e259ca91 100 200", 0, json))
  }

  @Test
  fun `parses a SXDF11 word line`() {
    val event = SxLineParser.parse("SXDF11 e259ca91 62758722 A1B2C3D4E5F607 3", 0, json)
    assertTrue(event is SxEvent.Df11)
    val df11 = (event as SxEvent.Df11).df11
    assertEquals("e259ca91", df11.bootId)
    assertEquals(62758722L, df11.captureMs)
    assertEquals("a1b2c3d4e5f607", df11.word) // normalized to lowercase like the journal
    assertEquals(3L, df11.evidenceCount)
  }

  @Test
  fun `a malformed SXDF11 line is rejected`() {
    assertNull(SxLineParser.parse("SXDF11 e259ca91 62758722 short 3", 0, json))
    assertNull(SxLineParser.parse("SXDF11 e259ca91", 0, json))
  }

  // ------------------------------------------------------------- ready / wifi / import / error

  @Test
  fun `parses SXREADY`() {
    val event = SxLineParser.parse("SXREADY e259ca91", 0, json)
    assertEquals(SxEvent.Ready(SxReady("e259ca91", 0)), event)
  }

  @Test
  fun `parses the wifi door announcements`() {
    val ap = SxLineParser.parse("SXWIFI T3S3-ADSB port=3333 ip=192.168.4.1 heap=180000", 0, json)
    assertTrue(ap is SxEvent.Wifi)
    assertEquals(SxWifi.Kind.AP, (ap as SxEvent.Wifi).wifi.kind)

    val sta = SxLineParser.parse("SXWIFI sta MyHomeNet ip=192.168.1.86", 0, json)
    assertEquals(SxWifi.Kind.STA, (sta as SxEvent.Wifi).wifi.kind)

    val fails = SxLineParser.parse("SXWIFI sendfail total=3 eagain=2 clients=1", 0, json)
    assertEquals(SxWifi.Kind.SEND_FAIL, (fails as SxEvent.Wifi).wifi.kind)

    val fallback =
      SxLineParser.parse("SXWIFI apsta ESP_ERR_NO_MEM, falling back to ap only", 0, json)
    assertEquals(SxWifi.Kind.OTHER, (fallback as SxEvent.Wifi).wifi.kind)
  }

  @Test
  fun `parses import results`() {
    assertEquals(SxEvent.Import(SxImport(true, 0)), SxLineParser.parse("SXIMPORT OK", 0, json))
    assertEquals(SxEvent.Import(SxImport(false, 0)), SxLineParser.parse("SXIMPORT ERROR", 0, json))
    assertNull(SxLineParser.parse("SXIMPORT maybe", 0, json))
  }

  @Test
  fun `parses board errors`() {
    val radio = SxLineParser.parse("SXERROR radio ESP_ERR_INVALID_RESPONSE", 0, json)
    assertTrue(radio is SxEvent.BoardError)
    assertEquals("radio", (radio as SxEvent.BoardError).error.scope)
    assertEquals("ESP_ERR_INVALID_RESPONSE", radio.error.message)

    val wifi = SxLineParser.parse("SXERROR wifi socket heap=12345", 0, json)
    assertEquals("wifi", (wifi as SxEvent.BoardError).error.scope)
  }

  // ------------------------------------------------------------- dispatch

  @Test
  fun `unknown lines parse to null`() {
    assertNull(SxLineParser.parse("hello world", 0, json))
    assertNull(SxLineParser.parse("", 0, json))
  }

  @Test
  fun `deserializes a real SVR623 packet record`() {
    val record = json.decodeFromString<SxLogRecord>(packetRecord)
    assertEquals("8d15206b234d64b6cb3820a0d402", record.df17)
    assertEquals(62758722L, record.captureMsValue)
    assertEquals(62786922L, record.uptimeMs)
  }

  @Test
  fun `deserializes a real TC0 altitude-only record`() {
    val payload =
      """{"boot":"e259ca91","block":954769,"uptime_ms":58054288,"capture_ms":[57980648,57980649],"signal_hz":1090000000,"quiet_code":193,"trigger_code":188,"preamble_score":4338,"trigger_samples":80,"history_samples":84,"trigger_stride":1,"sampler":"onchip","deferred_drops":8783,"raw":"bdc0","df17":"8d151f110035c000000000157df1","rank":1,"model":"whole-reply timing","test_count":0}"""
    val record = json.decodeFromString<SxLogRecord>(payload)
    assertEquals("8d151f110035c000000000157df1", record.df17)
    assertEquals(57980649L, record.captureMsValue) // index 1 preferred
  }

  @Test
  fun `noise records have raw but no df17`() {
    val payload = """{"boot":"e259ca91","raw":"bdc0bcb9","quiet_code":193}"""
    val record = json.decodeFromString<SxLogRecord>(payload)
    assertNotNull(record.raw)
    assertNull(record.df17)
    assertNull(record.captureMsValue)
    assertEquals(false, record.isPacket)
  }
}
