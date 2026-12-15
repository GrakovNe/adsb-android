package org.grakovne.adsb.directory

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.grakovne.adsb.common.AppScope
import org.grakovne.adsb.common.RunningComponent
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

data class AirlineInfo(
  val name: String,
  val country: String?,
)

/** "Name · Country" for display; the country is omitted when the dump lacks it. */
fun AirlineInfo.label(): String =
  buildString {
    append(name)
    country?.let { append(" · ").append(it) }
  }

/**
 * Immutable callsign-prefix index built from the bundled OpenFlights airlines
 * dump. Lookups are pure map reads, so the UI can resolve an airline for every
 * visible aircraft on the composition thread without ever blocking.
 */
class AircraftIndex(
  private val byIata: Map<String, AirlineInfo>,
  private val byIcao: Map<String, AirlineInfo>,
) {
  /**
   * Resolves the airline a callsign belongs to. ADS-B callsigns lead with the
   * operator's IATA (2 letters, "SU1234") or ICAO (3 letters, "AFL1234") code;
   * anything else (N-registrations, bare numbers) has no operator and yields
   * null rather than a guess.
   */
  fun airlineFor(callsign: String?): AirlineInfo? {
    if (callsign.isNullOrBlank()) return null
    val upper = callsign.trim().uppercase()
    var end = 0
    while (end < upper.length && upper[end].isLetter()) end++
    val prefix = upper.substring(0, end)
    if (prefix.length < 2) return null
    byIcao[prefix]?.let { return it }
    byIata[prefix]?.let { return it }
    if (prefix.length > 3) byIcao[prefix.take(3)]?.let { return it }
    if (prefix.length > 2) byIata[prefix.take(2)]?.let { return it }
    return null
  }

  companion object {
    val EMPTY = AircraftIndex(emptyMap(), emptyMap())

    // airlines.dat columns: id, name, alias, iata, icao, callsign, country, active.
    fun parse(lines: Sequence<String>): AircraftIndex {
      val iata = mutableMapOf<String, AirlineInfo>()
      val icao = mutableMapOf<String, AirlineInfo>()
      lines.forEachIndexed { idx, raw ->
        if (idx == 0 && raw.startsWith("AirlineID")) return@forEachIndexed
        val fields = csv(raw)
        if (fields.size < 8) return@forEachIndexed
        val name = fields[1].trim()
        if (name.isEmpty()) return@forEachIndexed
        val info = AirlineInfo(name, nullIfMissing(fields[6]))
        val active = fields[7].trim().equals("Y", ignoreCase = true)
        nullIfMissing(fields[3])?.let { put(iata, it, info, active) }
        nullIfMissing(fields[4])?.let { put(icao, it, info, active) }
      }
      return AircraftIndex(iata.toMap(), icao.toMap())
    }

    // An active row wins the code; otherwise the first row seen keeps it.
    private fun put(
      map: MutableMap<String, AirlineInfo>,
      code: String,
      info: AirlineInfo,
      active: Boolean,
    ) {
      val key = code.trim().uppercase()
      if (active || key !in map) map[key] = info
    }

    private fun nullIfMissing(value: String): String? {
      val trimmed = value.trim()
      return when {
        trimmed.isEmpty() || trimmed == "\\N" || trimmed == "-" || trimmed.equals("N/A", true) -> null
        else -> trimmed
      }
    }

    /** Minimal RFC-4180 field splitter: quoted fields, "" escapes, commas inside quotes. */
    private fun csv(line: String): List<String> {
      val out = ArrayList<String>()
      val current = StringBuilder()
      var inQuotes = false
      var i = 0
      while (i < line.length) {
        val c = line[i]
        when {
          c == '"' -> {
            if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
              current.append('"')
              i++
            } else {
              inQuotes = !inQuotes
            }
          }

          c == ',' && !inQuotes -> {
            out.add(current.toString())
            current.setLength(0)
          }

          else -> {
            current.append(c)
          }
        }
        i++
      }
      out.add(current.toString())
      return out
    }
  }
}

/**
 * Loads the bundled airline directory once at startup and serves callsign
 * lookups to the UI. A running component so the app's start/stop loop owns it.
 */
@Singleton
class AircraftDirectory
  @Inject
  constructor(
    @ApplicationContext private val context: Context,
    @AppScope private val scope: CoroutineScope,
  ) : RunningComponent {
    private val _index = MutableStateFlow(AircraftIndex.EMPTY)
    val index: StateFlow<AircraftIndex> = _index.asStateFlow()

    override fun onCreate() {
      scope.launch(Dispatchers.IO) {
        runCatching {
          context.assets.open(ASSET).bufferedReader().useLines { lines ->
            _index.value = AircraftIndex.parse(lines)
          }
        }.onFailure { Timber.w(it, "aircraft directory failed to load") }
      }
    }

    fun airlineFor(callsign: String?): AirlineInfo? = index.value.airlineFor(callsign)

    private companion object {
      const val ASSET = "airlines.dat"
    }
  }
