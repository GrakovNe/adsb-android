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
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import org.grakovne.adsb.R
import org.grakovne.adsb.adsb.Df17
import org.grakovne.adsb.common.Units
import org.grakovne.adsb.directory.label
import org.grakovne.adsb.traffic.summarizeFrame
import org.grakovne.adsb.ui.LocalUnitSystem
import org.grakovne.adsb.ui.TimeAgo
import org.grakovne.adsb.ui.components.ChartPoint
import org.grakovne.adsb.ui.components.InteractiveLineChart
import org.grakovne.adsb.ui.components.StatGrid
import org.grakovne.adsb.ui.components.TypeMixBars
import org.grakovne.adsb.ui.components.aggregateTypeMix
import org.grakovne.adsb.ui.components.formatClockDate
import org.grakovne.adsb.viewmodel.AircraftDetailViewModel
import java.io.File
import java.util.Locale
import kotlin.math.roundToLong

/** Everything stored about one ICAO address: live summary, trails, frames. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AircraftScreen(
  viewModel: AircraftDetailViewModel,
  onBack: () -> Unit,
  onShowOnMap: (String) -> Unit,
) {
  val detail by viewModel.detail.collectAsState()
  val traffic by viewModel.traffic.collectAsState()
  val airlineIndex by viewModel.airlineIndex.collectAsState()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val units = LocalUnitSystem.current
  val live = detail.live
  val airline = airlineIndex.airlineFor(live?.callsign)
  val icao = live?.icao ?: ""

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = live?.callsign ?: icao.ifEmpty { stringResource(R.string.traffic_title) },
              style = MaterialTheme.typography.titleLarge,
            )
            if (live?.callsign != null) {
              Text(
                text = icao,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.back),
            )
          }
        },
        actions = {
          if (live != null) {
            IconButton(
              onClick = { shareAircraft(scope, context, { viewModel.buildShareJson() }, live.icao) },
              modifier = Modifier.testTag("shareAircraft"),
            ) {
              Icon(
                imageVector = Icons.Filled.IosShare,
                contentDescription = stringResource(R.string.aircraft_share),
              )
            }
            IconButton(
              onClick = { viewModel.toggleWatch(!live.watched) },
              modifier = Modifier.testTag(if (live.watched) "watchOn" else "watchOff"),
            ) {
              Icon(
                imageVector = if (live.watched) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription =
                  stringResource(
                    if (live.watched) R.string.aircraft_watching else R.string.aircraft_watch,
                  ),
              )
            }
          }
        },
      )
    },
    modifier = Modifier.fillMaxSize().testTag("aircraftScreen"),
  ) { padding ->
    if (live == null) {
      Text(
        text = stringResource(R.string.aircraft_detail_missing),
        modifier = Modifier.padding(padding).padding(16.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      return@Scaffold
    }

    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(padding)
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      airline?.let {
        Text(
          text = it.label(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      if (live.callsign == null) {
        Text(
          text = stringResource(R.string.aircraft_no_callsign),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      // Altitude trail, scrubable; hidden until there are two samples to draw.
      if (detail.altitudeTrail.size >= 2) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = stringResource(R.string.aircraft_altitude_trail),
            style = MaterialTheme.typography.titleMedium,
          )
          InteractiveLineChart(
            points =
              detail.altitudeTrail.map {
                ChartPoint(xMs = if (it.wallMs > 0) it.wallMs else it.capturedMs, y = (it.altitudeFt ?: 0).toDouble())
              },
            formatValue = { Units.altitude(it.roundToLong(), units) },
            formatTime = ::formatClockDate,
          )
          live.altitudeRange?.let { (min, max) ->
            Text(
              text = "${Units.altitude(min, units)}…${Units.altitude(max, units)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      StatGrid(
        tiles =
          buildList {
            live.altitudes.lastOrNull()?.ft?.let {
              add(stringResource(R.string.aircraft_altitude) to Units.altitude(it, units))
            }
            live.heading?.let {
              add(stringResource(R.string.aircraft_heading) to String.format(Locale.ROOT, "%.1f°", it))
            }
            live.airspeed?.let {
              add(
                stringResource(R.string.aircraft_speed) to
                  Units.airspeed(it, live.speedType, units),
              )
            }
            live.groundSpeed?.let {
              add(stringResource(R.string.aircraft_ground_speed) to Units.groundSpeed(it, units))
            }
            live.verticalSpeed?.let {
              add(
                stringResource(R.string.aircraft_vs) to Units.verticalSpeed(it, units),
              )
            }
            live.track?.let {
              add(stringResource(R.string.aircraft_track) to String.format(Locale.ROOT, "%.1f°", it))
            }
            live.squawk?.let { add(stringResource(R.string.aircraft_squawk) to it) }
            live.apAltitude?.let {
              add(stringResource(R.string.aircraft_ap_alt) to Units.altitude(it, units))
            }
            live.qnh?.let {
              add(
                stringResource(R.string.aircraft_qnh) to
                  String.format(Locale.ROOT, "%.1f ${stringResource(R.string.unit_mbar)}", it),
              )
            }
            live.position?.let {
              add(
                stringResource(R.string.aircraft_position) to
                  String.format(Locale.ROOT, "%.4f, %.4f", it.lat, it.lon),
              )
            }
            add(stringResource(R.string.aircraft_frames) to "${live.frameCount}")
            add(stringResource(R.string.aircraft_unique_words) to "${live.uniqueWords}")
            add(
              stringResource(R.string.aircraft_last_seen) to
                TimeAgo.formatAircraft(context, live),
            )
          },
      )

      if (live.position != null) {
        androidx.compose.material3.TextButton(
          onClick = { onShowOnMap(live.icao) },
          modifier = Modifier.testTag("showOnMap"),
        ) {
          Text(stringResource(R.string.aircraft_show_on_map))
        }
      }

      // Message type mix from the stored frames.
      if (detail.recentFrames.isNotEmpty()) {
        Text(
          text = stringResource(R.string.aircraft_message_types),
          style = MaterialTheme.typography.titleMedium,
        )
        TypeMixBars(
          entries =
            aggregateTypeMix(
              detail.recentFrames
                .groupingBy { it.typeCode }
                .eachCount()
                .entries
                .map { it.key to it.value },
            ),
        )
      }

      // Recent frames, newest first.
      Text(
        text = stringResource(R.string.aircraft_frames_recent),
        style = MaterialTheme.typography.titleMedium,
      )
      if (detail.recentFrames.isEmpty()) {
        Text(
          text = stringResource(R.string.aircraft_frames_empty),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      detail.recentFrames.forEach { frame ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text =
              frame.word
                ?.let { Df17.decode(it) }
                ?.let { summarizeFrame(it, units) }
                ?.ifBlank { null }
                ?: frame.summary.ifBlank { "TC${frame.typeCode}" },
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
          )
          Text(
            text =
              if (frame.wallMs > 0) formatClockDate(frame.wallMs) else "t+${frame.capturedMs / 1000}s",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

/** Writes the aircraft's JSON to the cache and hands it to the share sheet. */
private fun shareAircraft(
  scope: kotlinx.coroutines.CoroutineScope,
  context: android.content.Context,
  json: suspend () -> String?,
  icao: String,
) {
  scope.launch {
    val content = json() ?: return@launch
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val file = File(dir, "aircraft_$icao.json")
    file.writeText(content)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent =
      android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(android.content.Intent.createChooser(intent, null))
  }
}
