package org.grakovne.adsb.ui

import android.content.Context
import org.grakovne.adsb.R

/** Human "3 min ago" strings, localized through resources. */
object TimeAgo {
  fun format(
    context: Context,
    lastSeenMs: Long,
    nowMs: Long = System.currentTimeMillis(),
  ): String {
    if (lastSeenMs <= 0) return context.getString(R.string.traffic_ago_never)
    val seconds = ((nowMs - lastSeenMs) / 1000).coerceAtLeast(0)
    return when {
      seconds < 60 -> "$seconds ${context.getString(R.string.traffic_ago_seconds)}"
      seconds < 3600 -> "${seconds / 60} ${context.getString(R.string.traffic_ago_minutes)}"
      else -> "${seconds / 3600} ${context.getString(R.string.traffic_ago_hours)}"
    }
  }
}
