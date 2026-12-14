package org.grakovne.adsb.ui.activity

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import org.grakovne.adsb.AdsbApplication
import org.grakovne.adsb.ui.navigation.AppNavHost
import org.grakovne.adsb.ui.navigation.AppNavigationService
import org.grakovne.adsb.ui.theme.PocketAdsbTheme

class AppActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val graph = (application as AdsbApplication).graph

    setContent {
      val colorScheme by
        graph.preferences.colorSchemeFlow.collectAsState(initial = graph.preferences.getColorScheme())
      val materialYou by
        graph.preferences.materialYouFlow.collectAsState(initial = graph.preferences.getMaterialYou())

      PocketAdsbTheme(colorScheme, materialYou) {
        val navController = rememberNavController()
        val navigationService = remember(navController) { AppNavigationService(navController) }

        Box(modifier = Modifier.fillMaxSize()) {
          AppNavHost(
            navController = navController,
            navigationService = navigationService,
            graph = graph,
          )
        }
      }
    }
  }
}