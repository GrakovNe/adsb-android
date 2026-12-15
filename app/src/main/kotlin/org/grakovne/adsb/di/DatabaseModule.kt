package org.grakovne.adsb.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import org.grakovne.adsb.persistence.AdsbDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
  @Provides
  @Singleton
  fun database(
    @ApplicationContext context: Context,
  ): AdsbDatabase =
    Room
      .databaseBuilder(context, AdsbDatabase::class.java, AdsbDatabase.NAME)
      .addMigrations(AdsbDatabase.MIGRATION_1_2)
      .build()
}
