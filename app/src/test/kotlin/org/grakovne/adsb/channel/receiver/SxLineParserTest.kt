package org.grakovne.adsb.channel.receiver

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Parser tests against lines captured from the real board journal. */
class SxLineParserTest {
  private val json =
    Json {
      ignoreUnknownKeys = true
      isLenient = true
      coerceInputValues = true
    }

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
  }

  @Test
  fun `ignores lines that are not status`() {
    assertNull(SxLineParser.parseStatus("SXWIFI apsta up", 0))
    assertNull(SxLineParser.parseStatus("SXEND", 0))
  }

  @Test
  fun `detects log lines and end marker`() {
    assertTrue(SxLineParser.isLog("SXLOG {\"boot\":\"e259ca91\"}"))
    assertTrue(SxLineParser.isEnd("SXEND"))
    assertEquals("{\"boot\":\"e259ca91\"}", SxLineParser.logPayload("SXLOG {\"boot\":\"e259ca91\"}"))
  }

  @Test
  fun `deserializes a real SVR623 packet record`() {
    val payload =
      """{"boot":"e259ca91","block":1033927,"uptime_ms":62786922,"capture_ms":[62758722,62758722],"signal_hz":1090000000,"dial_hz":1090000000,"quiet_code":193,"trigger_code":188,"anchor":68,"preamble_score":7257,"trigger_samples":80,"history_samples":84,"trigger_stride":1,"sampler":"onchip","deferred_drops":9273,"raw":"c0c5","df17":"8d15206b234d64b6cb3820a0d402","rank":9,"model":"1090 MHz RF","test_count":0}"""
    val record = json.decodeFromString<SxLogRecord>(payload)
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
  }
}
