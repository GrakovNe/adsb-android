package org.grakovne.adsb.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import org.grakovne.adsb.common.ColorScheme

private val LightColorScheme =
  lightColorScheme(
    primary = Beacon,
    secondary = Beacon,
    tertiary = Beacon,
    tertiaryContainer = LightBackground,
    background = LightBackground,
    surface = LightBackground,
    surfaceContainer = Color(0xFFEEEEEE),
  )

private val DarkColorScheme =
  darkColorScheme(
    primary = BeaconDimmed,
    secondary = BeaconDimmed,
    tertiary = BeaconDimmed,
    background = Night,
    surface = Night,
    surfaceContainer = DarkSurface,
    tertiaryContainer = Color(0xFF1A1A1A),
  )

private val BlackColorScheme =
  darkColorScheme(
    primary = BeaconDimmed,
    secondary = BeaconDimmed,
    tertiary = BeaconDimmed,
    background = Black,
    surface = Black,
    surfaceContainer = Color(0xFF101010),
    tertiaryContainer = Black,
  )

@Composable
fun PocketAdsbTheme(
  colorSchemePreference: ColorScheme,
  materialYouEnabled: Boolean,
  content: @Composable () -> Unit,
) {
  val view = LocalView.current
  val window = (view.context as? Activity)?.window

  val isDarkTheme =
    when (colorSchemePreference) {
      ColorScheme.FOLLOW_SYSTEM -> isSystemInDarkTheme()
      ColorScheme.LIGHT -> false
      ColorScheme.DARK -> true
      ColorScheme.BLACK -> true
    }

  SideEffect {
    window?.let {
      WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = !isDarkTheme
    }
  }

  val context = LocalContext.current

  val materialYouPreferred = Build.VERSION.SDK_INT > Build.VERSION_CODES.S && materialYouEnabled

  val colors =
    when {
      materialYouPreferred -> {
        if (isDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }

      colorSchemePreference == ColorScheme.BLACK -> {
        BlackColorScheme
      }

      isDarkTheme -> {
        DarkColorScheme
      }

      else -> {
        LightColorScheme
      }
    }

  MaterialTheme(colorScheme = colors, content = content)
}
