package org.grakovne.adsb.persistence.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import org.grakovne.adsb.persistence.entity.SubscriptionEntity

@Dao
interface SubscriptionDao {
  @Query("SELECT * FROM subscriptions ORDER BY addedAtWallMs DESC")
  fun observeAll(): Flow<List<SubscriptionEntity>>

  @Query("SELECT icao FROM subscriptions")
  fun observeIcaos(): Flow<List<String>>

  @Query("SELECT * FROM subscriptions WHERE icao = :icao")
  suspend fun get(icao: String): SubscriptionEntity?

  @Query("SELECT * FROM subscriptions")
  suspend fun getAll(): List<SubscriptionEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(subscription: SubscriptionEntity)

  @Query("DELETE FROM subscriptions WHERE icao = :icao")
  suspend fun delete(icao: String)
}
