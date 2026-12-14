package org.grakovne.adsb

import android.app.Application
import org.grakovne.adsb.common.AppGraph
import timber.log.Timber

class AdsbApplication : Application() {
  lateinit var graph: AppGraph
    private set

  override fun onCreate() {
    super.onCreate()
    if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
    graph = AppGraph(this)
    graph.onCreate()
  }
}
