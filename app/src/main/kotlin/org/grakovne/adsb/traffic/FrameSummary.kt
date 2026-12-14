package org.grakovne.adsb.traffic

import org.grakovne.adsb.adsb.Df17

/** One-line human summary of a decoded frame: the frame table, cards and export show it. */
internal fun summarizeFrame(frame: Df17.Frame): String =
  buildString {
    when (frame.typeCode) {
      1L, 2L, 3L, 4L -> {
        append(frame.callsign ?: "?")
      }

      0L, 9L, 10L, 11L, 12L, 13L, 14L, 15L, 16L, 17L, 18L -> {
        frame.altitudeFt?.let { append("ALT $it ft") } ?: append("ALT —")
      }

      19L -> {
        frame.velocity?.let { v ->
          v.heading?.let { append("HDG %.1f° ".format(it)) }
          v.speed?.let { append("$it ${v.speedType ?: ""} ".trim()) }
          v.vs?.let { append("VS ${if (it > 0) "+" else ""}$it") }
        }
      }

      20L, 21L, 22L -> {
        frame.altitudeM?.let { append("GNSS $it m") }
      }

      28L -> {
        frame.status?.let { s ->
          if (s.subtype == 1L) append("squawk ${s.squawk}") else append("TC28 st${s.subtype}")
        }
      }

      29L -> {
        frame.target?.let { t ->
          t.selAltFt?.let { append("AP $it ft ") }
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
