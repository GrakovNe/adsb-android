package org.grakovne.adsb.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** One (time, value) sample for the charts. */
data class ChartPoint(
  val xMs: Long,
  val y: Double,
)

/**
 * A scrubable line chart: drag across it to inspect any sample; the tooltip
 * keeps the last inspected point after the finger lifts. Values and time of day
 * render below the canvas.
 */
@Composable
fun InteractiveLineChart(
  points: List<ChartPoint>,
  modifier: Modifier = Modifier,
  formatValue: (Double) -> String = { it.roundToInt().toString() },
  formatTime: (Long) -> String = { formatClock(it) },
  lineColor: Color = MaterialTheme.colorScheme.primary,
) {
  if (points.size < 2) {
    Text(
      text = "No altitude history yet",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = modifier.padding(8.dp),
    )
    return
  }

  var scrubIndex by remember { mutableStateOf<Int?>(null) }
  val index = (scrubIndex ?: points.lastIndex).coerceIn(0, points.lastIndex)

  Column(modifier = modifier.fillMaxWidth().testTag("lineChart")) {
    Canvas(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(160.dp)
          .pointerInput(points.size) {
            detectHorizontalDragGestures { change, _ ->
              change.consume()
              val width = size.width
              if (width > 0) {
                scrubIndex =
                  ((change.position.x / width) * (points.size - 1))
                    .roundToInt()
                    .coerceIn(0, points.size - 1)
              }
            }
          },
    ) {
      drawChart(points, index, lineColor)
    }
    val shown = points[index]
    Text(
      text = "${formatValue(shown.y)}  ·  ${formatTime(shown.xMs)}",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(top = 4.dp, start = 4.dp),
    )
  }
}

private fun DrawScope.drawChart(
  points: List<ChartPoint>,
  focusIndex: Int,
  lineColor: Color,
) {
  // The stored trail is not guaranteed ascending in time; sort and collapse
  // duplicate timestamps so a replay cannot draw doubled or backwards segments.
  val cleaned = ArrayList<ChartPoint>(points.size)
  points.sortedBy { it.xMs }.forEach { p ->
    val last = cleaned.lastOrNull()
    if (last != null && last.xMs == p.xMs) cleaned[cleaned.lastIndex] = p else cleaned.add(p)
  }
  if (cleaned.size < 2) return
  val focus = cleaned[focusIndex.coerceIn(0, cleaned.lastIndex)]

  val minX = cleaned.first().xMs.toDouble()
  val maxX = cleaned.last().xMs.toDouble()
  var minY = cleaned.minOf { it.y }
  var maxY = cleaned.maxOf { it.y }
  if (minY == maxY) {
    minY -= 1
    maxY += 1
  }
  val pad = (maxY - minY) * 0.1
  minY -= pad
  maxY += pad

  fun px(x: Double): Float = if (maxX == minX) size.width / 2f else ((x - minX) / (maxX - minX) * size.width).toFloat()

  fun py(y: Double): Float = (size.height - ((y - minY) / (maxY - minY) * size.height)).toFloat()

  val area = Path()
  area.moveTo(px(cleaned.first().xMs.toDouble()), size.height)
  cleaned.forEach { area.lineTo(px(it.xMs.toDouble()), py(it.y)) }
  area.lineTo(px(cleaned.last().xMs.toDouble()), size.height)
  area.close()
  drawPath(area, lineColor.copy(alpha = 0.15f))

  val line = Path()
  cleaned.forEachIndexed { i, p ->
    if (i == 0) line.moveTo(px(p.xMs.toDouble()), py(p.y)) else line.lineTo(px(p.xMs.toDouble()), py(p.y))
  }
  drawPath(
    line,
    lineColor,
    style =
      Stroke(
        width = with(density) { 2.5.dp.toPx() },
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
      ),
  )

  val focusCenter = Offset(px(focus.xMs.toDouble()), py(focus.y))
  drawCircle(color = lineColor, radius = 10f, center = focusCenter, alpha = 0.35f)
  drawCircle(color = lineColor, radius = 5f, center = focusCenter)
}

/** "14:05" from epoch millis, locale-neutral. */
fun formatClock(epochMs: Long): String {
  val cal = Calendar.getInstance(TimeZone.getDefault(), Locale.ROOT)
  cal.timeInMillis = epochMs
  return "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
}

/** "14:05, Mar 3" for timestamps that may be older than today. */
fun formatClockDate(epochMs: Long): String {
  val cal = Calendar.getInstance(TimeZone.getDefault(), Locale.ROOT)
  cal.timeInMillis = epochMs
  return "%02d:%02d, %s".format(
    cal.get(Calendar.HOUR_OF_DAY),
    cal.get(Calendar.MINUTE),
    SimpleDateFormat("MMM d", Locale.ROOT).format(cal.time),
  )
}
