package org.grakovne.adsb.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.ui.TimeAgo
import org.grakovne.adsb.ui.components.Sparkline
import org.grakovne.adsb.ui.components.StatGrid
import org.grakovne.adsb.viewmodel.TrafficViewModel
import java.util.Locale

/** Everything the app knows about one ICAO address, merged from all frames. */
@Composable
fun AircraftScreen(
  icao: String,
  viewModel: TrafficViewModel,
  onBack: () -> Unit,
) {
  val snapshot by viewModel.snapshot.collectAsState()
  val aircraft = snapshot.aircraft.firstOrNull { it.icao == icao }
  val context = LocalContext.current

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
      }
      Column {
        Text(
          text = aircraft?.callsign ?: icao,
          style = MaterialTheme.typography.headlineSmall,
        )
        if (aircraft?.callsign != null) {
          Text(
            text = icao,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    val ac = aircraft
    if (ac == null) {
      Text(
        text = stringResource(R.string.traffic_empty),
        modifier = Modifier.padding(16.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      return@Column
    }

    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      if (ac.callsign == null) {
        Text(
          text = stringResource(R.string.aircraft_no_callsign),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      // Altitude trail with the current value as its headline.
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = stringResource(R.string.aircraft_altitude_trail),
          style = MaterialTheme.typography.titleMedium,
        )
        Sparkline(ac.altitudes)
        ac.altitudeRange?.let { (min, max) ->
          Text(
            text = "$min…$max ${stringResource(R.string.unit_ft)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      StatGrid(
        tiles =
          buildList {
            ac.heading?.let {
              add(stringResource(R.string.aircraft_heading) to String.format(Locale.ROOT, "%.1f°", it))
            }
            ac.airspeed?.let {
              add(
                stringResource(R.string.aircraft_speed) to
                  "$it ${ac.speedType ?: ""} ${stringResource(R.string.unit_kt)}".trim(),
              )
            }
            ac.verticalSpeed?.let {
              add(
                stringResource(R.string.aircraft_vs) to
                  String.format(Locale.ROOT, "%+d ${stringResource(R.string.unit_fpm)}", it),
              )
            }
            ac.groundSpeed?.let {
              add(stringResource(R.string.aircraft_speed) to "$it ${stringResource(R.string.unit_kt)} GS")
            }
            ac.track?.let {
              add("Track" to String.format(Locale.ROOT, "%.1f°", it))
            }
            ac.squawk?.let {
              add(stringResource(R.string.aircraft_squawk) to it)
            }
            ac.apAltitude?.let {
              add(stringResource(R.string.aircraft_ap_alt) to "$it ${stringResource(R.string.unit_ft)}")
            }
            ac.qnh?.let {
              add(
                stringResource(R.string.aircraft_qnh) to
                  String.format(Locale.ROOT, "%.1f ${stringResource(R.string.unit_mbar)}", it),
              )
            }
            ac.position?.let {
              add(
                stringResource(R.string.aircraft_position) to
                  String.format(Locale.ROOT, "%.4f, %.4f", it.lat, it.lon),
              )
            }
            add(stringResource(R.string.aircraft_frames) to "${ac.frameCount} (${ac.uniqueWords} uniq)")
            add(
              stringResource(R.string.aircraft_last_seen) to
                TimeAgo.format(context, ac.lastSeenMs, nowMs = snapshot.boardNowMs),
            )
          },
      )

      // Message type breakdown.
      Text(
        text = stringResource(R.string.aircraft_message_types),
        style = MaterialTheme.typography.titleMedium,
      )
      Text(
        text =
          ac.tcCounts.entries
            .sortedBy { it.key }
            .joinToString("  ·  ") { "TC${it.key}: ${it.value}" },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      // Recent frames, newest first.
      Text(
        text = stringResource(R.string.aircraft_frames_recent),
        style = MaterialTheme.typography.titleMedium,
      )
      ac.recentFrames.forEach { frame ->
        Text(
          text = "TC${frame.typeCode}  ${frame.summary}",
          style = MaterialTheme.typography.bodySmall,
          fontFamily = FontFamily.Monospace,
        )
      }
    }
  }
}
