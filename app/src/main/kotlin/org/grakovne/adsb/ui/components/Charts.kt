package org.grakovne.adsb.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.persistence.dao.HourBucket

/**
 * Messages-per-hour bars. Tap a bar to pin its value; tap again to release.
 * Bars are labelled sparsely (first, middle, last) so narrow screens stay readable.
 */
@Composable
fun HourBars(
  buckets: List<HourBucket>,
  modifier: Modifier = Modifier,
  labelFor: (Long) -> String = { formatClock(it) },
  barColor: Color = MaterialTheme.colorScheme.primary,
) {
  if (buckets.isEmpty()) return

  var pinned by remember(buckets.size) { mutableStateOf<Int?>(null) }
  val max = buckets.maxOf { it.count }.coerceAtLeast(1)

  Column(modifier = modifier.fillMaxWidth().testTag("hourBars")) {
    Canvas(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(140.dp)
          .pointerInput(buckets) {
            detectTapGestures { offset ->
              val slot = size.width / buckets.size
              val index = (offset.x / slot).toInt().coerceIn(0, buckets.size - 1)
              pinned = if (pinned == index) null else index
            }
          },
    ) {
      val slot = size.width / buckets.size
      val barWidth = slot * 0.6f
      buckets.forEachIndexed { i, bucket ->
        val height = (bucket.count.toFloat() / max) * size.height
        val left = i * slot + (slot - barWidth) / 2f
        val color = if (pinned == i) barColor else barColor.copy(alpha = 0.55f)
        drawRoundRect(
          color = color,
          topLeft =
            androidx.compose.ui.geometry
              .Offset(left, size.height - height),
          size =
            androidx.compose.ui.geometry
              .Size(barWidth, height),
          cornerRadius = CornerRadius(4f, 4f),
        )
      }
    }
    val labelIndices =
      buildList {
        add(0)
        if (buckets.size > 2) add(buckets.size / 2)
        if (buckets.size > 1) add(buckets.size - 1)
      }.distinct()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      pinned?.let {
        Text(
          text = "${labelFor(buckets[it].bucketMs)} — ${buckets[it].count}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp, start = 4.dp),
        )
      }
      Text(
        text = labelIndices.joinToString("   ") { labelFor(buckets[it].bucketMs) },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp),
      )
    }
  }
}

/** Horizontal bars for the message-type mix. */
@Composable
fun TypeMixBars(
  entries: List<Pair<String, Int>>,
  modifier: Modifier = Modifier,
  barColor: Color = MaterialTheme.colorScheme.tertiary,
) {
  if (entries.isEmpty()) return
  val max = entries.maxOf { it.second }.coerceAtLeast(1)
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    entries.forEach { (label, count) ->
      Row2(label = label, count = count, fraction = count.toFloat() / max, barColor = barColor)
    }
  }
}

@Composable
private fun Row2(
  label: String,
  count: Int,
  fraction: Float,
  barColor: Color,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = "$label · $count",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Canvas(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(8.dp)
          .padding(top = 2.dp),
    ) {
      drawRoundRect(
        color = barColor.copy(alpha = 0.25f),
        size =
          androidx.compose.ui.geometry
            .Size(size.width, size.height),
        cornerRadius = CornerRadius(4f, 4f),
      )
      drawRoundRect(
        color = barColor,
        size =
          androidx.compose.ui.geometry
            .Size(size.width * fraction, size.height),
        cornerRadius = CornerRadius(4f, 4f),
      )
    }
  }
}
