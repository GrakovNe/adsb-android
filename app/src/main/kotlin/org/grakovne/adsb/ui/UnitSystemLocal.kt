package org.grakovne.adsb.ui

import androidx.compose.runtime.staticCompositionLocalOf
import org.grakovne.adsb.common.UnitSystem

// Provided at the activity root from preferences; screens and components read
// it instead of threading the system through every callback.
val LocalUnitSystem =
  staticCompositionLocalOf {
    UnitSystem.IMPERIAL
  }
