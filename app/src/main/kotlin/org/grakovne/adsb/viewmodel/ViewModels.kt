package org.grakovne.adsb.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.grakovne.adsb.channel.receiver.ChannelStats
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.channel.receiver.SxStatus
import org.grakovne.adsb.common.ColorScheme
import org.grakovne.adsb.traffic.TrafficSnapshot
import org.grakovne.adsb.traffic.TrafficStore

/** Drives the connection screen: saved host/port and the live connection state. */
class ConnectionViewModel(
  private val preferences: ReceiverPreferences,
  private val channel: ReceiverChannel,
) : ViewModel() {
  val savedHost: StateFlow<String> =
    preferences.hostFlow.stateIn(viewModelScope, SharingStarted.Eagerly, preferences.getHost())

  val savedPort: StateFlow<Int> =
    preferences.portFlow.stateIn(viewModelScope, SharingStarted.Eagerly, preferences.getPort())

  val autoConnect: StateFlow<Boolean> =
    preferences.autoConnectFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)

  val connectionState: StateFlow<ConnectionState> =
    channel.state.stateIn(viewModelScope, SharingStarted.Eagerly, ConnectionState.Idle)

  fun connect(host: String, port: Int) {
    preferences.saveHost(host.trim())
    preferences.savePort(port)
    channel.connect(host, port)
  }

  fun disconnect() = channel.disconnect()

  fun refresh() = channel.requestRefresh()

  fun setAutoConnect(enabled: Boolean) = preferences.saveAutoConnect(enabled)
}

/** Appearance and receiver preferences shared by the settings UI. */
class SettingsViewModel(private val preferences: ReceiverPreferences) : ViewModel() {
  val colorScheme: StateFlow<ColorScheme> =
    preferences.colorSchemeFlow.stateIn(
      viewModelScope,
      SharingStarted.Eagerly,
      preferences.getColorScheme(),
    )

  val materialYou: StateFlow<Boolean> =
    preferences.materialYouFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)

  fun setColorScheme(scheme: ColorScheme) = preferences.saveColorScheme(scheme)

  fun setMaterialYou(enabled: Boolean) = preferences.saveMaterialYou(enabled)
}

/** The traffic list: merged aircraft plus channel-level counters. */
class TrafficViewModel(
  private val trafficStore: TrafficStore,
  private val channel: ReceiverChannel,
) : ViewModel() {
  val snapshot: StateFlow<TrafficSnapshot> = trafficStore.snapshot

  val stats: StateFlow<ChannelStats> = channel.stats

  val connectionState: StateFlow<ConnectionState> = channel.state

  fun aircraft(icao: String) = trafficStore.aircraft(icao)

  fun refresh() = channel.requestRefresh()
}

/** Receiver health: the latest SXSTATUS plus traffic counters. */
class StatusViewModel(
  private val channel: ReceiverChannel,
  private val trafficStore: TrafficStore,
) : ViewModel() {
  val lastStatus: StateFlow<SxStatus?> = channel.lastStatus

  val snapshot: StateFlow<TrafficSnapshot> = trafficStore.snapshot

  val stats: StateFlow<ChannelStats> = channel.stats

  val connectionState: StateFlow<ConnectionState> = channel.state
}
