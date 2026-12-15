package org.grakovne.adsb.ui.activity

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.common.LocalNetworkAccess
import org.grakovne.adsb.ui.LocalUnitSystem
import org.grakovne.adsb.ui.navigation.AppNavHost
import org.grakovne.adsb.ui.navigation.AppNavigationService
import org.grakovne.adsb.ui.navigation.aircraftRoute
import org.grakovne.adsb.ui.theme.PocketAdsbTheme
import javax.inject.Inject

@AndroidEntryPoint
class AppActivity : ComponentActivity() {
  @Inject lateinit var channel: ReceiverChannel

  @Inject lateinit var preferences: ReceiverPreferences

  /** ICAOs requested through notification taps, consumed by the nav host. */
  val pendingAircraft = MutableStateFlow<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    savedInstanceState?.getString(EXTRA_ICAO)?.let { pendingAircraft.value = it }
    intent?.getStringExtra(EXTRA_ICAO)?.let { pendingAircraft.value = it }

    setContent {
      val colorScheme by
        preferences.colorSchemeFlow.collectAsState(initial = preferences.getColorScheme())
      val materialYou by
        preferences.materialYouFlow.collectAsState(initial = preferences.getMaterialYou())
      val unitSystem by
        preferences.unitSystemFlow.collectAsState(initial = preferences.getUnitSystem())

      CompositionLocalProvider(LocalUnitSystem provides unitSystem) {
        PocketAdsbTheme(colorScheme, materialYou) {
          val navController = rememberNavController()
          val navigationService = remember(navController) { AppNavigationService(navController) }

          // UiAutomator sees testTags as view ids only when this platform
          // semantics property is on; the acceptance suite relies on it.
          Box(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
            AppNavHost(
              navController = navController,
              navigationService = navigationService,
            )
            RequestLocalNetworkAndConnect(channel)
            NavigateToPendingAircraft(navController, pendingAircraft)
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    intent.getStringExtra(EXTRA_ICAO)?.let { pendingAircraft.value = it }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    pendingAircraft.value?.let { outState.putString(EXTRA_ICAO, it) }
  }

  companion object {
    const val EXTRA_ICAO = "extra_icao"
  }
}

/**
 * Android 17+ blocks LAN sockets until ACCESS_LOCAL_NETWORK is granted, so ask for
 * it once on launch and only then start the receiver session. On older systems the
 * permission is not required and the connection starts right away.
 */
@Composable
private fun RequestLocalNetworkAndConnect(channel: ReceiverChannel) {
  val context = LocalContext.current
  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      if (it) channel.connectIfConfigured()
    }

  LaunchedEffect(Unit) {
    if (LocalNetworkAccess.isGranted(context)) {
      channel.connectIfConfigured()
    } else {
      launcher.launch(LocalNetworkAccess.permission)
    }
  }
}

/** A watched-flight notification tap lands here: jump to that aircraft's detail. */
@Composable
private fun NavigateToPendingAircraft(
  navController: androidx.navigation.NavHostController,
  pending: MutableStateFlow<String?>,
) {
  LaunchedEffect(Unit) {
    pending
      .filterNotNull()
      .collect { icao ->
        navController.navigate(aircraftRoute(icao)) { launchSingleTop = true }
        pending.value = null
      }
  }
}
