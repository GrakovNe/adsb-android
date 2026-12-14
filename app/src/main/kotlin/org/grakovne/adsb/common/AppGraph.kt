package org.grakovne.adsb.common

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.grakovne.adsb.channel.receiver.PreferenceStore
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.channel.receiver.SxEvent
import org.grakovne.adsb.traffic.TrafficStore
import org.grakovne.adsb.traffic.TrafficStoreImpl
import org.grakovne.adsb.viewmodel.ConnectionViewModel
import org.grakovne.adsb.viewmodel.SettingsViewModel
import org.grakovne.adsb.viewmodel.StatusViewModel
import org.grakovne.adsb.viewmodel.TrafficViewModel
import timber.log.Timber

/**
 * Manual dependency container, the lissen-style composition root without a DI
 * framework: everything is built once in [onCreate] from the application scope and
 * lives as long as the process.
 */
class AppGraph(private val context: Context) {
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  val preferences: ReceiverPreferences =
    ReceiverPreferences(PreferenceStore(context.applicationContext))
  val channel: ReceiverChannel = ReceiverChannel(scope, preferences)
  val trafficStore: TrafficStore = TrafficStoreImpl()

  val connectionViewModel: ConnectionViewModel by lazy { ConnectionViewModel(preferences, channel) }
  val settingsViewModel: SettingsViewModel by lazy { SettingsViewModel(preferences) }
  val trafficViewModel: TrafficViewModel by lazy { TrafficViewModel(trafficStore, channel) }
  val statusViewModel: StatusViewModel by lazy { StatusViewModel(channel, trafficStore) }

  fun onCreate() {
    scope.launch { feedTraffic() }
    // The connection itself is triggered by AppActivity once ACCESS_LOCAL_NETWORK
    // (Android 17+) is granted; see startConnection().
  }

  fun onDestroy() {
    channel.onDestroy()
    scope.cancel()
  }

  /** Route channel events into the traffic store. */
  private suspend fun feedTraffic() {
    channel.events.collect { event ->
      when (event) {
        is SxEvent.Log -> trafficStore.ingest(event.record, event.raw, event.receivedAtMs)
        is SxEvent.DumpEnd -> trafficStore.noteDumpEnd()
        else -> Unit
      }
    }
  }

  /** Connect on launch when auto-connect is on and LAN access is permitted. */
  fun startConnection() {
    scope.launch { autoConnect() }
  }

  private suspend fun autoConnect() {
    if (!LocalNetworkAccess.isGranted(context)) return
    if (!preferences.autoConnectFlow.first()) return
    val host = preferences.hostFlow.first()
    val port = preferences.portFlow.first()
    Timber.i("auto-connecting to $host:$port")
    channel.connect(host, port)
  }
}