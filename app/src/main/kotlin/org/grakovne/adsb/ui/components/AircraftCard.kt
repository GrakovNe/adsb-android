package org.grakovne.adsb.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.grakovne.adsb.R
import org.grakovne.adsb.common.Units
import org.grakovne.adsb.directory.AirlineInfo
import org.grakovne.adsb.directory.label
import org.grakovne.adsb.traffic.Aircraft
import org.grakovne.adsb.ui.LocalUnitSystem
import org.grakovne.adsb.ui.TrafficAgeText
import org.grakovne.adsb.ui.theme.ClimbGreen
import org.grakovne.adsb.ui.theme.DescentRed
import org.grakovne.adsb.ui.theme.LevelAmber
import java.util.Locale

/**
 * One row in the traffic list, variant B (spacious): an identity header with an
 * aircraft glyph, callsign, emergency badge and the resolved operator, a grid of
 * live flight-data cells coloured by trend, and an ICAO / frame-count footer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AircraftCard(
  aircraft: Aircraft,
  airline: AirlineInfo? = null,
  onClick: () -> Unit,
  onWatchClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val emergency = aircraft.emergency != null && aircraft.emergency != 0L
  val onSurface = MaterialTheme.colorScheme.onSurface
  val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
  var cardMenuOpen by remember { mutableStateOf(false) }

  val units = LocalUnitSystem.current
  val metrics =
    buildList {
      aircraft.altitudes.lastOrNull()?.ft?.let { ft ->
        val color =
          when (aircraft.altitudeTrend) {
            1 -> ClimbGreen
            -1 -> DescentRed
            else -> onSurface
          }
        add(
          Metric(
            Icons.Outlined.Terrain,
            onSurfaceVariant,
            stringResource(R.string.aircraft_altitude),
            Units.altitude(ft, units),
            color,
          ),
        )
      }
      aircraft.groundSpeed?.let {
        add(
          Metric(
            Icons.Filled.Speed,
            onSurfaceVariant,
            stringResource(R.string.aircraft_ground_speed),
            Units.groundSpeed(it, units),
            onSurface,
          ),
        )
      }
      aircraft.verticalSpeed?.let { vs ->
        val color =
          when {
            vs > 0 -> ClimbGreen
            vs < 0 -> DescentRed
            else -> LevelAmber
          }
        val icon =
          when {
            vs > 0 -> Icons.AutoMirrored.Filled.TrendingUp
            vs < 0 -> Icons.AutoMirrored.Filled.TrendingDown
            else -> Icons.AutoMirrored.Filled.TrendingFlat
          }
        add(Metric(icon, color, stringResource(R.string.aircraft_vs), Units.verticalSpeed(vs, units), color))
      }
      aircraft.track?.let {
        add(
          Metric(
            Icons.Filled.Navigation,
            onSurfaceVariant,
            stringResource(R.string.aircraft_track),
            String.format(Locale.ROOT, "%.0f°", it),
            onSurface,
          ),
        )
      }
    }

  Card(
    modifier = modifier.fillMaxWidth().testTag("aircraftCard_${aircraft.icao}"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    onClick = onClick,
  ) {
    Column(Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Filled.Flight, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }

        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = aircraft.callsign ?: aircraft.icao,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (aircraft.callsign != null) {
              Text(text = "·", style = MaterialTheme.typography.titleMedium, color = onSurfaceVariant)
              Text(
                text = aircraft.icao,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (emergency) EmergencyBadge()
          }
          if (airline != null) {
            Spacer(Modifier.size(2.dp))
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
              Text(
                text = airline.label(),
                style = MaterialTheme.typography.bodySmall,
                color = onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          Spacer(Modifier.size(4.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            CardMeta(aircraft)
          }
        }

        IconButton(
          onClick = { cardMenuOpen = true },
          modifier = Modifier.size(40.dp),
        ) {
          Icon(
            Icons.Filled.MoreVert,
            contentDescription = stringResource(R.string.card_menu),
            tint = onSurfaceVariant,
          )
        }
        DropdownMenu(
          expanded = cardMenuOpen,
          onDismissRequest = { cardMenuOpen = false },
        ) {
          DropdownMenuItem(
            onClick = {
              onWatchClick()
              cardMenuOpen = false
            },
            leadingIcon = {
              Icon(
                imageVector = if (aircraft.watched) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = null,
                tint = if (aircraft.watched) LevelAmber else onSurfaceVariant,
              )
            },
            trailingIcon = { Switch(checked = aircraft.watched, onCheckedChange = null) },
            text = { Text(stringResource(if (aircraft.watched) R.string.card_unwatch else R.string.card_watch)) },
          )
        }
      }

      if (metrics.isNotEmpty()) {
        Spacer(Modifier.size(14.dp))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          metrics.forEach { DataCell(it) }
        }
      }
    }
  }
}

/** Age and frame count share one meta line. */
@Composable
private fun CardMeta(aircraft: Aircraft) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    TrafficAgeText(aircraft)
    Text(text = "·", style = MaterialTheme.typography.labelSmall, color = muted)
    Text(
      text = pluralStringResource(R.plurals.traffic_frames, aircraft.frameCount, aircraft.frameCount),
      style = MaterialTheme.typography.labelSmall,
      color = muted,
    )
  }
}

@Composable
private fun DataCell(metric: Metric) {
  Column(
    Modifier
      .clip(RoundedCornerShape(12.dp))
      .background(MaterialTheme.colorScheme.surfaceContainerHigh)
      .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(metric.icon, contentDescription = null, tint = metric.iconTint, modifier = Modifier.size(13.dp))
      Text(
        text = metric.label.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 0.4.sp,
      )
    }
    Text(
      text = metric.value,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = metric.valueColor,
    )
  }
}

@Composable
private fun EmergencyBadge() {
  Text(
    text = stringResource(R.string.aircraft_emergency).uppercase(Locale.ROOT),
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.Bold,
    color = DescentRed,
    modifier =
      Modifier
        .clip(RoundedCornerShape(6.dp))
        .background(DescentRed.copy(alpha = 0.15f))
        .border(1.dp, DescentRed.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
        .padding(horizontal = 6.dp, vertical = 2.dp),
  )
}

private data class Metric(
  val icon: ImageVector,
  val iconTint: Color,
  val label: String,
  val value: String,
  val valueColor: Color,
)
