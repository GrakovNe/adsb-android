package org.grakovne.adsb.common

import java.util.Locale
import kotlin.math.roundToLong

/** The two measurement traditions aviation displayware uses. */
enum class UnitSystem { IMPERIAL, METRIC }

object Units {
  private const val FT_TO_M = 0.3048
  private const val KT_TO_KMH = 1.852

  fun altitude(
    ft: Long?,
    system: UnitSystem,
  ): String =
    when {
      ft == null -> "—"
      system == UnitSystem.METRIC -> "${(ft * FT_TO_M).roundToLong().grouped()} m"
      else -> "${ft.grouped()} ft"
    }

  fun verticalSpeed(
    fpm: Long?,
    system: UnitSystem,
  ): String =
    when {
      fpm == null -> "—"

      // Feet per minute to metres per second: the /60 was missing before.
      system == UnitSystem.METRIC -> String.format(Locale.ROOT, "%+.1f m/s", fpm * FT_TO_M / 60)

      else -> "${String.format(Locale.ROOT, "%+d", fpm)} ft/min"
    }

  fun groundSpeed(
    kt: Long?,
    system: UnitSystem,
  ): String =
    when {
      kt == null -> "—"
      system == UnitSystem.METRIC -> "${(kt * KT_TO_KMH).roundToLong().grouped()} km/h"
      else -> "${kt.grouped()} kt"
    }

  fun airspeed(
    kt: Long?,
    type: String?,
    system: UnitSystem,
  ): String {
    val value =
      when {
        kt == null -> return "—"
        system == UnitSystem.METRIC -> (kt * KT_TO_KMH).roundToLong().grouped()
        else -> kt.grouped()
      }
    val unit = if (system == UnitSystem.METRIC) "km/h" else "kt"
    return if (type.isNullOrBlank()) "$value $unit" else "$value ${type.trim()} $unit"
  }

  private fun Long.grouped(): String = String.format(Locale.ROOT, "%,d", this)
}
