package org.grakovne.adsb.persistence.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import org.grakovne.adsb.persistence.entity.FrameEntity

/** Aggregated shapes for the stats screen. */
data class HourBucket(
  val bucketMs: Long,
  val count: Int,
)

data class TypeCount(
  val typeCode: Long,
  val count: Int,
)

data class IcaoCount(
  val icao: String,
  val count: Int,
)

data class IcaoWord(
  val icao: String,
  val word: String,
)

data class FrameTotals(
  val frames: Int,
  val aircraft: Int,
)

@Dao
interface FrameDao {
  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAll(frames: List<FrameEntity>)

  @Query("SELECT COUNT(*) FROM frames WHERE boot = :boot AND block = :block")
  suspend fun exists(
    boot: String,
    block: Long,
  ): Int

  @Query("SELECT * FROM frames WHERE icao = :icao ORDER BY capturedMs DESC LIMIT :limit")
  fun observeRecent(
    icao: String,
    limit: Int = 100,
  ): Flow<List<FrameEntity>>

  @Query(
    "SELECT * FROM frames WHERE icao = :icao AND altitudeFt IS NOT NULL " +
      "ORDER BY capturedMs DESC LIMIT :limit",
  )
  fun observeAltitudeTrail(
    icao: String,
    limit: Int = 500,
  ): Flow<List<FrameEntity>>

  @Query("SELECT * FROM frames WHERE icao = :icao ORDER BY capturedMs ASC")
  suspend fun getAllForIcao(icao: String): List<FrameEntity>

  @Query("SELECT * FROM frames ORDER BY capturedMs ASC")
  suspend fun getAll(): List<FrameEntity>

  @Query("DELETE FROM frames WHERE icao = :icao")
  suspend fun deleteForIcao(icao: String)

  @Query("SELECT COUNT(*) FROM frames")
  suspend fun count(): Int

  @Query("SELECT COUNT(DISTINCT icao) FROM frames")
  suspend fun distinctAircraft(): Int

  @Query("SELECT icao, word FROM frames")
  suspend fun icaoWordPairs(): List<IcaoWord>

  @Query("SELECT icao FROM frames GROUP BY icao HAVING COUNT(*) > :keep")
  suspend fun icaosExceeding(keep: Int): List<String>

  @Query(
    "SELECT (wallMs / 3600000) * 3600000 AS bucketMs, COUNT(*) AS count FROM frames " +
      "WHERE wallMs > 0 GROUP BY bucketMs ORDER BY bucketMs",
  )
  fun observeHourBuckets(): Flow<List<HourBucket>>

  @Query("SELECT typeCode, COUNT(*) AS count FROM frames GROUP BY typeCode ORDER BY typeCode")
  fun observeTypeMix(): Flow<List<TypeCount>>

  @Query("SELECT icao, COUNT(*) AS count FROM frames GROUP BY icao ORDER BY count DESC LIMIT 10")
  fun observeTopAircraft(): Flow<List<IcaoCount>>

  @Query("SELECT COUNT(*) AS frames, COUNT(DISTINCT icao) AS aircraft FROM frames")
  fun observeTotals(): Flow<FrameTotals>

  @Query(
    "DELETE FROM frames WHERE icao = :icao AND id NOT IN " +
      "(SELECT id FROM frames WHERE icao = :icao ORDER BY capturedMs DESC LIMIT :keep)",
  )
  suspend fun pruneForIcao(
    icao: String,
    keep: Int,
  )

  @Query(
    "DELETE FROM frames WHERE id NOT IN " +
      "(SELECT id FROM frames ORDER BY capturedMs DESC LIMIT :keep)",
  )
  suspend fun pruneGlobal(keep: Int)

  @Query("DELETE FROM frames")
  suspend fun deleteAll()
}
