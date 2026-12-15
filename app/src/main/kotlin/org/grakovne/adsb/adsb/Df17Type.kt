package org.grakovne.adsb.adsb

import org.grakovne.adsb.R

/** Human-readable names for the DF17 type codes the stats and frame lists show. */
object Df17Type {
  fun labelRes(typeCode: Long): Int =
    when (typeCode) {
      0L -> R.string.df17_type_altitude
      1L, 2L, 3L, 4L -> R.string.df17_type_identification
      in 9L..18L -> R.string.df17_type_position
      19L -> R.string.df17_type_velocity
      in 20L..22L -> R.string.df17_type_position_gnss
      28L -> R.string.df17_type_status
      29L -> R.string.df17_type_target
      31L -> R.string.df17_type_op
      else -> R.string.df17_type_other
    }
}
