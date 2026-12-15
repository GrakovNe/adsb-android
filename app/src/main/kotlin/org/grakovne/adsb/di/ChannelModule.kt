package org.grakovne.adsb.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.common.RunningComponent
import org.grakovne.adsb.traffic.TrafficIngestor
import org.grakovne.adsb.traffic.TrafficRepository

@Module
@InstallIn(SingletonComponent::class)
interface ChannelModule {
  @Binds
  @IntoSet
  fun bindReceiverChannel(channel: ReceiverChannel): RunningComponent

  @Binds
  @IntoSet
  fun bindTrafficRepository(repository: TrafficRepository): RunningComponent

  @Binds
  @IntoSet
  fun bindTrafficIngestor(ingestor: TrafficIngestor): RunningComponent
}
