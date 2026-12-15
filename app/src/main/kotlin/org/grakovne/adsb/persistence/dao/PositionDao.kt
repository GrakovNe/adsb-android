package org.grakovne.adsb.persistence.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import org.grakovne.adsb.persistence.entity.PositionEntity

@Dao
interface PositionDao {
  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAll(positions: List<PositionEntity>)

  @Query("SELECT * FROM positions WHERE icao = :icao ORDER BY capturedMs DESC LIMIT :limit")
  fun observeTrail(
    icao: String,
    limit: Int = 300,
  ): Flow<List<PositionEntity>>

  @Query("SELECT * FROM positions ORDER BY capturedMs ASC")
  suspend fun getAll(): List<PositionEntity>

  @Query("DELETE FROM positions WHERE icao = :icao")
  suspend fun deleteForIcao(icao: String)

  @Query("SELECT COUNT(*) FROM positions")
  suspend fun count(): Int

  @Query("SELECT icao FROM positions GROUP BY icao HAVING COUNT(*) > :keep")
  suspend fun icaosExceeding(keep: Int): List<String>

  @Query(
    "DELETE FROM positions WHERE icao = :icao AND capturedMs NOT IN " +
      "(SELECT capturedMs FROM positions WHERE icao = :icao ORDER BY capturedMs DESC LIMIT :keep)",
  )
  suspend fun pruneForIcao(
    icao: String,
    keep: Int,
  )

  @Query(
    "DELETE FROM positions WHERE capturedMs NOT IN " +
      "(SELECT capturedMs FROM positions ORDER BY capturedMs DESC LIMIT :keep)",
  )
  suspend fun pruneGlobal(keep: Int)

  @Query("DELETE FROM positions")
  suspend fun deleteAll()
}
