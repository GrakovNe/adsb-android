package org.grakovne.adsb.channel.receiver

/**
 * Parses the console lines the board tees to every TCP client:
 * `SXSTATUS <boot_id> key=value …`, `SXWIFI …`, `SXERROR …`, `SXEND`.
 */
object SxLineParser {
  private const val LOG_PREFIX = "SXLOG "
  private const val STATUS_PREFIX = "SXSTATUS "
  const val END = "SXEND"

  fun parseStatus(
    line: String,
    receivedAtMs: Long,
  ): SxStatus? {
    if (!line.startsWith(STATUS_PREFIX)) return null
    val rest = line.removePrefix(STATUS_PREFIX)
    val bootId = rest.substringBefore(' ')
    val fields =
      rest
        .substringAfter(' ', "")
        .split(' ')
        .filter { it.contains('=') }
        .associate { it.substringBefore('=') to it.substringAfter('=') }
    return SxStatus(bootId, fields, receivedAtMs)
  }

  fun isLog(line: String): Boolean = line.startsWith(LOG_PREFIX)

  fun logPayload(line: String): String = line.removePrefix(LOG_PREFIX)

  fun isEnd(line: String): Boolean = line == END
}
