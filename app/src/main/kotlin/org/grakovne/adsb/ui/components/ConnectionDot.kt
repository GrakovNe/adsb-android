package org.grakovne.adsb.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.ui.theme.ClimbGreen
import org.grakovne.adsb.ui.theme.DescentRed
import org.grakovne.adsb.ui.theme.LevelAmber

/** Status dot beside a screen title; the state text stays for TalkBack only. */
@Composable
fun ConnectionDot(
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

  Box(
    modifier
      .size(10.dp)
      .clip(CircleShape)
      .background(color)
      .semantics { contentDescription = label },
  )
}
