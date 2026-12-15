package org.grakovne.adsb.ui

import android.content.Context
import org.grakovne.adsb.R
import org.grakovne.adsb.traffic.Aircraft

/**
 * Human "3 min ago" strings, localized through resources.
 *
 * Aircraft carry two clocks: the board's monotonic capture time (comparable only
 * against the board's own now) and a phone-clock estimate anchored when the board
 * clock was seen. Ages use the wall estimate when available, so aircraft from an
 * earlier receiver boot still show a truthful age.
 */
object TimeAgo {
  fun format(
    context: Context,
    lastSeenMs: Long,
    nowMs: Long = System.currentTimeMillis(),
  ): String {
    if (lastSeenMs <= 0) return context.getString(R.string.traffic_ago_never)
    val seconds = ((nowMs - lastSeenMs) / 1000).coerceAtLeast(0)
    return when {
      seconds < 60 -> context.getString(R.string.traffic_ago_seconds, seconds)
      seconds < 3600 -> context.getString(R.string.traffic_ago_minutes, seconds / 60)
      seconds < 86_400 -> context.getString(R.string.traffic_ago_hours, seconds / 3600)
      else -> context.getString(R.string.traffic_ago_days, seconds / 86_400)
    }
  }

  fun formatAircraft(
    context: Context,
    aircraft: Aircraft,
    nowMs: Long = System.currentTimeMillis(),
  ): String {
    val wall = aircraft.lastSeenWallMs
    if (wall > 0) return format(context, wall, nowMs)
    if (aircraft.sessionStale) return context.getString(R.string.traffic_ago_previous)
    // No anchor and no stored wall: the board's monotonic stamps have no phone
    // time to map onto, and ageing against the newest frame would pin every
    // age at zero. Say so instead of inventing a timestamp.
    return context.getString(R.string.traffic_ago_no_clock)
  }
}
