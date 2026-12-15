package org.grakovne.adsb.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import org.grakovne.adsb.common.RunningComponent
import org.grakovne.adsb.notifications.WatchNotifier
import org.grakovne.adsb.service.ConnectionWatcher

@Module
@InstallIn(SingletonComponent::class)
interface NotificationModule {
  @Binds
  @IntoSet
  fun bindWatchNotifier(notifier: WatchNotifier): RunningComponent

  @Binds
  @IntoSet
  fun bindConnectionWatcher(watcher: ConnectionWatcher): RunningComponent
}
