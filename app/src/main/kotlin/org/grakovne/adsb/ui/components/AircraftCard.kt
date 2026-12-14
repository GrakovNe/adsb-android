package org.grakovne.adsb.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.traffic.Aircraft
import org.grakovne.adsb.ui.theme.ClimbGreen
import org.grakovne.adsb.ui.theme.DescentRed
import org.grakovne.adsb.ui.theme.LevelAmber
import java.util.Locale

/** One row in the traffic list: callsign over ICAO, with the live flight data strip. */
@Composable
fun AircraftCard(
  aircraft: Aircraft,
  ageText: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = aircraft.callsign ?: aircraft.icao,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          if (aircraft.callsign != null) {
            Text(
              text = aircraft.icao,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Text(
          text = ageText,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        aircraft.altitudeRange?.let { (min, max) ->
          DataPoint(
            label = stringResource(R.string.aircraft_altitude),
            value =
              if (min == max) {
                "$min ft"
              } else {
                "$min…$max ft"
              },
          )
        }
        aircraft.heading?.let { DataPoint(stringResource(R.string.aircraft_heading), String.format(Locale.ROOT, "%.0f°", it)) }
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
        DataPoint(stringResource(R.string.traffic_frames), aircraft.frameCount.toString())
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
