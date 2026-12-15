package org.grakovne.adsb.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import org.grakovne.adsb.R
import org.grakovne.adsb.ui.screens.AircraftScreen
import org.grakovne.adsb.ui.screens.HelpScreen
import org.grakovne.adsb.ui.screens.MapScreen
import org.grakovne.adsb.ui.screens.SettingsScreen
import org.grakovne.adsb.ui.screens.StatsScreen
import org.grakovne.adsb.ui.screens.TrafficScreen
import org.grakovne.adsb.viewmodel.AircraftDetailViewModel
import org.grakovne.adsb.viewmodel.MapViewModel
import org.grakovne.adsb.viewmodel.SettingsViewModel
import org.grakovne.adsb.viewmodel.StatsViewModel
import org.grakovne.adsb.viewmodel.TrafficViewModel

private val enterTransition: EnterTransition =
  slideInHorizontally(initialOffsetX = { it }, animationSpec = tween()) +
    fadeIn(animationSpec = tween())

private val exitTransition: ExitTransition =
  slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween()) +
    fadeOut(animationSpec = tween())

private val popEnterTransition: EnterTransition =
  slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween()) +
    fadeIn(animationSpec = tween())

private val popExitTransition: ExitTransition =
  slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween()) +
    fadeOut(animationSpec = tween())

private data class Tab(
  val route: String,
  val labelRes: Int,
  val icon: ImageVector,
)

private val tabs =
  listOf(
    Tab(ROUTE_TRAFFIC, R.string.tab_traffic, Icons.Filled.Flight),
    Tab(ROUTE_MAP, R.string.tab_map, Icons.Filled.Map),
    Tab(ROUTE_STATS, R.string.tab_stats, Icons.Filled.Insights),
    Tab(ROUTE_SETTINGS, R.string.tab_settings, Icons.Filled.Settings),
  )

@Composable
fun AppNavHost(
  navController: NavHostController,
  navigationService: AppNavigationService,
) {
  val backStackEntry by navController.currentBackStackEntryAsState()
  // The map destination carries an optional argument, so its route pattern
  // ("map_screen?icao={icao}") never equals the tab's bare route; compare
  // the part before "?" or the bar hides itself on the map tab.
  val currentRoute = backStackEntry?.destination?.route?.substringBefore('?')
  val showBottomBar = tabs.any { it.route == currentRoute }

  Scaffold(
    bottomBar = {
      if (showBottomBar) {
        NavigationBar {
          tabs.forEach { tab ->
            NavigationBarItem(
              selected = currentRoute == tab.route,
              onClick = { navigationService.showTab(tab.route) },
              icon = { Icon(tab.icon, contentDescription = null) },
              label = { Text(stringResource(tab.labelRes)) },
            )
          }
        }
      }
    },
  ) { innerPadding ->
    NavHost(
      navController = navController,
      startDestination = ROUTE_TRAFFIC,
      modifier = Modifier.padding(innerPadding),
      enterTransition = { enterTransition },
      exitTransition = { exitTransition },
      popEnterTransition = { popEnterTransition },
      popExitTransition = { popExitTransition },
    ) {
      composable(ROUTE_TRAFFIC) {
        val viewModel: TrafficViewModel = hiltViewModel()
        TrafficScreen(
          viewModel = viewModel,
          onAircraftClick = navigationService::showAircraft,
        )
      }

      composable(
        route = ROUTE_MAP_PATTERN,
        arguments =
          listOf(
            navArgument(ARG_ICAO) {
              type = NavType.StringType
              nullable = true
              defaultValue = null
            },
          ),
      ) { entry ->
        val viewModel: MapViewModel = hiltViewModel()
        val preselect = entry.arguments?.getString(ARG_ICAO)
        androidx.compose.runtime.LaunchedEffect(preselect) {
          if (preselect != null) viewModel.select(preselect)
        }
        MapScreen(
          viewModel = viewModel,
          onAircraftClick = navigationService::showAircraft,
        )
      }

      composable(ROUTE_STATS) {
        val viewModel: StatsViewModel = hiltViewModel()
        StatsScreen(viewModel = viewModel)
      }

      composable(ROUTE_SETTINGS) {
        val viewModel: SettingsViewModel = hiltViewModel()
        SettingsScreen(
          viewModel = viewModel,
          onHelpClick = navigationService::showHelp,
        )
      }

      composable(ROUTE_HELP) {
        HelpScreen(onBack = navigationService::goBack)
      }

      composable(
        route = ROUTE_AIRCRAFT_PATTERN,
        arguments = listOf(navArgument(ARG_ICAO) { type = NavType.StringType }),
      ) {
        val viewModel: AircraftDetailViewModel = hiltViewModel()
        AircraftScreen(
          viewModel = viewModel,
          onBack = navigationService::goBack,
          onShowOnMap = { icao -> navigationService.showMap(icao) },
        )
      }
    }
  }
}
