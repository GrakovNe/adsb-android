package org.grakovne.adsb.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import org.grakovne.adsb.traffic.AltPoint

/**
 * A minimal altitude trail: altitude vs capture order, drawn as a single glowing
 * polyline. No axes — the values live in the text tiles around it.
 */
@Composable
fun Sparkline(
  points: List<AltPoint>,
  modifier: Modifier = Modifier,
) {
  if (points.size < 2) return

  val lineColor = MaterialTheme.colorScheme.primary

  Canvas(modifier = modifier.fillMaxWidth().height(64.dp)) {
    val minAlt = points.minOf { it.ft }.toFloat()
    val maxAlt = points.maxOf { it.ft }.toFloat()
    val span = (maxAlt - minAlt).coerceAtLeast(1f)
    val stepX = size.width / (points.size - 1)

    val path = Path()
    points.forEachIndexed { i, p ->
      val x = i * stepX
      val y = size.height - ((p.ft - minAlt) / span) * size.height
      if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }

    // soft glow under the line
    drawPath(
      path = path,
      color = lineColor.copy(alpha = 0.25f),
      style = Stroke(width = 6.dp.toPx()),
    )
    drawPath(path = path, color = lineColor, style = Stroke(width = 2.dp.toPx()))

    // current altitude marker
    val last = points.last()
    drawCircle(
      color = lineColor,
      radius = 4.dp.toPx(),
      center = Offset((points.size - 1) * stepX, size.height - ((last.ft - minAlt) / span) * size.height),
    )
  }
}
