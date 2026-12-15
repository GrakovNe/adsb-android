package org.grakovne.adsb

import android.app.Application
import android.os.StrictMode
import dagger.hilt.android.HiltAndroidApp
import org.grakovne.adsb.common.RunningComponent
import org.osmdroid.config.Configuration
import timber.log.Timber
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class AdsbApplication : Application() {
  @Inject lateinit var runningComponents: Set<@JvmSuppressWildcards RunningComponent>

  override fun onCreate() {
    super.onCreate()
    if (BuildConfig.DEBUG) {
      Timber.plant(Timber.DebugTree())
      enableStrictMode()
    }
    initOsmdroid()
    runningComponents.forEach { component ->
      runCatching { component.onCreate() }
        .onFailure { Timber.e(it, "Unable to start running component %s", component.javaClass.name) }
    }
  }

  // Debug-only: surface main-thread IO and leaked closables in logcat.
  private fun enableStrictMode() {
    StrictMode.setThreadPolicy(
      StrictMode.ThreadPolicy
        .Builder()
        .detectDiskReads()
        .detectDiskWrites()
        .detectNetwork()
        .penaltyLog()
        .build(),
    )
    StrictMode.setVmPolicy(
      StrictMode.VmPolicy
        .Builder()
        .detectLeakedClosableObjects()
        .penaltyLog()
        .build(),
    )
  }

  /** osmdroid insists on a user agent and a writable cache before any tile loads. */
  private fun initOsmdroid() {
    runCatching {
      val config = Configuration.getInstance()
      config.userAgentValue = packageName
      config.osmdroidBasePath = File(cacheDir, "osmdroid")
      config.osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
    }.onFailure { Timber.w(it, "osmdroid configuration failed") }
  }

  override fun onTerminate() {
    runningComponents.forEach { component ->
      runCatching { component.onDestroy() }
        .onFailure { Timber.e(it, "Unable to stop running component %s", component.javaClass.name) }
    }
    super.onTerminate()
  }
}
