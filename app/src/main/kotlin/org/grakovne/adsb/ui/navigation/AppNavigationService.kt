package org.grakovne.adsb.ui.navigation

import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController

/** Typed navigation commands, mirroring how the lissen app drives its NavHost. */
class AppNavigationService(
  private val host: NavHostController,
) {
  fun showTraffic(clearHistory: Boolean = false) {
    host.navigate(ROUTE_TRAFFIC) {
      val startId = host.graph.findStartDestination().id
      popUpTo(startId) {
        inclusive = clearHistory
        saveState = !clearHistory
      }
      launchSingleTop = true
      restoreState = !clearHistory
    }
  }

  fun showMap(icao: String? = null) {
    host.navigate(mapRoute(icao)) {
      val startId = host.graph.findStartDestination().id
      popUpTo(startId) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  fun showStats() {
    host.navigate(ROUTE_STATS) {
      val startId = host.graph.findStartDestination().id
      popUpTo(startId) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  fun showSettings() {
    host.navigate(ROUTE_SETTINGS) {
      val startId = host.graph.findStartDestination().id
      popUpTo(startId) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  fun showHelp() {
    host.navigate(ROUTE_HELP) { launchSingleTop = true }
  }

  fun showAircraft(icao: String) {
    host.navigate(aircraftRoute(icao)) { launchSingleTop = true }
  }

  /** Bottom-bar tap: switch between the four top-level tabs. */
  fun showTab(route: String) {
    when (route) {
      ROUTE_MAP -> showMap()
      ROUTE_STATS -> showStats()
      ROUTE_SETTINGS -> showSettings()
      else -> showTraffic()
    }
  }

  fun goBack() {
    if (host.previousBackStackEntry != null) {
      host.popBackStack()
    }
  }
}
