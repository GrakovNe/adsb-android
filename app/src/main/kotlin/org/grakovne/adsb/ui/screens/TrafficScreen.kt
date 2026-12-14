package org.grakovne.adsb.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.ui.TimeAgo
import org.grakovne.adsb.ui.components.AircraftCard
import org.grakovne.adsb.viewmodel.TrafficViewModel

/** The main list: every aircraft the receiver has caught, newest first. */
@Composable
fun TrafficScreen(
  viewModel: TrafficViewModel,
  onAircraftClick: (String) -> Unit,
) {
  val snapshot by viewModel.snapshot.collectAsState()
  val connectionState by viewModel.connectionState.collectAsState()
  val context = LocalContext.current

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.traffic_title),
        style = MaterialTheme.typography.headlineSmall,
      )
      if (snapshot.newSinceLastDump > 0) {
        Text(
          text = stringResource(R.string.traffic_new, snapshot.newSinceLastDump),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }

    if (snapshot.aircraft.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
          text =
            stringResource(
              if (connectionState is ConnectionState.Connected) {
                R.string.traffic_empty_connected
              } else {
                R.string.traffic_empty
              },
            ),
          style = MaterialTheme.typography.bodyMedium,
          textAlign = TextAlign.Center,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      return@Column
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      items(snapshot.aircraft, key = { it.icao }) { aircraft ->
        AircraftCard(
          aircraft = aircraft,
          ageText = TimeAgo.format(context, aircraft.lastSeenMs, nowMs = snapshot.boardNowMs),
          onClick = { onAircraftClick(aircraft.icao) },
        )
      }
    }
  }
}
