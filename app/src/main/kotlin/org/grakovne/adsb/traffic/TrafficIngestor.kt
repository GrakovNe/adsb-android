package org.grakovne.adsb.traffic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.channel.receiver.SxEvent
import org.grakovne.adsb.common.AppScope
import org.grakovne.adsb.common.RunningComponent
import javax.inject.Inject
import javax.inject.Singleton

/** Routes channel events into the traffic store for the lifetime of the process. */
@Singleton
class TrafficIngestor
  @Inject
  constructor(
    @AppScope private val scope: CoroutineScope,
    private val channel: ReceiverChannel,
    private val trafficStore: TrafficStore,
  ) : RunningComponent {
    private var job: Job? = null

    override fun onCreate() {
      if (job != null) return
      job =
        scope.launch {
          channel.events.collect { event ->
            when (event) {
              is SxEvent.Observation -> {
                trafficStore.ingest(event.record, event.raw, event.receivedAtMs)
              }

              is SxEvent.DumpEnd -> {
                trafficStore.noteDumpEnd()
              }

              else -> {
                Unit
              }
            }
          }
        }
    }

    override fun onDestroy() {
      job?.cancel()
      job = null
    }
  }
