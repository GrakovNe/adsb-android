package org.grakovne.adsb

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import org.grakovne.adsb.common.RunningComponent
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class AdsbApplication : Application() {
  @Inject lateinit var runningComponents: Set<@JvmSuppressWildcards RunningComponent>

  override fun onCreate() {
    super.onCreate()
    if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
    runningComponents.forEach { component ->
      runCatching { component.onCreate() }
        .onFailure { Timber.e(it, "Unable to start running component %s", component.javaClass.name) }
    }
  }

  override fun onTerminate() {
    runningComponents.forEach { component ->
      runCatching { component.onDestroy() }
        .onFailure { Timber.e(it, "Unable to stop running component %s", component.javaClass.name) }
    }
    super.onTerminate()
  }
}
