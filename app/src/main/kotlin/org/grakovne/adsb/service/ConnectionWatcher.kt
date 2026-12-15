package org.grakovne.adsb.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.common.AppScope
import org.grakovne.adsb.common.RunningComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Binds the service lifecycle to the connection: connected (or still trying)
 * keeps the foreground service up, an explicit disconnect takes it down. The
 * start always happens while the app is in the foreground — the only entry
 * points are the activity's connect flow and the sticky restart inside the
 * service itself — so the API 31+ background-start restriction never bites.
 */
@Singleton
class ConnectionWatcher
  @Inject
  constructor(
    @AppScope private val scope: CoroutineScope,
    private val channel: ReceiverChannel,
    private val preferences: ReceiverPreferences,
    @ApplicationContext private val context: Context,
  ) : RunningComponent {
    private var job: Job? = null

    override fun onCreate() {
      if (job != null) return
      job =
        scope.launch {
          combine(channel.state, preferences.backgroundConnectionFlow) { state, background ->
            state to background
          }.collect { (state, background) ->
            when {
              !background -> MonitorService.stop(context)

              state is ConnectionState.Connected -> MonitorService.start(context)

              state is ConnectionState.Idle -> MonitorService.stop(context)

              // Connecting/Failed: the session is still trying — keep the service.
              else -> Unit
            }
          }
        }
    }

    override fun onDestroy() {
      job?.cancel()
      job = null
    }
  }
