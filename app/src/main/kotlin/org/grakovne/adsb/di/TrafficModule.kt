package org.grakovne.adsb.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import org.grakovne.adsb.traffic.TrafficStore
import org.grakovne.adsb.traffic.TrafficStoreImpl
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface TrafficModule {
  @Binds
  @Singleton
  fun bindTrafficStore(impl: TrafficStoreImpl): TrafficStore
}
