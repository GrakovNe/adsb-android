package org.grakovne.adsb.channel.receiver

/**
 * Parses every console line the board tees to TCP clients. Line shapes come from
 * the firmware itself: `main/app.c` (status/clock/df11/import/error),
 * `main/wifi_console.c` (wifi announcements), `main/observation.c` (the JSON).
 *
 * Each parse function returns null for a line it does not own; [parse] dispatches
 * by prefix and never throws — an unparseable line becomes [SxEvent.ParseError].
 */
object SxLineParser {
  const val READY_PREFIX = "SXREADY "
  const val WIFI_PREFIX = "SXWIFI "
  const val OBS_PREFIX = "SXOBS "
  const val SUPPORT_PREFIX = "SXSUPPORT "
  const val DF11_PREFIX = "SXDF11 "
  const val STATUS_PREFIX = "SXSTATUS "
  const val CLOCK_PREFIX = "SXCLOCK "
  const val LOG_PREFIX = "SXLOG "
  const val END = "SXEND"
  const val IMPORT_PREFIX = "SXIMPORT "
  const val ERROR_PREFIX = "SXERROR "

  fun parse(
    line: String,
    receivedAtMs: Long,
    json: kotlinx.serialization.json.Json,
  ): SxEvent? =
    when {
      line == END -> SxEvent.DumpEnd
      line.startsWith(READY_PREFIX) -> parseReady(line, receivedAtMs)
      line.startsWith(WIFI_PREFIX) -> parseWifi(line, receivedAtMs)
      line.startsWith(OBS_PREFIX) -> parseObservation(line, receivedAtMs, json, withBoardNow = true)
      line.startsWith(SUPPORT_PREFIX) -> parseObservation(line, receivedAtMs, json, withBoardNow = true)
      line.startsWith(LOG_PREFIX) -> parseObservation(line, receivedAtMs, json, withBoardNow = false)
      line.startsWith(DF11_PREFIX) -> parseDf11(line, receivedAtMs)
      line.startsWith(STATUS_PREFIX) -> parseStatus(line, receivedAtMs)?.let { SxEvent.Status(it) }
      line.startsWith(CLOCK_PREFIX) -> parseClock(line, receivedAtMs)?.let { SxEvent.Clock(it) }
      line.startsWith(IMPORT_PREFIX) -> parseImport(line, receivedAtMs)
      line.startsWith(ERROR_PREFIX) -> parseBoardError(line, receivedAtMs)
      else -> null
    }

  private fun parseReady(
    line: String,
    receivedAtMs: Long,
  ): SxEvent? {
    val bootId = line.removePrefix(READY_PREFIX).trim()
    return if (bootId.isEmpty()) null else SxEvent.Ready(SxReady(bootId, receivedAtMs))
  }

  private fun parseWifi(
    line: String,
    receivedAtMs: Long,
  ): SxEvent {
    val rest = line.removePrefix(WIFI_PREFIX)
    val kind =
      when {
        rest.startsWith("sta ") -> SxWifi.Kind.STA
        rest.startsWith("sendfail") -> SxWifi.Kind.SEND_FAIL
        rest.contains("port=") -> SxWifi.Kind.AP
        else -> SxWifi.Kind.OTHER
      }
    return SxEvent.Wifi(SxWifi(kind, rest.trim(), receivedAtMs))
  }

  private fun parseObservation(
    line: String,
    receivedAtMs: Long,
    json: kotlinx.serialization.json.Json,
    withBoardNow: Boolean,
  ): SxEvent {
    var rest = line.removePrefix(OBS_PREFIX).removePrefix(SUPPORT_PREFIX).removePrefix(LOG_PREFIX)
    var boardNow: Long? = null
    if (withBoardNow) {
      val space = rest.indexOf(' ')
      if (space > 0) {
        boardNow = rest.substring(0, space).toLongOrNull()
        if (boardNow != null) rest = rest.substring(space + 1)
      }
    }
    val record =
      runCatching { json.decodeFromString<SxLogRecord>(rest) }.getOrNull()
        ?: return SxEvent.ParseError(line)
    return SxEvent.Observation(record, line, boardNow, receivedAtMs)
  }

  private fun parseDf11(
    line: String,
    receivedAtMs: Long,
  ): SxEvent? {
    val parts = line.removePrefix(DF11_PREFIX).trim().split(' ')
    if (parts.size < 4) return null
    val bootId = parts[0]
    val captureMs = parts[1].toLongOrNull() ?: return null
    val word = parts[2]
    val evidence = parts[3].toLongOrNull() ?: return null
    if (word.length != 14) return null
    return SxEvent.Df11(SxDf11(bootId, captureMs, word.lowercase(), evidence, receivedAtMs))
  }

  fun parseStatus(
    line: String,
    receivedAtMs: Long,
  ): SxStatus? {
    if (!line.startsWith(STATUS_PREFIX)) return null
    val rest = line.removePrefix(STATUS_PREFIX)
    val bootId = rest.substringBefore(' ')
    if (bootId.isEmpty()) return null
    val fields =
      rest
        .substringAfter(' ', "")
        .split(' ')
        .filter { it.contains('=') }
        .associate { it.substringBefore('=') to it.substringAfter('=') }
    return SxStatus(bootId, fields, receivedAtMs)
  }

  private fun parseClock(
    line: String,
    receivedAtMs: Long,
  ): SxClock? {
    val parts = line.removePrefix(CLOCK_PREFIX).trim().split(' ')
    // SXCLOCK <boot> <now> <bursts> <polls> <restarts> <high_water> <full_queue> 0 <deferred>
    if (parts.size < 9) return null
    val bootId = parts[0]
    val nowMs = parts[1].toLongOrNull() ?: return null
    return SxClock(
      bootId = bootId,
      nowMs = nowMs,
      bursts = parts[2].toLongOrNull() ?: 0,
      polls = parts[3].toLongOrNull() ?: 0,
      restarts = parts[4].toLongOrNull() ?: 0,
      queuePeak = parts[5].toLongOrNull() ?: 0,
      queueFull = parts[6].toLongOrNull() ?: 0,
      deferredDrops = parts[8].toLongOrNull() ?: 0,
      receivedAtMs = receivedAtMs,
    )
  }

  private fun parseImport(
    line: String,
    receivedAtMs: Long,
  ): SxEvent? {
    val rest = line.removePrefix(IMPORT_PREFIX).trim()
    return when (rest) {
      "OK" -> SxEvent.Import(SxImport(true, receivedAtMs))
      "ERROR" -> SxEvent.Import(SxImport(false, receivedAtMs))
      else -> null
    }
  }

  private fun parseBoardError(
    line: String,
    receivedAtMs: Long,
  ): SxEvent? {
    val rest = line.removePrefix(ERROR_PREFIX).trim()
    val scope = rest.substringBefore(' ')
    if (scope.isEmpty()) return null
    return SxEvent.BoardError(SxBoardError(scope, rest.substringAfter(' ', "").trim(), receivedAtMs))
  }

  fun isLog(line: String): Boolean = line.startsWith(LOG_PREFIX)

  fun logPayload(line: String): String = line.removePrefix(LOG_PREFIX)
}
