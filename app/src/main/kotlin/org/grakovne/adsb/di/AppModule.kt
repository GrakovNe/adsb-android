package org.grakovne.adsb.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.grakovne.adsb.channel.receiver.PreferenceStore
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.common.AppScope
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
  /** The process-lifetime scope every long-running component launches into. */
  @Provides
  @Singleton
  @AppScope
  fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  @Provides
  @Singleton
  fun preferenceStore(
    @ApplicationContext app: Context,
  ): PreferenceStore = PreferenceStore(app)

  @Provides
  @Singleton
  fun receiverPreferences(store: PreferenceStore): ReceiverPreferences = ReceiverPreferences(store)
}
