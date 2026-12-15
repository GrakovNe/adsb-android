package org.grakovne.adsb.traffic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.common.AppScope
import org.grakovne.adsb.common.RunningComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Feeds every channel event into the repository. Starts only after the repository
 * has seeded the fold from the database, so a restart never replays journal records
 * into an empty fold.
 */
@Singleton
class TrafficIngestor
  @Inject
  constructor(
    @AppScope private val scope: CoroutineScope,
    private val channel: ReceiverChannel,
    private val repository: TrafficRepository,
  ) : RunningComponent {
    private var job: Job? = null

    override fun onCreate() {
      if (job != null) return
      // Ingest touches the fold and runs Room queries; keep it off the main
      // thread. The repository serialises fold access with its own lock.
      job =
        scope.launch(Dispatchers.IO) {
          repository.awaitStartup()
          // The journal replay runs beside the live stream, never ahead of it:
          // a flood of old records must not delay the lines that carry the
          // board clock. Both paths serialise on the repository's fold lock.
          launch { channel.historicalEvents.collect { event -> repository.ingestEvent(event) } }
          channel.events.collect { event -> repository.ingestEvent(event) }
        }
    }

    override fun onDestroy() {
      job?.cancel()
      job = null
    }
  }
