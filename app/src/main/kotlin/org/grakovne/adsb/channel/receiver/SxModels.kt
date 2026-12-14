package org.grakovne.adsb.channel.receiver

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One `SXLOG {…}` record from the receiver journal (packet or noise observation). */
@Serializable
data class SxLogRecord(
  val boot: String? = null,
  @SerialName("signal_hz") val signalHz: Long? = null,
  @SerialName("df17") val df17: String? = null,
  @SerialName("df11") val df11: String? = null,
  @SerialName("test_word") val testWord: String? = null,
  @SerialName("capture_ms") val captureMs: List<Long>? = null,
  @SerialName("uptime_ms") val uptimeMs: Long? = null,
  @SerialName("test_count") val testCount: Long? = null,
  val model: String? = null,
  val rank: Long? = null,
  @SerialName("preamble_score") val preambleScore: Long? = null,
  @SerialName("quiet_code") val quietCode: Long? = null,
  @SerialName("trigger_code") val triggerCode: Long? = null,
  @SerialName("trigger_samples") val triggerSamples: Long? = null,
  @SerialName("trigger_stride") val triggerStride: Long? = null,
  @SerialName("rf_profile") val rfProfile: String? = null,
  @SerialName("history_samples") val historySamples: Long? = null,
  @SerialName("deferred_drops") val deferredDrops: Long? = null,
  @SerialName("dial_hz") val dialHz: Long? = null,
  val anchor: Long? = null,
  val block: Long? = null,
  val raw: String? = null,
  @SerialName("header_blocks") val headerBlocks: List<Long>? = null,
  val sampler: String? = null,
) {
  /** Board monotonic capture time in milliseconds, best effort. */
  val captureMsValue: Long?
    get() = captureMs?.getOrNull(1) ?: captureMs?.lastOrNull() ?: uptimeMs
}

/** One `SXSTATUS …` health line: boot id plus key=value counters. */
data class SxStatus(
  val bootId: String,
  val fields: Map<String, String>,
  val receivedAtMs: Long,
) {
  fun long(key: String): Long? = fields[key]?.toLongOrNull()
}
