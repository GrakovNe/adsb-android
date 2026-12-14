package org.grakovne.adsb.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.ui.theme.ClimbGreen
import org.grakovne.adsb.ui.theme.DescentRed
import org.grakovne.adsb.ui.theme.LevelAmber

/** A small status pill: colored dot plus the current connection state. */
@Composable
fun ConnectionChip(
  state: ConnectionState,
  modifier: Modifier = Modifier,
) {
  val (color, label) =
    when (state) {
      is ConnectionState.Connected -> ClimbGreen to stringResource(R.string.status_connected)
      is ConnectionState.Connecting -> LevelAmber to stringResource(R.string.status_connecting)
      is ConnectionState.Failed -> DescentRed to stringResource(R.string.status_failed, state.message)
      ConnectionState.Idle -> Color.Gray to stringResource(R.string.status_disconnected)
    }

  Row(
    modifier =
      modifier
        .clip(RoundedCornerShape(percent = 50))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      Modifier
        .size(8.dp)
        .clip(CircleShape)
        .background(color),
    )
    Text(label, style = MaterialTheme.typography.labelMedium)
  }
}
