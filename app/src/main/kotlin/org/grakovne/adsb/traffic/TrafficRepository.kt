package org.grakovne.adsb.traffic

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.grakovne.adsb.BuildConfig
import org.grakovne.adsb.adsb.Df17
import org.grakovne.adsb.channel.receiver.SxEvent
import org.grakovne.adsb.channel.receiver.SxLogRecord
import org.grakovne.adsb.common.AppScope
import org.grakovne.adsb.common.RunningComponent
import org.grakovne.adsb.export.DumpBuilder
import org.grakovne.adsb.export.DumpInput
import org.grakovne.adsb.persistence.AdsbDatabase
import org.grakovne.adsb.persistence.dao.AircraftDao
import org.grakovne.adsb.persistence.dao.FrameDao
import org.grakovne.adsb.persistence.dao.FrameTotals
import org.grakovne.adsb.persistence.dao.HourBucket
import org.grakovne.adsb.persistence.dao.IcaoCount
import org.grakovne.adsb.persistence.dao.PositionDao
import org.grakovne.adsb.persistence.dao.SubscriptionDao
import org.grakovne.adsb.persistence.dao.TypeCount
import org.grakovne.adsb.persistence.entity.AircraftEntity
import org.grakovne.adsb.persistence.entity.FrameEntity
import org.grakovne.adsb.persistence.entity.PositionEntity
import org.grakovne.adsb.persistence.entity.SubscriptionEntity
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** A frame arrived for a flight the user watches — the notification source. */
data class WatchHit(
  val icao: String,
  val callsign: String?,
  val altitudeFt: Long?,
  val capturedMs: Long,
  val wallMs: Long,
)

/** Everything the aircraft detail screen shows: live fold state plus stored trails. */
data class AircraftDetail(
  val live: Aircraft?,
  val recentFrames: List<FrameEntity>,
  val altitudeTrail: List<FrameEntity>,
  val positionTrail: List<PositionEntity>,
)

/** Aggregated reception statistics for the stats screen. */
data class StatsSnapshot(
  val totals: FrameTotals,
  val hourBuckets: List<HourBucket>,
  val typeMix: List<TypeCount>,
  val topAircraft: List<IcaoCount>,
  val sessionPackets: Int,
  val sessionNoise: Int,
  val lastDumpAtMs: Long?,
) {
  companion object {
    fun empty() =
      StatsSnapshot(
        totals = FrameTotals(0, 0),
        hourBuckets = emptyList(),
        typeMix = emptyList(),
        topAircraft = emptyList(),
        sessionPackets = 0,
        sessionNoise = 0,
        lastDumpAtMs = null,
      )
  }
}

/** Raw material for the JSON dump export. */
data class ExportData(
  val aircraft: List<AircraftEntity>,
  val frames: List<FrameEntity>,
  val positions: List<PositionEntity>,
  val subscriptions: List<SubscriptionEntity>,
)

private class PersistItem(
  val aircraft: Aircraft,
  val wallMs: Long,
  val frame: FrameEntity?,
  val position: PositionEntity?,
  // Stamped at construction under foldLock: items enqueued before a clear are
  // skipped after it, items enqueued after it insert. Sampling at batch time
  // instead let an in-flight item look current and resurrect wiped rows.
  val generation: Long,
)

/**
 * The single writer between the receiver channel and the database.
 *
 * Concurrency model (one place to audit):
 * - [ingestEvent] runs on the ingest collector (Dispatchers.IO); seed and clear
 *   touch the fold from other coroutines, so fold mutations serialise on
 *   [foldLock], which is never held across the persist-queue send.
 * - Every database mutation happens inside [dbLock]: the batched persist loop,
 *   pruning, seeding and clear-all serialize on it. The board journal is the durable
 *   source of truth, so a lost persist batch is healed by the next dump backfill.
 * - Dedupe is the frames table's `(boot, block)` unique key, checked before the fold
 *   sees a record; the fold's in-memory hash set is only a same-session fast path.
 * - Wall-clock estimates come from the (boardNow, wallMs) anchor: current-boot
 *   captures map onto the phone clock through it; older boots have no shared epoch
 *   and are flagged stale instead of being given a fabricated time. The list sorts
 *   by the estimate so aircraft from different receiver boots interleave by real
 *   time, not by two unrelated monotonic clocks.
 */
@Singleton
class TrafficRepository
  @Inject
  constructor(
    @AppScope private val scope: CoroutineScope,
    private val database: AdsbDatabase,
    private val fold: TrafficStoreImpl,
    private val clock: BoardClock,
  ) : RunningComponent {
    private val aircraftDao: AircraftDao = database.aircraftDao()
    private val frameDao: FrameDao = database.frameDao()
    private val positionDao: PositionDao = database.positionDao()
    private val subscriptionDao: SubscriptionDao = database.subscriptionDao()

    private val dbLock = Mutex()

    // Bumped by clearTraffic: a batch received before the wipe must not
    // insert after it, or wiped aircraft resurrect in the database.
    private var persistGeneration = 0L

    // Ingest runs on IO now; clear/seed must not mutate the fold underneath it.
    private val foldLock = Mutex()
    private val persistQueue = Channel<PersistItem>(PERSIST_QUEUE_CAPACITY)

    private val latestBoardNow = MutableStateFlow<Long?>(null)

    /** The boot id the board announces for itself right now (Ready/Status/Clock). */
    private val currentBoot = MutableStateFlow<String?>(null)

    /** Last (boardNow, wallMs) anchor pair, once the phone clock met the board clock. */
    private val anchor = MutableStateFlow<Pair<Long, Long>?>(null)
    private var dumpMaxCaptureMs = 0L

    private val _watchHits = MutableSharedFlow<WatchHit>(extraBufferCapacity = 32)
    val watchHits: SharedFlow<WatchHit> = _watchHits.asSharedFlow()

    val watchlist: StateFlow<List<SubscriptionEntity>> =
      subscriptionDao
        .observeAll()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val watchedIcaos: StateFlow<Set<String>> =
      subscriptionDao
        .observeIcaos()
        .map { it.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** The traffic list: fold state plus watch flags, sorted by estimated wall time. */
    val traffic: StateFlow<TrafficSnapshot> =
      combine(fold.snapshot, latestBoardNow, watchedIcaos, currentBoot, anchor) {
        snap,
        boardNow,
        watched,
        boot,
        anchorPair,
        ->
        snap.copy(
          boardNowMs = boardNow ?: snap.boardNowMs,
          aircraft =
            snap.aircraft
              .map { ac ->
                val stale = ac.boot != null && boot != null && ac.boot != boot
                // Current-boot captures map onto the phone clock through the anchor;
                // older boots have no shared epoch, so they keep only a stored wall.
                val computedWall =
                  if (!stale && anchorPair != null && ac.lastSeenMs > 0) {
                    anchorPair.second - (anchorPair.first - ac.lastSeenMs)
                  } else {
                    0L
                  }
                ac.copy(
                  watched = ac.icao in watched,
                  lastSeenWallMs = wallOf(ac, anchorPair),
                  sessionStale = stale && wallOf(ac, anchorPair) == 0L,
                )
              }.sortedWith(
                compareByDescending<Aircraft> { it.lastSeenWallMs }
                  .thenByDescending { it.lastSeenMs },
              ),
        )
      }.stateIn(scope, SharingStarted.Eagerly, fold.snapshot.value)

    private fun wallOf(
      ac: Aircraft,
      anchorPair: Pair<Long, Long>?,
    ): Long {
      val stale = ac.boot != null && currentBoot.value != null && ac.boot != currentBoot.value
      if (stale) return ac.lastSeenWallMs
      val computed =
        if (anchorPair != null && ac.lastSeenMs > 0) {
          anchorPair.second - (anchorPair.first - ac.lastSeenMs)
        } else {
          0L
        }
      return maxOf(ac.lastSeenWallMs, computed)
    }

    private var startupJob: Job? = null
    private var persistJob: Job? = null
    private var started = false

    override fun onCreate() {
      if (started) return
      started = true
      startupJob =
        scope.launch {
          seedFromDatabase()
          prune()
        }
      persistJob =
        scope.launch {
          // A dead loop freezes ingest forever (the queue suspends when
          // full), so restart it instead of giving up after one failure.
          var backoff = 1_000L
          while (coroutineContext.isActive) {
            val failure = runCatching { persistLoop() }.exceptionOrNull() ?: break
            if (failure is CancellationException || failure is ClosedReceiveChannelException) break
            Timber.e(failure, "persist loop died; restarting in $backoff ms")
            delay(backoff)
            // A loop that dies on the same fault must not spin at 1 Hz.
            backoff = minOf(30_000L, backoff * 2)
          }
        }
    }

    override fun onDestroy() {
      startupJob?.cancel()
      persistJob?.cancel()
      persistQueue.close()
      started = false
    }

    /** The ingest collector waits on this so seeding always precedes live records. */
    suspend fun awaitStartup() {
      startupJob?.join()
    }

    // ------------------------------------------------------------- ingest

    /**
     * A boot id the repository has not seen means the board rebooted: the
     * monotonic epoch restarted, so the old clock anchor must go or every new
     * capture converts to a negative wall time.
     */
    private fun noteBoot(bootId: String?) {
      if (bootId.isNullOrEmpty()) return
      if (currentBoot.value == bootId) return
      currentBoot.value = bootId
      clock.resetForBoot()
      anchor.value = null
      latestBoardNow.value = null
      dumpMaxCaptureMs = 0
    }

    suspend fun ingestEvent(event: SxEvent) {
      when (event) {
        is SxEvent.Observation -> {
          ingestObservation(event)
        }

        is SxEvent.Clock -> {
          noteBoot(event.clock.bootId)
          clock.note(event.clock.nowMs, event.clock.receivedAtMs)
          anchor.value = event.clock.nowMs to event.clock.receivedAtMs
          latestBoardNow.value = event.clock.nowMs
        }

        is SxEvent.Ready -> {
          noteBoot(event.ready.bootId)
        }

        is SxEvent.Status -> {
          noteBoot(event.status.bootId)
        }

        is SxEvent.DumpEnd -> {
          fold.noteDumpEnd()
          anchorFromDump()
        }

        else -> {
          Unit
        }
      }
    }

    private suspend fun ingestObservation(event: SxEvent.Observation) {
      val record = event.record
      event.boardNowMs?.let {
        clock.note(it, event.receivedAtMs)
        anchor.value = it to event.receivedAtMs
        latestBoardNow.value = it
      }
      val captured = record.captureMsValue
      // The journal spans boots and the dump replays them mixed; only the
      // current boot's captures may raise the anchor candidate. Under foldLock
      // so clearTraffic's reset cannot be overwritten by a pre-wipe capture.
      foldLock.withLock {
        if (captured != null && record.boot == currentBoot.value && captured > dumpMaxCaptureMs) {
          dumpMaxCaptureMs = captured
        }
      }

      val word = record.df17
      val boot = record.boot
      val block = record.block

      if (word != null && word.length == 28 && boot != null && block != null) {
        ingestPacket(event, record, word, boot, block, captured)
        return
      }
      // Noise, DF11-only or malformed: the fold counts it, the board journal keeps truth.
      foldLock.withLock { fold.ingest(record, event.raw, event.receivedAtMs) }
    }

    private suspend fun ingestPacket(
      event: SxEvent.Observation,
      record: SxLogRecord,
      word: String,
      boot: String,
      block: Long,
      captured: Long?,
    ) {
      if (frameDao.exists(boot, block) > 0) return // journal replay of a stored frame

      // The fold mutation and the persist item are built together under the
      // fold lock; the queue send happens outside it, or a full queue would
      // hold the lock and deadlock against clearTraffic.
      val item =
        foldLock.withLock {
          if (!fold.ingest(record, event.raw, event.receivedAtMs)) return@withLock null
          val frame = Df17.decode(word) ?: return@withLock null
          val ac = fold.aircraft(frame.icao) ?: return@withLock null
          val wall = clock.wallFor(captured) ?: 0L
          PersistItem(
            aircraft = ac,
            wallMs = wall,
            generation = persistGeneration,
            frame =
              FrameEntity(
                icao = frame.icao,
                boot = boot,
                block = block,
                capturedMs = captured ?: 0L,
                wallMs = wall,
                typeCode = frame.typeCode,
                word = word.lowercase(),
                summary = summarizeFrame(frame),
                altitudeFt = frame.altitudeFt,
                gsKt = frame.velocity?.gs,
                vsFpm = frame.velocity?.vs,
              ),
            position =
              ac.position
                ?.takeIf { captured != null && it.capturedAtMs == captured }
                ?.let {
                  PositionEntity(icao = frame.icao, capturedMs = captured!!, wallMs = wall, lat = it.lat, lon = it.lon)
                },
          )
        }
      if (item == null) return

      // suspend, not trySend: a full queue must slow ingest, not drop frames.
      persistQueue.send(item)

      val hitFrame = item.frame ?: return
      if (watchedIcaos.value.contains(hitFrame.icao) && hitIsFresh(boot, captured)) {
        _watchHits.tryEmit(
          WatchHit(hitFrame.icao, item.aircraft.callsign, hitFrame.altitudeFt, captured ?: 0L, item.wallMs),
        )
      }
    }

    /**
     * A replayed journal record is hours old; notifying "detected" for it would
     * be a lie. Provable staleness (older boot, or far behind the board now)
     * suppresses the hit; an unanchored first dump stays eligible.
     */
    private fun hitIsFresh(
      boot: String,
      captured: Long?,
    ): Boolean {
      if (currentBoot.value != null && boot != currentBoot.value) return false
      val boardNow = latestBoardNow.value
      if (boardNow == null || captured == null) return true
      return boardNow - captured <= STALE_HIT_MS
    }

    /** A dump replays the whole journal; its newest capture is a decent clock anchor. */
    private fun anchorFromDump() {
      if (clock.isAnchored || dumpMaxCaptureMs <= 0) return
      clock.note(dumpMaxCaptureMs, System.currentTimeMillis())
      anchor.value = dumpMaxCaptureMs to System.currentTimeMillis()
      latestBoardNow.value = dumpMaxCaptureMs
    }

    // ------------------------------------------------------------- persist

    private suspend fun persistLoop() {
      var persisted = 0
      while (true) {
        val batch = ArrayList<PersistItem>(MAX_BATCH)
        batch.add(persistQueue.receive())
        while (batch.size < MAX_BATCH) {
          batch.add(persistQueue.tryReceive().getOrNull() ?: break)
        }
        dbLock.withLock {
          val live = batch.filter { it.generation == persistGeneration }
          if (live.isEmpty()) return@withLock
          database.withTransaction {
            live.mapNotNull { it.frame }.let { if (it.isNotEmpty()) frameDao.insertAll(it) }
            live.mapNotNull { it.position }.let { if (it.isNotEmpty()) positionDao.insertAll(it) }
            live.groupBy { it.aircraft.icao }.values.forEach { group ->
              aircraftDao.upsert(group.last().toEntity())
            }
          }
        }
        persisted += batch.size
        if (persisted >= PRUNE_EVERY) {
          persisted = 0
          prune()
        }
      }
    }

    // ------------------------------------------------------------- watchlist

    suspend fun setWatched(
      icao: String,
      callsign: String?,
      watched: Boolean,
    ) = dbLock.withLock {
      if (watched) {
        subscriptionDao.upsert(
          SubscriptionEntity(icao = icao.uppercase(), callsign = callsign, addedAtWallMs = System.currentTimeMillis()),
        )
      } else {
        subscriptionDao.delete(icao.uppercase())
      }
    }

    // ------------------------------------------------------------- queries

    fun observeDetail(icao: String): Flow<AircraftDetail> =
      combine(
        fold.snapshot.map { snap -> snap.aircraft.firstOrNull { it.icao == icao } },
        frameDao.observeRecent(icao, 100),
        frameDao.observeAltitudeTrail(icao, 500),
        positionDao.observeTrail(icao, 300),
        watchedIcaos,
      ) { live, recent, altitude, trail, watched ->
        // The fold carries no watch state; merge it here so the detail
        // screen's star reflects (and can toggle) the subscription. The
        // trail queries return newest-first, so reverse to chronological.
        AircraftDetail(
          live?.copy(watched = live.icao in watched),
          recent,
          altitude.reversed(),
          trail.reversed(),
        )
      }

    fun observeStats(): Flow<StatsSnapshot> =
      combine(
        frameDao.observeTotals(),
        frameDao.observeHourBuckets(),
        frameDao.observeTypeMix(),
        frameDao.observeTopAircraft(),
        fold.snapshot,
      ) { totals, hours, mix, top, snap ->
        StatsSnapshot(
          totals = totals,
          hourBuckets = hours,
          typeMix = mix,
          topAircraft = top,
          sessionPackets = snap.packetRecords,
          sessionNoise = snap.noiseRecords,
          lastDumpAtMs = snap.lastDumpAtMs,
        )
      }

    suspend fun collectExportData(): ExportData =
      dbLock.withLock {
        ExportData(
          aircraft = aircraftDao.getAll(),
          frames = frameDao.getAll(),
          positions = positionDao.getAll(),
          subscriptions = subscriptionDao.getAll(),
        )
      }

    /** Chronological trail; the DAO query is newest-first so LIMIT keeps recent rows. */
    fun observePositionTrail(
      icao: String,
      limit: Int = 300,
    ): Flow<List<PositionEntity>> = positionDao.observeTrail(icao, limit).map { it.reversed() }

    /** Full JSON dump of everything stored; receiver context comes from the caller. */
    suspend fun buildDumpJson(
      receiverHost: String?,
      receiverPort: Int?,
      receiverBootId: String?,
      receiverStatus: Map<String, String>?,
    ): String {
      val data = collectExportData()
      val snap = fold.snapshot.value
      return DumpBuilder.build(
        DumpInput(
          appVersion = BuildConfig.VERSION_NAME,
          exportedAtMs = System.currentTimeMillis(),
          sessionPackets = snap.packetRecords,
          sessionNoise = snap.noiseRecords,
          lastDumpAtMs = snap.lastDumpAtMs,
          receiverHost = receiverHost,
          receiverPort = receiverPort,
          receiverBootId = receiverBootId,
          receiverStatus = receiverStatus,
          aircraft = data.aircraft,
          frames = data.frames,
          positions = data.positions,
          subscriptions = data.subscriptions,
          watchedIcaos = subscriptionDao.getAll().map { it.icao }.toSet(),
        ),
      )
    }

    /** One aircraft's JSON slice for the share sheet, or null when unknown. */
    suspend fun buildAircraftExport(icao: String): String? {
      val data = collectExportData()
      val snap = fold.snapshot.value
      return DumpBuilder.buildAircraft(
        DumpInput(
          appVersion = BuildConfig.VERSION_NAME,
          exportedAtMs = System.currentTimeMillis(),
          sessionPackets = snap.packetRecords,
          sessionNoise = snap.noiseRecords,
          lastDumpAtMs = snap.lastDumpAtMs,
          receiverHost = null,
          receiverPort = null,
          receiverBootId = null,
          receiverStatus = null,
          aircraft = data.aircraft,
          frames = data.frames,
          positions = data.positions,
          subscriptions = data.subscriptions,
          watchedIcaos = subscriptionDao.getAll().map { it.icao }.toSet(),
        ),
        icao,
      )
    }

    /** Wipes observed traffic; the watchlist survives and the board journal refills. */
    suspend fun clearTraffic() {
      dbLock.withLock {
        // Drop pending writes first so nothing re-inserts what we delete.
        while (persistQueue.tryReceive().isSuccess) {
          Unit
        }
        frameDao.deleteAll()
        positionDao.deleteAll()
        aircraftDao.deleteAll()
        // The bump shares foldLock with the stamping in ingestPacket, so a
        // batch built before the wipe is always old-generation.
        foldLock.withLock {
          persistGeneration++
          fold.reset()
          dumpMaxCaptureMs = 0
        }
      }
    }

    // ------------------------------------------------------------- maintenance

    private suspend fun seedFromDatabase() {
      val rows = aircraftDao.getAll()
      if (rows.isEmpty()) return
      val knownWords = frameDao.icaoWordPairs().groupBy({ it.icao }, { it.word }).mapValues { it.value.toSet() }
      foldLock.withLock { fold.seed(rows.map { it.toDomain() }, knownWords) }
    }

    private suspend fun prune() {
      dbLock.withLock {
        frameDao.pruneGlobal(MAX_FRAMES_TOTAL)
        positionDao.pruneGlobal(MAX_POSITIONS_TOTAL)
        frameDao.icaosExceeding(MAX_FRAMES_PER_AIRCRAFT).forEach {
          frameDao.pruneForIcao(it, MAX_FRAMES_PER_AIRCRAFT)
        }
        positionDao.icaosExceeding(MAX_POSITIONS_PER_AIRCRAFT).forEach {
          positionDao.pruneForIcao(it, MAX_POSITIONS_PER_AIRCRAFT)
        }
        pruneStaleAircraft()
      }
    }

    private suspend fun pruneStaleAircraft() {
      val cutoff = System.currentTimeMillis() - MAX_AGE_MS
      val watched = subscriptionDao.getAll().map { it.icao }.toSet()
      val boot = currentBoot.value
      aircraftDao.getAll().forEach { row ->
        // Rows that never got a wall estimate are only prunable when they also
        // belong to a boot that is no longer current.
        val stale =
          row.lastSeenWallMs in 1 until cutoff ||
            (row.lastSeenWallMs == 0L && row.boot != null && boot != null && row.boot != boot)
        if (stale && row.icao !in watched) {
          aircraftDao.delete(row.icao)
          frameDao.deleteForIcao(row.icao)
          positionDao.deleteForIcao(row.icao)
        }
      }
    }

    // ------------------------------------------------------------- mapping

    private fun PersistItem.toEntity(): AircraftEntity =
      AircraftEntity(
        icao = aircraft.icao,
        callsign = aircraft.callsign,
        firstSeenMs = aircraft.firstSeenMs,
        lastSeenMs = aircraft.lastSeenMs,
        lastSeenWallMs = wallMs,
        frameCount = aircraft.frameCount,
        uniqueWords = aircraft.uniqueWords,
        altitudeFt = aircraft.altitudes.lastOrNull()?.ft,
        headingDeg = aircraft.heading,
        airspeedKt = aircraft.airspeed,
        speedType = aircraft.speedType,
        vsFpm = aircraft.verticalSpeed,
        vsSource = aircraft.vsSource,
        gsKt = aircraft.groundSpeed,
        trackDeg = aircraft.track,
        squawk = aircraft.squawk,
        emergency = aircraft.emergency,
        apAltitudeFt = aircraft.apAltitude,
        qnhMbar = aircraft.qnh,
        apHeadingDeg = aircraft.apHeading,
        boot = aircraft.boot,
        lat = aircraft.position?.lat,
        lon = aircraft.position?.lon,
        posCapturedMs = aircraft.position?.capturedAtMs,
      )

    private fun AircraftEntity.toDomain(): Aircraft =
      Aircraft(
        icao = icao,
        callsign = callsign,
        firstSeenMs = firstSeenMs,
        lastSeenMs = lastSeenMs,
        frameCount = frameCount,
        uniqueWords = uniqueWords,
        altitudes =
          altitudeFt
            ?.let { listOf(AltPoint(lastSeenMs, it, 0L)) }
            .orEmpty(),
        heading = headingDeg,
        airspeed = airspeedKt,
        speedType = speedType,
        verticalSpeed = vsFpm,
        vsSource = vsSource,
        groundSpeed = gsKt,
        track = trackDeg,
        squawk = squawk,
        emergency = emergency,
        apAltitude = apAltitudeFt,
        qnh = qnhMbar,
        apHeading = apHeadingDeg,
        position =
          lat
            ?.let { la -> lon?.let { lo -> LatLon(la, lo, posCapturedMs ?: 0L) } },
        boot = boot,
        lastSeenWallMs = lastSeenWallMs,
      )

    private companion object {
      const val STALE_HIT_MS = 15 * 60 * 1000L
      const val MAX_BATCH = 500
      const val PERSIST_QUEUE_CAPACITY = 10_000
      const val PRUNE_EVERY = 1_000
      const val MAX_FRAMES_TOTAL = 20_000
      const val MAX_POSITIONS_TOTAL = 20_000
      const val MAX_FRAMES_PER_AIRCRAFT = 500
      const val MAX_POSITIONS_PER_AIRCRAFT = 300
      const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    }
  }
