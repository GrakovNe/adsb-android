package org.grakovne.adsb.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import org.grakovne.adsb.common.RunningComponent
import org.grakovne.adsb.directory.AircraftDirectory

@Module
@InstallIn(SingletonComponent::class)
interface DirectoryModule {
  @Binds
  @IntoSet
  fun bindAircraftDirectory(directory: AircraftDirectory): RunningComponent
}
