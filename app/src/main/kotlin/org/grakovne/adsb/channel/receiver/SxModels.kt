package org.grakovne.adsb.channel.receiver

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One journal record: the JSON the board prints as `SXOBS`, `SXSUPPORT` or `SXLOG`. */
@Serializable
data class SxLogRecord(
  val boot: String? = null,
  @SerialName("signal_hz") val signalHz: Long? = null,
  @SerialName("df17") val df17: String? = null,
  @SerialName("df11") val df11: String? = null,
  @SerialName("test_word") val testWord: String? = null,
  @SerialName("df11_support") val df11Support: String? = null,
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
  @SerialName("repeat_blocks") val repeatBlocks: List<Long>? = null,
  @SerialName("stack_index") val stackIndex: Long? = null,
  @SerialName("stack_size") val stackSize: Long? = null,
  val sampler: String? = null,
) {
  /** Board monotonic capture time in milliseconds, best effort. */
  val captureMsValue: Long?
    get() = captureMs?.getOrNull(1) ?: captureMs?.lastOrNull() ?: uptimeMs

  /** True when the record carries a decodable DF17 word. */
  val isPacket: Boolean
    get() = df17 != null
}

/** One `SXSTATUS …` health line: boot id plus key=value counters. */
data class SxStatus(
  val bootId: String,
  val fields: Map<String, String>,
  val receivedAtMs: Long,
) {
  fun long(key: String): Long? = fields[key]?.toLongOrNull()

  val isReady: Boolean
    get() = fields["ready"] == "1"
}

/** One `SXCLOCK …` heartbeat the board prints every 60 s. */
data class SxClock(
  val bootId: String,
  val nowMs: Long,
  val bursts: Long,
  val polls: Long,
  val restarts: Long,
  val queuePeak: Long,
  val queueFull: Long,
  val deferredDrops: Long,
  val receivedAtMs: Long,
)

/** One `SXDF11 …` line: a recovered 7-byte DF11 all-call reply word. */
data class SxDf11(
  val bootId: String,
  val captureMs: Long,
  val word: String,
  val evidenceCount: Long,
  val receivedAtMs: Long,
)

/** One `SXREADY <boot>` line: the radio finished arming and is listening. */
data class SxReady(
  val bootId: String,
  val receivedAtMs: Long,
)

/** The board's Wi-Fi door announcements (`SXWIFI …`). */
data class SxWifi(
  val kind: Kind,
  val detail: String,
  val receivedAtMs: Long,
) {
  enum class Kind { AP, STA, SEND_FAIL, OTHER }
}

/** `SXIMPORT OK` / `SXIMPORT ERROR` — the board answered an import command. */
data class SxImport(
  val ok: Boolean,
  val receivedAtMs: Long,
)

/** `SXERROR <scope> <message>` — a board-side failure (radio restart, wifi door). */
data class SxBoardError(
  val scope: String,
  val message: String,
  val receivedAtMs: Long,
)

/** Everything the receiver prints, typed. */
sealed interface SxEvent {
  /** A live (`SXOBS`/`SXSUPPORT`) or journal (`SXLOG`) observation record. */
  data class Observation(
    val record: SxLogRecord,
    val raw: String,
    /** The board `now` printed with the line, when the line carries one. */
    val boardNowMs: Long?,
    val receivedAtMs: Long,
  ) : SxEvent

  data class Status(
    val status: SxStatus,
  ) : SxEvent

  data class Clock(
    val clock: SxClock,
  ) : SxEvent

  data class Df11(
    val df11: SxDf11,
  ) : SxEvent

  data class Ready(
    val ready: SxReady,
  ) : SxEvent

  data class Wifi(
    val wifi: SxWifi,
  ) : SxEvent

  data class Import(
    val result: SxImport,
  ) : SxEvent

  data class BoardError(
    val error: SxBoardError,
  ) : SxEvent

  /** The board finished replaying its journal (`SXEND`). */
  data object DumpEnd : SxEvent

  /** A line the parser could not make sense of; counted, never fatal. */
  data class ParseError(
    val raw: String,
  ) : SxEvent
}
