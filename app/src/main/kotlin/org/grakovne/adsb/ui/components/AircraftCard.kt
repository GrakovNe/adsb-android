package org.grakovne.adsb.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.traffic.Aircraft
import org.grakovne.adsb.ui.theme.ClimbGreen
import org.grakovne.adsb.ui.theme.DescentRed
import org.grakovne.adsb.ui.theme.LevelAmber
import java.util.Locale

/** One row in the traffic list: callsign over ICAO, live flight data, watch star. */
@Composable
fun AircraftCard(
  aircraft: Aircraft,
  ageText: String,
  onClick: () -> Unit,
  onWatchClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val name = aircraft.callsign ?: aircraft.icao
  Card(
    modifier = modifier.fillMaxWidth().testTag("aircraftCard_${aircraft.icao}"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    onClick = onClick,
  ) {
    Column(
      modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = name,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            if (aircraft.emergency != null && aircraft.emergency != 0L) {
              Text(
                text = stringResource(R.string.aircraft_emergency).uppercase(Locale.ROOT),
                style = MaterialTheme.typography.labelSmall,
                color = DescentRed,
                fontWeight = FontWeight.Bold,
              )
            }
          }
          Text(
            text = aircraft.icao,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = ageText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = pluralStringResource(R.plurals.traffic_frames, aircraft.frameCount, aircraft.frameCount),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        aircraft.altitudes.lastOrNull()?.ft?.let {
          DataPoint(stringResource(R.string.aircraft_altitude), "$it ft")
        }
        aircraft.groundSpeed?.let {
          DataPoint(stringResource(R.string.aircraft_ground_speed), "$it kt")
        }
        aircraft.verticalSpeed?.let { vs ->
          DataPoint(
            label = stringResource(R.string.aircraft_vs),
            value = String.format(Locale.ROOT, "%+d", vs),
            valueColor =
              when {
                vs > 0 -> ClimbGreen
                vs < 0 -> DescentRed
                else -> LevelAmber
              },
          )
        }
        aircraft.track?.let {
          DataPoint(stringResource(R.string.aircraft_track), String.format(Locale.ROOT, "%.0f°", it))
        }
        IconButton(
          onClick = onWatchClick,
          modifier =
            Modifier
              .testTag(if (aircraft.watched) "watchOn_${aircraft.icao}" else "watchOff_${aircraft.icao}"),
        ) {
          Icon(
            imageVector = if (aircraft.watched) Icons.Filled.Star else Icons.Outlined.StarBorder,
            contentDescription =
              stringResource(
                if (aircraft.watched) R.string.traffic_watch_remove else R.string.traffic_watch_add,
                name,
              ),
            tint = if (aircraft.watched) LevelAmber else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun DataPoint(
  label: String,
  value: String,
  valueColor: Color? = null,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
      color = valueColor ?: MaterialTheme.colorScheme.onSurface,
    )
  }
}
