package org.grakovne.adsb.traffic

import org.grakovne.adsb.adsb.Df17
import org.grakovne.adsb.common.UnitSystem
import org.grakovne.adsb.common.Units
import kotlin.math.roundToLong

/** One-line human summary of a decoded frame: the frame table, cards and export show it. */
internal fun summarizeFrame(
  frame: Df17.Frame,
  units: UnitSystem = UnitSystem.IMPERIAL,
): String =
  buildString {
    when (frame.typeCode) {
      1L, 2L, 3L, 4L -> {
        append(frame.callsign ?: "?")
      }

      0L, 9L, 10L, 11L, 12L, 13L, 14L, 15L, 16L, 17L, 18L -> {
        append("ALT ${Units.altitude(frame.altitudeFt, units)}")
      }

      19L -> {
        frame.velocity?.let { v ->
          v.heading?.let { append("HDG %.1f° ".format(it)) }
          v.speed?.let { append(Units.airspeed(it, v.speedType, units) + " ") }
          v.vs?.let { append("VS ${Units.verticalSpeed(it, units)}") }
        }
      }

      20L, 21L, 22L -> {
        frame.altitudeM?.let {
          append("GNSS ${if (units == UnitSystem.METRIC) "$it m" else "${(it / 0.3048).roundToLong()} ft"}")
        }
      }

      28L -> {
        frame.status?.let { s ->
          if (s.subtype == 1L) append("squawk ${s.squawk}") else append("TC28 st${s.subtype}")
        }
      }

      29L -> {
        frame.target?.let { t ->
          t.selAltFt?.let { append("AP ${Units.altitude(it, units)} ") }
          t.qnhMbar?.let { append("QNH $it") }
        }
      }

      31L -> {
        frame.op?.let { append("v${it.version} SIL${it.sil} NACp${it.nacp}") }
      }

      else -> {
        append("TC${frame.typeCode}")
      }
    }
  }
