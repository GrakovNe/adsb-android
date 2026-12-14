package org.grakovne.adsb.ui.activity

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.common.LocalNetworkAccess
import org.grakovne.adsb.ui.navigation.AppNavHost
import org.grakovne.adsb.ui.navigation.AppNavigationService
import org.grakovne.adsb.ui.theme.PocketAdsbTheme
import javax.inject.Inject

@AndroidEntryPoint
class AppActivity : ComponentActivity() {
  @Inject lateinit var channel: ReceiverChannel

  @Inject lateinit var preferences: ReceiverPreferences

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    setContent {
      val colorScheme by
        preferences.colorSchemeFlow.collectAsState(initial = preferences.getColorScheme())
      val materialYou by
        preferences.materialYouFlow.collectAsState(initial = preferences.getMaterialYou())

      PocketAdsbTheme(colorScheme, materialYou) {
        val navController = rememberNavController()
        val navigationService = remember(navController) { AppNavigationService(navController) }

        Box(modifier = Modifier.fillMaxSize()) {
          AppNavHost(
            navController = navController,
            navigationService = navigationService,
          )
          RequestLocalNetworkAndConnect(channel)
        }
      }
    }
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
