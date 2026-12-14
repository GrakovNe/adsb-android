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
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Wifi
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
import org.grakovne.adsb.ui.screens.ConnectionScreen
import org.grakovne.adsb.ui.screens.StatusScreen
import org.grakovne.adsb.ui.screens.TrafficScreen
import org.grakovne.adsb.viewmodel.ConnectionViewModel
import org.grakovne.adsb.viewmodel.StatusViewModel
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
    Tab(ROUTE_TRAFFIC, R.string.traffic_title, Icons.Filled.Flight),
    Tab(ROUTE_STATUS, R.string.status_title, Icons.Filled.MonitorHeart),
    Tab(ROUTE_CONNECTION, R.string.connection_title, Icons.Filled.Wifi),
  )

@Composable
fun AppNavHost(
  navController: NavHostController,
  navigationService: AppNavigationService,
) {
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route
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

      composable(ROUTE_STATUS) {
        val viewModel: StatusViewModel = hiltViewModel()
        StatusScreen(viewModel = viewModel)
      }

      composable(ROUTE_CONNECTION) {
        val viewModel: ConnectionViewModel = hiltViewModel()
        ConnectionScreen(viewModel = viewModel)
      }

      composable(
        route = ROUTE_AIRCRAFT_PATTERN,
        arguments = listOf(navArgument(ARG_ICAO) { type = NavType.StringType }),
      ) { entry ->
        val icao = entry.arguments?.getString(ARG_ICAO).orEmpty()
        val viewModel: TrafficViewModel = hiltViewModel()
        AircraftScreen(
          icao = icao,
          viewModel = viewModel,
          onBack = navigationService::goBack,
        )
      }
    }
  }
}
