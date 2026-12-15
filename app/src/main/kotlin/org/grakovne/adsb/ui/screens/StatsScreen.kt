package org.grakovne.adsb.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.adsb.Df17Type
import org.grakovne.adsb.persistence.dao.TypeCount
import org.grakovne.adsb.ui.components.ConnectionChip
import org.grakovne.adsb.ui.components.HourBars
import org.grakovne.adsb.ui.components.StatGrid
import org.grakovne.adsb.ui.components.TypeMixBars
import org.grakovne.adsb.ui.components.formatClock
import org.grakovne.adsb.viewmodel.StatsViewModel

/** Reception statistics plus the receiver's own health counters. */
@Composable
fun StatsScreen(viewModel: StatsViewModel) {
  val stats by viewModel.stats.collectAsState()
  val status by viewModel.lastStatus.collectAsState()
  val connectionState by viewModel.connectionState.collectAsState()

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("statsScreen"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.stats_title),
        style = MaterialTheme.typography.headlineSmall,
      )
      ConnectionChip(connectionState)
    }

    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      StatGrid(
        tiles =
          listOf(
            stringResource(R.string.stats_messages) to stats.totals.frames.toString(),
            stringResource(R.string.stats_aircraft) to stats.totals.aircraft.toString(),
            stringResource(R.string.stats_noise) to stats.sessionNoise.toString(),
            stringResource(R.string.stats_session_packets) to stats.sessionPackets.toString(),
          ),
      )

      if (stats.hourBuckets.isNotEmpty()) {
        Text(
          text = stringResource(R.string.stats_per_hour),
          style = MaterialTheme.typography.titleMedium,
        )
        HourBars(buckets = stats.hourBuckets)
      }

      if (stats.typeMix.isNotEmpty()) {
        Text(
          text = stringResource(R.string.stats_by_type),
          style = MaterialTheme.typography.titleMedium,
        )
        TypeMixBars(entries = typeMixEntries(stats.typeMix))
      }

      if (stats.topAircraft.isNotEmpty()) {
        Text(
          text = stringResource(R.string.stats_top_aircraft),
          style = MaterialTheme.typography.titleMedium,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          stats.topAircraft.forEach { entry ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = entry.icao,
                style = MaterialTheme.typography.bodyMedium,
              )
              Text(
                text = entry.count.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      stats.lastDumpAtMs?.let {
        Text(
          text = "${stringResource(R.string.stats_last_dump)}: ${formatClock(it)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      HorizontalDivider()

      Text(
        text = stringResource(R.string.stats_receiver_health),
        style = MaterialTheme.typography.titleMedium,
      )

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
    }
  }
}

/** Aggregate per-type-code frame counts under human-readable DF17 names. */
@Composable
private fun typeMixEntries(typeMix: List<TypeCount>): List<Pair<String, Int>> =
  typeMix
    .groupBy({ Df17Type.labelRes(it.typeCode) }, { it.count })
    .entries
    .sortedByDescending { it.value.sum() }
    .map { (res, counts) -> stringResource(res) to counts.sum() }
