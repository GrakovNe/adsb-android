package org.grakovne.adsb.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.R
import org.grakovne.adsb.adsb.Df17Type
import org.grakovne.adsb.persistence.dao.HourBucket

/** Aggregates per-DF17-type-code frame counts under human-readable names. */
@Composable
fun aggregateTypeMix(counts: List<Pair<Long, Int>>): List<TypeMixEntry> =
  counts
    .groupBy({ it.first }, { it.second })
    .entries
    .sortedByDescending { it.value.sum() }
    .map { (typeCode, values) ->
      TypeMixEntry(
        label = stringResource(Df17Type.labelRes(typeCode)),
        count = values.sum(),
        infoRes = df17HelpRes(typeCode),
        detail = "DF17 TC $typeCode",
      )
    }

private fun df17HelpRes(typeCode: Long): Int =
  when (typeCode) {
    0L -> R.string.df17_help_altitude
    1L, 2L, 3L, 4L -> R.string.df17_help_identification
    in 9L..18L -> R.string.df17_help_position
    19L -> R.string.df17_help_velocity
    in 20L..22L -> R.string.df17_help_position_gnss
    28L -> R.string.df17_help_status
    29L -> R.string.df17_help_target
    31L -> R.string.df17_help_op
    else -> R.string.df17_help_other
  }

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

/** One message-type bar: label, count and an optional "what is this" help. */
data class TypeMixEntry(
  val label: String,
  val count: Int,
  val infoRes: Int? = null,
  /** Technical footnote shown under the definition: message type code. */
  val detail: String? = null,
)

/** Horizontal bars for the message-type mix, each row carrying a help tip. */
@Composable
fun TypeMixBars(
  entries: List<TypeMixEntry>,
  modifier: Modifier = Modifier,
  barColor: Color = MaterialTheme.colorScheme.tertiary,
) {
  if (entries.isEmpty()) return
  val max = entries.maxOf { it.count }.coerceAtLeast(1)
  var infoEntry by remember { mutableStateOf<TypeMixEntry?>(null) }
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    entries.forEach { entry ->
      Row2(
        entry = entry,
        fraction = entry.count.toFloat() / max,
        barColor = barColor,
        onInfo = { infoEntry = it },
      )
    }
  }
  val entry = infoEntry
  if (entry != null && entry.infoRes != null) {
    AlertDialog(
      onDismissRequest = { infoEntry = null },
      confirmButton = {
        TextButton(onClick = { infoEntry = null }) {
          Text(stringResource(android.R.string.ok))
        }
      },
      text = {
        // Definition first, the technical footnote under it.
        Column {
          Text(stringResource(entry.infoRes), style = MaterialTheme.typography.bodyMedium)
          entry.detail?.let {
            Text(
              text = it,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(top = 8.dp),
            )
          }
        }
      },
    )
  }
}

@Composable
private fun Row2(
  entry: TypeMixEntry,
  fraction: Float,
  barColor: Color,
  onInfo: (TypeMixEntry) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = "${entry.label} · ${entry.count}",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.weight(1f, fill = false),
      )
      entry.infoRes?.let {
        IconButton(
          onClick = { onInfo(entry) },
          modifier = Modifier.size(28.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.HelpOutline,
            contentDescription = entry.label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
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
