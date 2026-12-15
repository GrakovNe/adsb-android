package org.grakovne.adsb.traffic

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.grakovne.adsb.channel.receiver.SxEvent
import org.grakovne.adsb.channel.receiver.SxLogRecord
import org.grakovne.adsb.channel.receiver.SxStatus
import org.grakovne.adsb.persistence.AdsbDatabase
import org.grakovne.adsb.persistence.entity.AircraftEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The full ingest path on a real database: channel events in, rows out, replays
 * deduped, restarts seeded, watch hits fired. Uses the book's CPR pair
 * (8D40621D… even/odd near Amsterdam) so position resolution is exercised too.
 */
@RunWith(AndroidJUnit4::class)
class TrafficRepositoryIntegrationTest {
  private val json = Json { ignoreUnknownKeys = true }

  private lateinit var db: AdsbDatabase
  private lateinit var scope: CoroutineScope
  private lateinit var repo: TrafficRepository

  // The book's TC11 pair: even frame at capture 1000, odd frame 1120 ms later.
  private val evenWord = "8D40621D58C382D690C8AC2863A7"
  private val oddWord = "8D40621D58C386435CC412692AD6"

  private fun recordJson(
    block: Long,
    captureMs: Long,
    df17: String?,
  ): String =
    buildString {
      append("""{"boot":"e259ca91","block":$block,"uptime_ms":$captureMs,"capture_ms":[$captureMs,$captureMs]""")
      if (df17 != null) append(""","df17":"$df17"""")
      append("}")
    }

  private fun observation(
    block: Long,
    captureMs: Long,
    df17: String?,
    boardNow: Long? = null,
  ): SxEvent.Observation {
    val payload = recordJson(block, captureMs, df17)
    val record = json.decodeFromString<SxLogRecord>(payload)
    return SxEvent.Observation(record, "SXOBS $captureMs $payload", boardNow, System.currentTimeMillis())
  }

  @Before
  fun setUp() {
    db =
      Room
        .inMemoryDatabaseBuilder(
          InstrumentationRegistry.getInstrumentation().targetContext,
          AdsbDatabase::class.java,
        ).allowMainThreadQueries()
        .build()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    repo = TrafficRepository(scope, db, TrafficStoreImpl(), BoardClock())
    repo.onCreate()
  }

  @After
  fun tearDown() {
    runBlocking {
      repo.onDestroy()
      scope.cancel()
      db.close()
    }
  }

  private suspend fun awaitPersisted(
    timeoutMs: Long = 5_000,
    check: suspend () -> Boolean,
  ) {
    withTimeout(timeoutMs) {
      while (!check()) delay(10)
    }
  }

  private suspend fun ingestPair() {
    repo.ingestEvent(observation(block = 1, captureMs = 1000, df17 = evenWord, boardNow = 5000))
    repo.ingestEvent(observation(block = 2, captureMs = 2120, df17 = oddWord, boardNow = 5000))
  }

  @Test
  fun packetPairPersistsFramesAircraftAndResolvedPosition() =
    runBlocking {
      ingestPair()

      awaitPersisted { db.frameDao().count() == 2 }
      awaitPersisted { db.aircraftDao().get("40621D") != null }

      val aircraft = db.aircraftDao().get("40621D")!!
      assertEquals(2, aircraft.frameCount)
      assertEquals(2, aircraft.uniqueWords)
      assertEquals(38000L, aircraft.altitudeFt)
      assertNotNull(aircraft.lat) // CPR pair resolved to the book position

      // The wall estimate comes from the board-now anchor on the SXOBS prefix.
      assertTrue(aircraft.lastSeenWallMs > 0)

      awaitPersisted { db.positionDao().count() >= 1 }
      val trail = db.positionDao().observeTrail("40621D", 10).first()
      assertEquals(1, trail.size)
      // The fold keeps the newest frame of the pair, which is the odd one here;
      // the book's even-frame position anchors the pair itself.
      val expected =
        org.grakovne.adsb.adsb.Df17
          .globalPosition(evenWord, oddWord)!!
      assertEquals(expected.latOdd, trail[0].lat, 1e-9)
      assertEquals(expected.lonOdd, trail[0].lon, 1e-9)
      assertEquals(52.2572, expected.latEven, 0.0001)
      assertEquals(3.9194, expected.lonEven, 0.0001)
    }

  @Test
  fun replayedJournalRecordsDoNotDuplicateAnything() =
    runBlocking {
      ingestPair()
      awaitPersisted { db.frameDao().count() == 2 }

      // The board replays its whole journal after a reconnect: same records again.
      ingestPair()
      delay(300)

      assertEquals(2, db.frameDao().count())
      assertEquals(2, db.aircraftDao().get("40621D")!!.frameCount)
    }

  @Test
  fun noiseRecordsAreCountedButNeverPersisted() =
    runBlocking {
      val noise =
        SxEvent.Observation(
          record = json.decodeFromString("""{"boot":"e259ca91","block":9,"raw":"bdc0bcb9"}"""),
          raw = "noise",
          boardNowMs = 900,
          receivedAtMs = System.currentTimeMillis(),
        )
      repo.ingestEvent(noise)
      delay(300)

      assertEquals(0, db.frameDao().count())
      assertEquals(0, db.aircraftDao().count())
      assertEquals(1, repo.traffic.value.noiseRecords)
    }

  @Test
  fun watchHitsFireOnlyForWatchedAircraft() =
    runBlocking {
      val hits = mutableListOf<WatchHit>()
      val job: Job =
        scope.launch {
          repo.watchHits.collect { hits.add(it) }
        }
      delay(100) // let the collector subscribe

      repo.setWatched("40621D", null, watched = true)
      awaitPersisted { db.subscriptionDao().get("40621D") != null }
      delay(100) // let the watched-set flow catch up with the row

      ingestPair()
      // Both words of the pair hit; clear only after both have landed, or the
      // second one arrives after the clear and looks like a stray.
      awaitPersisted { hits.size >= 2 }

      assertEquals("40621D", hits.first().icao)
      assertTrue(hits.all { it.icao == "40621D" })

      // Unwatched aircraft produce no hits.
      hits.clear()
      repo.setWatched("40621D", null, watched = false)
      awaitPersisted { db.subscriptionDao().get("40621D") == null }
      repo.ingestEvent(
        observation(
          block = 3,
          captureMs = 3000,
          df17 = "8D4840D6202CC371C32CE0576098",
          boardNow = 5000,
        ),
      )
      delay(300)
      assertTrue(hits.isEmpty())
      job.cancel()
    }

  @Test
  fun restartSeedsTheFoldFromTheDatabase() =
    runBlocking {
      ingestPair()
      // Wait for BOTH frames, not just the row: the first persist batch may
      // land with only the first frame and upsert frameCount again later.
      awaitPersisted { db.aircraftDao().get("40621D")?.frameCount == 2 }

      // A fresh process: new fold, new clock, same database.
      val repo2 = TrafficRepository(scope, db, TrafficStoreImpl(), BoardClock())
      repo2.onCreate()
      repo2.awaitStartup()

      val restored =
        withTimeout(5_000) {
          while (repo2.traffic.value.aircraft
              .isEmpty()
          ) {
            delay(10)
          }
          repo2.traffic.value
        }
      val ac = restored.aircraft.first { it.icao == "40621D" }
      assertEquals(2, ac.frameCount)
      assertEquals(38000L, ac.altitudes.last().ft)
      assertNotNull(ac.position)
      repo2.onDestroy()
    }

  @Test
  fun firstStatusForABootKeepsTheAnchorTheLiveStreamProved() =
    runBlocking {
      // The board may tee live SXOBS before its status answer arrives; the first
      // signal for this boot must not drop the anchor those lines proved.
      repo.ingestEvent(observation(block = 1, captureMs = 1000, df17 = evenWord, boardNow = 5000))
      val wallBefore =
        withTimeout(5_000) {
          while (repo.traffic.value.aircraft
              .isEmpty()
          ) {
            delay(10)
          }
          repo.traffic.value.aircraft
            .first()
            .lastSeenWallMs
        }
      assertTrue(wallBefore > 0)

      repo.ingestEvent(
        SxEvent.Status(
          SxStatus(bootId = "e259ca91", fields = emptyMap(), receivedAtMs = System.currentTimeMillis()),
        ),
      )
      delay(300)

      assertEquals(
        wallBefore,
        repo.traffic.value.aircraft
          .first { it.icao == "40621D" }
          .lastSeenWallMs,
      )
    }

  @Test
  fun dumpEndNeverClaimsAStaleJournalCaptureIsNow() =
    runBlocking {
      // Quiet RF: the boot is known, the replay carries current-boot frames but
      // no board-now line. Stamping the journal's newest capture as "now" at
      // SXEND would pin every age at zero until the next live line arrives.
      repo.ingestEvent(
        SxEvent.Status(SxStatus(bootId = "e259ca91", fields = emptyMap(), receivedAtMs = System.currentTimeMillis())),
      )
      repo.ingestEvent(observation(block = 1, captureMs = 1000, df17 = evenWord))
      repo.ingestEvent(SxEvent.DumpEnd)
      delay(300)

      assertEquals(
        0L,
        repo.traffic.value.aircraft
          .first { it.icao == "40621D" }
          .lastSeenWallMs,
      )
    }

  @Test
  fun aStoredWallFromABrokenAnchorNeverOutranksAFreshClockBridge() =
    runBlocking {
      // A wall persisted through a broken anchor sits in the database as
      // "now"; after a restart it must not outrun the anchor's truthful
      // estimate for the same boot, or the age pins at zero forever.
      db
        .aircraftDao()
        .upsert(
          AircraftEntity(
            icao = "AAA111",
            firstSeenMs = 1000,
            lastSeenMs = 1000,
            lastSeenWallMs = System.currentTimeMillis() + 3_600_000,
            frameCount = 1,
            boot = "e259ca91",
          ),
        )

      val repo2 = TrafficRepository(scope, db, TrafficStoreImpl(), BoardClock())
      repo2.onCreate()
      repo2.awaitStartup()

      // An unrelated live frame sets the clock bridge for the same boot.
      repo2.ingestEvent(observation(block = 77, captureMs = 5000, df17 = evenWord, boardNow = 5000))
      val ac =
        withTimeout(5_000) {
          while (repo2.traffic.value.aircraft
              .none { it.icao == "AAA111" }
          ) {
            delay(10)
          }
          repo2.traffic.value.aircraft
            .first { it.icao == "AAA111" }
        }

      val now = System.currentTimeMillis()
      // The anchor maps capture 1000 against board-now 5000: ~4 s ago, never future.
      assertTrue(ac.lastSeenWallMs in (now - 6_000)..now)
      repo2.onDestroy()
    }

  @Test
  fun clearTrafficWipesObservedDataButKeepsTheWatchlist() =
    runBlocking {
      repo.setWatched("40621D", null, watched = true)
      awaitPersisted { db.subscriptionDao().get("40621D") != null }
      ingestPair()
      awaitPersisted { db.frameDao().count() == 2 }

      repo.clearTraffic()

      assertEquals(0, db.frameDao().count())
      assertEquals(0, db.aircraftDao().count())
      assertEquals(0, db.positionDao().count())
      assertNotNull(db.subscriptionDao().get("40621D"))
      // The traffic StateFlow propagates through stateIn asynchronously.
      withTimeout(5_000) {
        while (repo.traffic.value.aircraft
            .isNotEmpty()
        ) {
          delay(10)
        }
      }
      assertTrue(
        repo.traffic.value.aircraft
          .isEmpty(),
      )
    }

  @Test
  fun detailFlowExposesLiveStateAndStoredTrails() =
    runBlocking {
      ingestPair()
      awaitPersisted { db.frameDao().count() == 2 && db.positionDao().count() == 1 }

      val detail =
        withTimeout(5_000) {
          var result: AircraftDetail? = null
          while (result == null || result.recentFrames.size < 2) {
            repo.observeDetail("40621D").first().let { emitted -> result = emitted }
            if (result == null || result.recentFrames.size < 2) delay(50)
          }
          result
        }

      assertNotNull(detail.live)
      assertEquals("40621D", detail.live!!.icao)
      assertEquals(2, detail.recentFrames.size)
      assertEquals(1, detail.positionTrail.size)
    }
}
