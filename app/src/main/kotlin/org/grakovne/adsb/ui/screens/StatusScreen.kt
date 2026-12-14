package org.grakovne.adsb.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.ui.components.ConnectionChip
import org.grakovne.adsb.ui.components.StatGrid
import org.grakovne.adsb.viewmodel.StatusViewModel
import java.util.Locale

/** Receiver health: the last SXSTATUS line plus this session's traffic counters. */
@Composable
fun StatusScreen(viewModel: StatusViewModel) {
  val status by viewModel.lastStatus.collectAsState()
  val snapshot by viewModel.snapshot.collectAsState()
  val stats by viewModel.stats.collectAsState()
  val connectionState by viewModel.connectionState.collectAsState()

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = stringResource(R.string.status_title),
        style = MaterialTheme.typography.headlineSmall,
      )
      ConnectionChip(connectionState)
    }

    val s = status
    if (s == null) {
      Text(
        text = stringResource(R.string.status_no_data),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      StatGrid(
        tiles =
          listOf(
            stringResource(R.string.status_boot_id) to s.bootId,
            stringResource(R.string.status_polls) to (s.long("polls")?.toString() ?: "—"),
            stringResource(R.string.status_bursts) to (s.long("bursts")?.toString() ?: "—"),
            stringResource(R.string.status_queue_peak) to (s.long("queue_peak")?.toString() ?: "—"),
            stringResource(R.string.status_queue_full) to (s.long("queue_full")?.toString() ?: "—"),
            stringResource(R.string.status_filtered) to (s.long("filtered")?.toString() ?: "—"),
            stringResource(R.string.status_deferred) to (s.long("deferred_drops")?.toString() ?: "—"),
            stringResource(R.string.status_retries) to (s.long("retries")?.toString() ?: "—"),
            stringResource(R.string.status_rearm) to (s.long("rearm_max_us")?.toString() ?: "—"),
            stringResource(R.string.status_decoder_ram) to (s.fields["decoder_ram"] ?: "—"),
          ),
      )
    }

    Text(
      text = stringResource(R.string.status_session),
      style = MaterialTheme.typography.titleMedium,
    )
    StatGrid(
      tiles =
        listOf(
          stringResource(R.string.status_packets) to snapshot.packetRecords.toString(),
          stringResource(R.string.status_noise) to snapshot.noiseRecords.toString(),
          stringResource(R.string.status_aircraft) to snapshot.aircraft.size.toString(),
          stringResource(R.string.status_last_dump) to
            (stats.lastDumpAtMs?.let { String.format(Locale.ROOT, "%tH:%tM:%tS", it, it, it) } ?: "—"),
        ),
    )
  }
}
