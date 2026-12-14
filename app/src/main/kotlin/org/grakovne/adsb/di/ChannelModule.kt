package org.grakovne.adsb.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.common.RunningComponent
import org.grakovne.adsb.traffic.TrafficIngestor

@Module
@InstallIn(SingletonComponent::class)
interface ChannelModule {
  @Binds
  @IntoSet
  fun bindReceiverChannel(channel: ReceiverChannel): RunningComponent

  @Binds
  @IntoSet
  fun bindTrafficIngestor(ingestor: TrafficIngestor): RunningComponent
}
