package org.grakovne.adsb.persistence.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import org.grakovne.adsb.persistence.entity.AircraftEntity

@Dao
interface AircraftDao {
  @Query("SELECT * FROM aircraft ORDER BY lastSeenMs DESC")
  fun observeAll(): Flow<List<AircraftEntity>>

  @Query("SELECT * FROM aircraft")
  suspend fun getAll(): List<AircraftEntity>

  @Query("SELECT * FROM aircraft WHERE icao = :icao")
  suspend fun get(icao: String): AircraftEntity?

  @Query("SELECT * FROM aircraft WHERE icao = :icao")
  fun observe(icao: String): Flow<AircraftEntity?>

  @Upsert
  suspend fun upsert(entity: AircraftEntity)

  @Query("DELETE FROM aircraft WHERE icao = :icao")
  suspend fun delete(icao: String)

  @Query("DELETE FROM aircraft")
  suspend fun deleteAll()

  @Query("SELECT COUNT(*) FROM aircraft")
  suspend fun count(): Int
}
