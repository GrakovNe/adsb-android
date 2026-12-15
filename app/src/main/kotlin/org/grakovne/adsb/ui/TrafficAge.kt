package org.grakovne.adsb.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.grakovne.adsb.traffic.Aircraft

// Age strings are computed at composition time, so with no data events the number
// on screen stays frozen between recompositions and reads as stale. The tick is
// scoped to the smallest element that shows an age, so only that Text recomposes.
@Composable
fun rememberTickingNow(tickMs: Long = 1_000L): Long {
  var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(tickMs) {
    while (currentCoroutineContext().isActive) {
      delay(tickMs)
      nowMs = System.currentTimeMillis()
    }
  }
  return nowMs
}

@Composable
fun TrafficAgeText(
  aircraft: Aircraft,
  modifier: Modifier = Modifier,
  style: TextStyle = MaterialTheme.typography.labelSmall,
  color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
  val context = LocalContext.current
  val nowMs = rememberTickingNow()
  Text(
    text = TimeAgo.formatAircraft(context, aircraft, nowMs),
    style = style,
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier,
  )
}
