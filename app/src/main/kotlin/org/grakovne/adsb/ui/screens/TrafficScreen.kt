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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.ui.components.AircraftCard
import org.grakovne.adsb.ui.components.ConnectionDot
import org.grakovne.adsb.viewmodel.TrafficViewModel

/** The main list: search, watch filter, pull-to-refresh, every aircraft newest first. */
@Composable
fun TrafficScreen(
  viewModel: TrafficViewModel,
  onAircraftClick: (String) -> Unit,
) {
  val aircraft by viewModel.visibleAircraft.collectAsState()
  val snapshot by viewModel.snapshot.collectAsState()
  val connectionState by viewModel.connectionState.collectAsState()
  val query by viewModel.query.collectAsState()
  val watchedOnly by viewModel.watchedOnly.collectAsState()
  var menuOpen by remember { mutableStateOf(false) }
  val refreshing by viewModel.refreshing.collectAsState()
  val airlineIndex by viewModel.airlineIndex.collectAsState()

  Column(modifier = Modifier.fillMaxSize().testTag("trafficScreen")) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.traffic_title),
          style = MaterialTheme.typography.headlineSmall,
        )
        ConnectionDot(connectionState)
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (snapshot.newSinceLastDump > 0) {
          Text(
            text = stringResource(R.string.traffic_new, snapshot.newSinceLastDump),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        IconButton(
          onClick = { menuOpen = true },
          modifier = Modifier.testTag("watchedOnlyMenu"),
        ) {
          Icon(
            imageVector = Icons.Filled.MoreVert,
            contentDescription = stringResource(R.string.traffic_watched_only),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        DropdownMenu(
          expanded = menuOpen,
          onDismissRequest = { menuOpen = false },
        ) {
          DropdownMenuItem(
            onClick = {
              viewModel.setWatchedOnly(!watchedOnly)
              menuOpen = false
            },
            trailingIcon = { Switch(checked = watchedOnly, onCheckedChange = null) },
            text = { Text(stringResource(R.string.traffic_watched_only)) },
          )
        }
      }
    }

    OutlinedTextField(
      value = query,
      onValueChange = viewModel::setQuery,
      label = { Text(stringResource(R.string.traffic_search_hint)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
      trailingIcon = {
        if (query.isNotEmpty()) {
          IconButton(onClick = { viewModel.setQuery("") }) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.traffic_search_clear))
          }
        }
      },
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("searchField"),
    )

    PullToRefreshBox(
      isRefreshing = refreshing,
      onRefresh = viewModel::refresh,
      modifier = Modifier.fillMaxSize().testTag("pullRefresh"),
    ) {
      if (aircraft.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
          Text(
            text =
              stringResource(
                when {
                  query.isNotBlank() -> R.string.traffic_empty_search
                  watchedOnly -> R.string.traffic_empty_watched
                  connectionState is ConnectionState.Connected -> R.string.traffic_empty_connected
                  else -> R.string.traffic_empty
                },
              ),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(aircraft, key = { it.icao }) { ac ->
            AircraftCard(
              aircraft = ac,
              airline = airlineIndex.airlineFor(ac.callsign),
              onClick = { onAircraftClick(ac.icao) },
              onWatchClick = { viewModel.toggleWatch(ac.icao, ac.callsign, ac.watched) },
            )
          }
        }
      }
    }
  }
}
