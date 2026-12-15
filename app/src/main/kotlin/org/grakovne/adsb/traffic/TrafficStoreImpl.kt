package org.grakovne.adsb.traffic

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.grakovne.adsb.adsb.Df17
import org.grakovne.adsb.channel.receiver.SxLogRecord
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Folds every journal record into a per-aircraft picture. The board re-prints its
 * whole journal on every `dump`, so records are deduplicated by a 64-bit FNV-1a hash
 * of the raw line; only genuinely new words reach the aircraft state.
 */
@Singleton
class TrafficStoreImpl
  @Inject
  constructor() : TrafficStore {
    private class MutableAircraft(
      val icao: String,
    ) {
      var callsign: String? = null
      var firstSeenMs = 0L
      var lastSeenMs = 0L
      var frameCount = 0
      val uniqueWords = HashSet<String>()
      val altitudes = ArrayList<AltPoint>()
      var heading: Double? = null
      var airspeed: Long? = null
      var speedType: String? = null
      var verticalSpeed: Long? = null
      var vsSource: String? = null
      var groundSpeed: Long? = null
      var track: Double? = null
      var squawk: String? = null
      var emergency: Long? = null
      var apAltitude: Long? = null
      var qnh: Double? = null
      var apHeading: Double? = null
      var position: LatLon? = null
      var boot: String? = null
      var lastSeenWallMs = 0L
      val tcCounts = HashMap<Long, Int>()
      val recentFrames = ArrayDeque<FrameView>()

      // Latest position frames per parity, for CPR pairing.
      var evenWord: String? = null
      var evenAtMs = 0L
      var oddWord: String? = null
      var oddAtMs = 0L
    }

    private val aircraftByIcao = HashMap<String, MutableAircraft>()
    private val seenHashes = HashSet<Long>()
    private var packetRecords = 0
    private var noiseRecords = 0
    private var newInBatch = 0
    private var lastDumpAtMs: Long? = null

    private val _snapshot = MutableStateFlow(TrafficSnapshot())
    override val snapshot: StateFlow<TrafficSnapshot> = _snapshot.asStateFlow()

    override fun ingest(
      record: SxLogRecord,
      raw: String,
      receivedAtMs: Long,
      freshEpoch: Boolean,
    ): Boolean {
      val hash = fnv1a(raw)
      val duplicate = !seenHashes.add(hash)
      if (seenHashes.size > MAX_SEEN) seenHashes.clear().also { seenHashes.add(hash) }

      if (record.df17 == null && record.df11 == null && record.testWord == null) {
        if (!duplicate) noiseRecords++
        if (!duplicate) publish(receivedAtMs)
        return !duplicate
      }
      if (!duplicate) packetRecords++

      val word = record.df17
      if (word == null || word.length != 28) {
        if (!duplicate) publish(receivedAtMs)
        return !duplicate
      }

      val frame =
        Df17.decode(word) ?: run {
          if (!duplicate) publish(receivedAtMs)
          return !duplicate
        }
      if (duplicate) return false
      newInBatch++

      val capturedAt = record.captureMsValue ?: receivedAtMs
      val ac = aircraftByIcao.getOrPut(frame.icao) { MutableAircraft(frame.icao) }
      if (ac.firstSeenMs == 0L) ac.firstSeenMs = capturedAt
      // Journal records survive a board reboot on its flash and replay mixed
      // epochs; an older boot's stamps are an unrelated clock, so they may fill
      // history but never move the aircraft's last-seen time.
      if (freshEpoch) {
        ac.lastSeenMs = maxOf(ac.lastSeenMs, capturedAt)
        record.boot?.let { ac.boot = it }
      }
      ac.frameCount++
      ac.uniqueWords.add(word.lowercase())
      ac.tcCounts[frame.typeCode] = (ac.tcCounts[frame.typeCode] ?: 0) + 1

      frame.callsign?.let { ac.callsign = it }

      frame.altitudeFt?.let { ft ->
        if (ft in 1..60000) {
          ac.altitudes.add(AltPoint(capturedAt, ft, frame.typeCode))
          if (ac.altitudes.size > MAX_ALTITUDES) ac.altitudes.removeAt(0)
        }
      }

      frame.velocity?.let { v ->
        v.heading?.let { ac.heading = it }
        v.speed?.let {
          ac.airspeed = it
          ac.speedType = v.speedType
        }
        v.vs?.let {
          ac.verticalSpeed = it
          ac.vsSource = v.vsSource
        }
        v.gs?.let { ac.groundSpeed = it }
        v.track?.let { ac.track = it }
      }

      frame.status?.let { s ->
        if (s.subtype == 1L) {
          ac.squawk = s.squawk.ifBlank { null }
          ac.emergency = s.emergency
        }
      }

      frame.target?.let { t ->
        t.selAltFt?.let { ac.apAltitude = it }
        t.qnhMbar?.let { ac.qnh = it }
        t.selHeading?.let { ac.apHeading = it }
      }

      // CPR pairing: a position frame completes a pair with the opposite-parity
      // frame stored moments ago (same 10-second CPR window).
      frame.cpr?.let { cpr ->
        if (cpr.parity == 0L) {
          ac.evenWord = word
          ac.evenAtMs = capturedAt
        } else {
          ac.oddWord = word
          ac.oddAtMs = capturedAt
        }
        val withinWindow =
          kotlin.math.abs(capturedAt - ac.evenAtMs) <= CPR_WINDOW_MS &&
            kotlin.math.abs(capturedAt - ac.oddAtMs) <= CPR_WINDOW_MS
        if (withinWindow && ac.evenWord != null && ac.oddWord != null) {
          val (even, odd) = ac.evenWord!! to ac.oddWord!!
          Df17.globalPosition(even, odd)?.let { g ->
            // The newest frame of the pair defines the position.
            val newestIsEven = cpr.parity == 0L
            ac.position =
              LatLon(
                lat = if (newestIsEven) g.latEven else g.latOdd,
                lon = if (newestIsEven) g.lonEven else g.lonOdd,
                capturedAtMs = capturedAt,
              )
          }
        }
      }

      ac.recentFrames.addFirst(
        FrameView(capturedAt, frame.typeCode, summarize(frame), word),
      )
      while (ac.recentFrames.size > MAX_FRAMES_KEPT) ac.recentFrames.removeLast()

      publish(receivedAtMs)
      return true
    }

    override fun noteDumpEnd() {
      lastDumpAtMs = System.currentTimeMillis()
      newInBatch = 0
      publish(lastDumpAtMs!!)
    }

    override fun seed(
      restored: List<Aircraft>,
      knownWords: Map<String, Set<String>>,
    ) {
      for (ac in restored) {
        // The ingest collector waits for startup, so anything the fold already
        // knows is live state and always wins over the stored row.
        if (aircraftByIcao.containsKey(ac.icao)) continue
        val m =
          MutableAircraft(ac.icao).apply {
            callsign = ac.callsign
            firstSeenMs = ac.firstSeenMs
            lastSeenMs = ac.lastSeenMs
            lastSeenWallMs = ac.lastSeenWallMs
            boot = ac.boot
            frameCount = ac.frameCount
            ac.altitudes.forEach { altitudes.add(it) }
            heading = ac.heading
            airspeed = ac.airspeed
            speedType = ac.speedType
            verticalSpeed = ac.verticalSpeed
            vsSource = ac.vsSource
            groundSpeed = ac.groundSpeed
            track = ac.track
            squawk = ac.squawk
            emergency = ac.emergency
            apAltitude = ac.apAltitude
            qnh = ac.qnh
            apHeading = ac.apHeading
            position = ac.position
            uniqueWords.addAll(knownWords[ac.icao].orEmpty())
          }
        aircraftByIcao[ac.icao] = m
      }
      publish(System.currentTimeMillis())
    }

    override fun reset() {
      aircraftByIcao.clear()
      seenHashes.clear()
      packetRecords = 0
      noiseRecords = 0
      newInBatch = 0
      publish(System.currentTimeMillis())
    }

    override fun aircraft(icao: String): Aircraft? = _snapshot.value.aircraft.firstOrNull { it.icao == icao.uppercase() }

    private fun publish(atMs: Long?) {
      val list =
        aircraftByIcao.values
          .map { ac -> ac.toAircraft() }
          .sortedByDescending { a -> a.lastSeenMs }
      _snapshot.update {
        it.copy(
          aircraft = list,
          boardNowMs = list.maxOfOrNull { a -> a.lastSeenMs } ?: 0L,
          packetRecords = packetRecords,
          noiseRecords = noiseRecords,
          newSinceLastDump = newInBatch,
          lastDumpAtMs = atMs ?: it.lastDumpAtMs,
        )
      }
    }

    private fun MutableAircraft.toAircraft() =
      Aircraft(
        icao = icao,
        callsign = callsign,
        firstSeenMs = firstSeenMs,
        lastSeenMs = lastSeenMs,
        frameCount = frameCount,
        uniqueWords = uniqueWords.size,
        altitudes = altitudes.toList(),
        heading = heading,
        airspeed = airspeed,
        speedType = speedType,
        verticalSpeed = verticalSpeed,
        vsSource = vsSource,
        groundSpeed = groundSpeed,
        track = track,
        squawk = squawk,
        emergency = emergency,
        apAltitude = apAltitude,
        qnh = qnh,
        apHeading = apHeading,
        position = position,
        boot = boot,
        lastSeenWallMs = lastSeenWallMs,
        tcCounts = tcCounts.toMap(),
        recentFrames = recentFrames.toList(),
      )

    private fun summarize(frame: Df17.Frame): String = summarizeFrame(frame)

    private fun fnv1a(s: String): Long {
      var hash = 0xcbf29ce48422232UL
      for (b in s.toByteArray(Charsets.UTF_8)) {
        hash = hash xor (b.toULong() and 0xFFUL)
        hash *= 0x100000001b3UL
      }
      return hash.toLong()
    }

    private companion object {
      const val MAX_SEEN = 50_000
      const val MAX_ALTITUDES = 400
      const val MAX_FRAMES_KEPT = 30
      const val CPR_WINDOW_MS = 10_000L
    }
  }
