package org.grakovne.adsb.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.grakovne.adsb.channel.receiver.ChannelStats
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.channel.receiver.SxStatus
import org.grakovne.adsb.common.ColorScheme
import org.grakovne.adsb.common.UnitSystem
import org.grakovne.adsb.directory.AircraftDirectory
import org.grakovne.adsb.directory.AircraftIndex
import org.grakovne.adsb.persistence.entity.PositionEntity
import org.grakovne.adsb.persistence.entity.SubscriptionEntity
import org.grakovne.adsb.traffic.Aircraft
import org.grakovne.adsb.traffic.AircraftDetail
import org.grakovne.adsb.traffic.StatsSnapshot
import org.grakovne.adsb.traffic.TrafficRepository
import org.grakovne.adsb.traffic.TrafficSnapshot
import javax.inject.Inject

/** The traffic list: search, watch filter, live snapshots and channel counters. */
@HiltViewModel
class TrafficViewModel
  @Inject
  constructor(
    private val repository: TrafficRepository,
    private val channel: ReceiverChannel,
    private val directory: AircraftDirectory,
  ) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    private val _watchedOnly = MutableStateFlow(false)
    val watchedOnly: StateFlow<Boolean> = _watchedOnly

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    val snapshot: StateFlow<TrafficSnapshot> = repository.traffic

    val stats: StateFlow<ChannelStats> = channel.stats

    val connectionState: StateFlow<ConnectionState> = channel.state

    /** Callsign → operator index; emits once the bundled directory has loaded. */
    val airlineIndex: StateFlow<AircraftIndex> = directory.index

    /** The list as the screen shows it: search + watch filter applied. */
    val visibleAircraft: StateFlow<List<Aircraft>> =
      combine(repository.traffic, query, watchedOnly) { snap, q, onlyWatched ->
        snap.aircraft.filter { ac -> (!onlyWatched || ac.watched) && matches(ac, q.trim()) }
      }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setQuery(value: String) {
      _query.value = value
    }

    fun setWatchedOnly(enabled: Boolean) {
      _watchedOnly.value = enabled
    }

    fun toggleWatch(
      icao: String,
      callsign: String?,
      watched: Boolean,
    ) {
      viewModelScope.launch { repository.setWatched(icao, callsign, !watched) }
    }

    /**
     * Pull-to-refresh: ask for a fresh dump and keep the spinner up until the
     * board answers with a new SXEND (or the wait gives up).
     */
    fun refresh() {
      if (_refreshing.value) return
      if (channel.state.value !is ConnectionState.Connected) return
      _refreshing.value = true
      // requestRefresh writes to a blocking socket; keep it off the main thread.
      viewModelScope.launch(Dispatchers.IO) {
        val before = channel.stats.value.lastDumpAtMs
        channel.requestRefresh()
        withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
          channel.stats.map { it.lastDumpAtMs }.first { it != null && it != before }
        }
        _refreshing.value = false
      }
    }

    private fun matches(
      ac: Aircraft,
      q: String,
    ): Boolean {
      if (q.isEmpty()) return true
      if (ac.icao.contains(q, ignoreCase = true)) return true
      return ac.callsign?.contains(q, ignoreCase = true) == true
    }

    private companion object {
      const val REFRESH_TIMEOUT_MS = 15_000L
    }
  }

/** One aircraft's full story: live fold state plus the trails stored in Room. */
@HiltViewModel
class AircraftDetailViewModel
  @Inject
  constructor(
    private val repository: TrafficRepository,
    private val directory: AircraftDirectory,
    savedStateHandle: SavedStateHandle,
  ) : ViewModel() {
    private val icao: String = savedStateHandle.get<String>("icao").orEmpty()

    val airlineIndex: StateFlow<AircraftIndex> = directory.index

    val detail: StateFlow<AircraftDetail> =
      repository
        .observeDetail(icao)
        .stateIn(viewModelScope, SharingStarted.Eagerly, AircraftDetail(null, emptyList(), emptyList(), emptyList()))

    val traffic: StateFlow<TrafficSnapshot> = repository.traffic

    fun toggleWatch(watched: Boolean) {
      val ac = detail.value.live
      viewModelScope.launch { repository.setWatched(icao, ac?.callsign, watched) }
    }

    /** Single-aircraft JSON for the share sheet; null while nothing is stored. */
    suspend fun buildShareJson(): String? = repository.buildAircraftExport(icao)
  }

/** The map: every positioned aircraft plus the selected one's trail. */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModel
  @Inject
  constructor(
    private val repository: TrafficRepository,
    private val preferences: ReceiverPreferences,
  ) : ViewModel() {
    val snapshot: StateFlow<TrafficSnapshot> = repository.traffic

    val colorScheme: StateFlow<ColorScheme> =
      preferences.colorSchemeFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        preferences.getColorScheme(),
      )

    private val selected = MutableStateFlow<String?>(null)

    val selectedIcao: StateFlow<String?> = selected

    val selectedTrail: StateFlow<List<PositionEntity>> =
      selected
        .flatMapLatest { icao ->
          if (icao == null) flowOf(emptyList()) else repository.observePositionTrail(icao)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun select(icao: String?) {
      selected.value = icao
    }
  }

/** Reception statistics plus the receiver's own health counters. */
@HiltViewModel
class StatsViewModel
  @Inject
  constructor(
    private val repository: TrafficRepository,
    private val channel: ReceiverChannel,
  ) : ViewModel() {
    val stats: StateFlow<StatsSnapshot> =
      repository
        .observeStats()
        .stateIn(viewModelScope, SharingStarted.Eagerly, StatsSnapshot.empty())

    val lastStatus: StateFlow<SxStatus?> = channel.lastStatus

    val connectionState: StateFlow<ConnectionState> = channel.state

    val channelStats: StateFlow<ChannelStats> = channel.stats
  }

/** Appearance, connection and notification preferences for the settings screen. */
@HiltViewModel
class SettingsViewModel
  @Inject
  constructor(
    private val preferences: ReceiverPreferences,
    private val channel: ReceiverChannel,
    private val repository: TrafficRepository,
  ) : ViewModel() {
    val colorScheme: StateFlow<ColorScheme> =
      preferences.colorSchemeFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        preferences.getColorScheme(),
      )

    val materialYou: StateFlow<Boolean> =
      preferences.materialYouFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val unitSystem: StateFlow<UnitSystem> =
      preferences.unitSystemFlow.stateIn(viewModelScope, SharingStarted.Eagerly, preferences.getUnitSystem())

    fun setUnitSystem(system: UnitSystem) {
      viewModelScope.launch { preferences.saveUnitSystem(system) }
    }

    val savedHost: StateFlow<String> =
      preferences.hostFlow.stateIn(viewModelScope, SharingStarted.Eagerly, preferences.getHost())

    val savedPort: StateFlow<Int> =
      preferences.portFlow.stateIn(viewModelScope, SharingStarted.Eagerly, preferences.getPort())

    val autoConnect: StateFlow<Boolean> =
      preferences.autoConnectFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val backgroundConnection: StateFlow<Boolean> =
      preferences.backgroundConnectionFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setBackgroundConnection(enabled: Boolean) {
      viewModelScope.launch { preferences.saveBackgroundConnection(enabled) }
    }

    val connectionState: StateFlow<ConnectionState> = channel.state

    val watchNotifications: StateFlow<Boolean> =
      preferences.watchNotificationsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val notifyOnDetection: StateFlow<Boolean> =
      preferences.notifyOnDetectionFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val notifyOnAltitudeChange: StateFlow<Boolean> =
      preferences.notifyOnAltitudeChangeFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val watchlist: StateFlow<List<SubscriptionEntity>> = repository.watchlist

    fun setColorScheme(scheme: ColorScheme) = preferences.saveColorScheme(scheme)

    fun setMaterialYou(enabled: Boolean) = preferences.saveMaterialYou(enabled)

    fun connect(
      host: String,
      port: Int,
    ) {
      preferences.saveHost(host.trim())
      preferences.savePort(port)
      channel.connect(host, port)
    }

    fun disconnect() = channel.disconnect()

    fun setAutoConnect(enabled: Boolean) = preferences.saveAutoConnect(enabled)

    fun setWatchNotifications(enabled: Boolean) = preferences.saveWatchNotifications(enabled)

    fun setNotifyOnDetection(enabled: Boolean) = preferences.saveNotifyOnDetection(enabled)

    fun setNotifyOnAltitudeChange(enabled: Boolean) = preferences.saveNotifyOnAltitudeChange(enabled)

    fun unwatch(icao: String) {
      viewModelScope.launch { repository.setWatched(icao, null, false) }
    }

    suspend fun buildDumpJson(): String {
      val state = channel.state.value
      val connected = state as? ConnectionState.Connected
      val status = channel.lastStatus.value
      return repository.buildDumpJson(
        receiverHost = connected?.host,
        receiverPort = connected?.port,
        receiverBootId = status?.bootId,
        receiverStatus = status?.fields,
      )
    }

    suspend fun clearTraffic() = repository.clearTraffic()
  }
