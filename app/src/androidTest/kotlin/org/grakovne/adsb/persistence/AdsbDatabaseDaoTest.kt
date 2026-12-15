package org.grakovne.adsb.persistence

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.grakovne.adsb.persistence.entity.AircraftEntity
import org.grakovne.adsb.persistence.entity.FrameEntity
import org.grakovne.adsb.persistence.entity.PositionEntity
import org.grakovne.adsb.persistence.entity.SubscriptionEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * DAO behaviour the app depends on: replay-proof frame inserts, position dedupe,
 * aggregate shapes for the stats screen, and the pruning queries that keep the
 * database bounded. Runs on JUnit4 (instrumentation), not the JVM JUnit5 suite.
 */
class AdsbDatabaseDaoTest {
  private lateinit var db: AdsbDatabase

  @Before
  fun setUp() {
    db =
      Room
        .inMemoryDatabaseBuilder(
          InstrumentationRegistry.getInstrumentation().targetContext,
          AdsbDatabase::class.java,
        ).allowMainThreadQueries()
        .build()
  }

  @After
  fun tearDown() {
    db.close()
  }

  private fun frame(
    icao: String = "ABC123",
    boot: String = "e259ca91",
    block: Long,
    capturedMs: Long = block,
    wallMs: Long = 1_700_000_000_000L + block,
    typeCode: Long = 11,
    altitudeFt: Long? = 10_000L,
  ) = FrameEntity(
    icao = icao,
    boot = boot,
    block = block,
    capturedMs = capturedMs,
    wallMs = wallMs,
    typeCode = typeCode,
    word = "8d15" + block.toString(16).padStart(4, '0') + "234d64b6cb3820a0d402",
    summary = "ALT $altitudeFt ft",
    altitudeFt = altitudeFt,
  )

  @Test
  fun framesInsertOncePerBootBlockPairEvenWhenReplayed() =
    runBlocking {
      val dao = db.frameDao()
      dao.insertAll(listOf(frame(block = 1), frame(block = 2)))
      // Journal replay of the same records: IGNORE strategy, no duplicates.
      dao.insertAll(listOf(frame(block = 1), frame(block = 2), frame(block = 3)))

      assertEquals(3, dao.count())
      assertEquals(1, dao.exists("e259ca91", 1))
      assertEquals(0, dao.exists("e259ca91", 99))
    }

  @Test
  fun theSameBlockUnderADifferentBootIsANewFrame() =
    runBlocking {
      val dao = db.frameDao()
      dao.insertAll(listOf(frame(block = 1, boot = "aaaa")))
      dao.insertAll(listOf(frame(block = 1, boot = "bbbb")))
      assertEquals(2, dao.count())
    }

  @Test
  fun positionsDedupeOnIcaoPlusCaptureTime() =
    runBlocking {
      val dao = db.positionDao()
      val p = PositionEntity("ABC123", 100, 0, 52.0, 13.0)
      dao.insertAll(listOf(p, p, PositionEntity("ABC123", 101, 0, 52.1, 13.1)))
      val trail = dao.observeTrail("ABC123").first()
      // The trail query is newest-first; the repository reverses for the UI.
      assertEquals(2, trail.size)
      assertEquals(101L, trail[0].capturedMs)
      assertEquals(100L, trail[1].capturedMs)
    }

  @Test
  fun aircraftUpsertReplacesTheRow() =
    runBlocking {
      val dao = db.aircraftDao()
      dao.upsert(AircraftEntity(icao = "ABC123", callsign = "RYR9JW", lastSeenMs = 1, frameCount = 1))
      dao.upsert(AircraftEntity(icao = "ABC123", callsign = "RYR9JW", lastSeenMs = 2, frameCount = 5))

      val row = dao.get("ABC123")
      assertNotNull(row)
      assertEquals(5, row!!.frameCount)
      assertEquals(2, row.lastSeenMs)
      assertNull(dao.get("000000"))
    }

  @Test
  fun statsAggregatesGroupByHourTypeAndIcao() =
    runBlocking {
      val frames = db.frameDao()
      val hour = 3_600_000L
      // Hour-aligned base (472222 * 3_600_000) so bucket math is exact.
      val base = 1_699_999_200_000L
      frames.insertAll(
        listOf(
          frame(block = 1, capturedMs = 1, wallMs = base, typeCode = 11),
          frame(block = 2, capturedMs = 2, wallMs = base + 60_000, typeCode = 11),
          frame(block = 3, capturedMs = 3, wallMs = base + hour + 1000, typeCode = 4),
          frame(icao = "DEF456", block = 4, capturedMs = 4, wallMs = base + 2000, typeCode = 19),
        ),
      )

      val buckets = frames.observeHourBuckets().first()
      assertEquals(2, buckets.size)
      assertEquals(base, buckets[0].bucketMs)
      assertEquals(3, buckets[0].count) // blocks 1, 2 and 4 fall in the first hour
      assertEquals(base + hour, buckets[1].bucketMs)
      assertEquals(1, buckets[1].count)

      val mix = frames.observeTypeMix().first()
      assertEquals(2, mix.first { it.typeCode == 11L }.count)
      assertEquals(1, mix.first { it.typeCode == 4L }.count)

      val top = frames.observeTopAircraft().first()
      assertEquals("ABC123", top[0].icao)
      assertEquals(3, top[0].count)

      val totals = frames.observeTotals().first()
      assertEquals(4, totals.frames)
      assertEquals(2, totals.aircraft)
    }

  @Test
  fun pruningKeepsTheNewestFramesPerAircraftAndGlobally() =
    runBlocking {
      val frames = db.frameDao()
      frames.insertAll((1..10).map { frame(block = it.toLong()) })

      frames.pruneForIcao("ABC123", keep = 4)
      assertEquals(4, frames.count())
      assertEquals(listOf(7L, 8L, 9L, 10L), frames.getAllForIcao("ABC123").map { it.block })

      frames.insertAll((11..15).map { frame(block = it.toLong()) })
      frames.pruneGlobal(keep = 6)
      assertEquals(6, frames.count())
      assertEquals(listOf(10L, 11L, 12L, 13L, 14L, 15L), frames.getAll().map { it.block })
    }

  @Test
  fun icaosExceedingReportsOnlyAircraftOverTheCap() =
    runBlocking {
      val frames = db.frameDao()
      frames.insertAll((1..5).map { frame(block = it.toLong(), icao = "A") })
      frames.insertAll((1..2).map { frame(block = (100 + it).toLong(), icao = "B") })

      assertEquals(listOf("A"), frames.icaosExceeding(3))
    }

  @Test
  fun icaoWordPairsFeedTheUniqueWordRestore() =
    runBlocking {
      db.frameDao().insertAll(listOf(frame(block = 1), frame(block = 2), frame(icao = "B", block = 3)))
      val byIcao = db.frameDao().icaoWordPairs().groupBy({ it.icao }, { it.word })
      assertEquals(2, byIcao["ABC123"]!!.size)
      assertEquals(1, byIcao["B"]!!.size)
    }

  @Test
  fun subscriptionsSurviveUpsertAndDeleteByIcao() =
    runBlocking {
      val dao = db.subscriptionDao()
      dao.upsert(SubscriptionEntity("ABC123", "RYR9JW", 1000))
      dao.upsert(SubscriptionEntity("DEF456", null, 2000))
      assertEquals(2, dao.observeAll().first().size)
      assertEquals(setOf("ABC123", "DEF456"), dao.observeIcaos().first().toSet())

      dao.upsert(SubscriptionEntity("ABC123", "RYR9JW-UPDATED", 1000))
      assertEquals("RYR9JW-UPDATED", dao.get("ABC123")!!.callsign)

      dao.delete("ABC123")
      assertEquals(listOf("DEF456"), dao.observeIcaos().first())
    }

  @Test
  fun observeAircraftEmitsForTheWatchedIcaoOnly() =
    runBlocking {
      db.aircraftDao().upsert(AircraftEntity(icao = "ABC123", lastSeenMs = 1))
      val emitted = db.aircraftDao().observe("ABC123").first()
      assertNotNull(emitted)
      assertEquals("ABC123", emitted!!.icao)
      assertNull(db.aircraftDao().observe("NOPE").first())
    }

  @Test
  fun hourBucketsIgnoreRecordsWithoutAWallEstimate() =
    runBlocking {
      db
        .frameDao()
        .insertAll(
          listOf(
            frame(block = 1, wallMs = 0), // never anchored: must not create a 1970 bucket
            frame(block = 2, wallMs = 1_700_000_060_000),
          ),
        )
      val buckets = db.frameDao().observeHourBuckets().first()
      assertEquals(1, buckets.size)
      assertEquals(1, buckets[0].count)
    }
}
