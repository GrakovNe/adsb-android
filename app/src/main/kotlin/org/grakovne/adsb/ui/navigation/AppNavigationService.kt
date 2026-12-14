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

  fun showStatus() {
    host.navigate(ROUTE_STATUS) {
      val startId = host.graph.findStartDestination().id
      popUpTo(startId) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  fun showConnection() {
    host.navigate(ROUTE_CONNECTION) {
      val startId = host.graph.findStartDestination().id
      popUpTo(startId) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  fun showAircraft(icao: String) {
    host.navigate(aircraftRoute(icao)) { launchSingleTop = true }
  }

  /** Bottom-bar tap: switch between the three top-level tabs. */
  fun showTab(route: String) {
    when (route) {
      ROUTE_STATUS -> showStatus()
      ROUTE_CONNECTION -> showConnection()
      else -> showTraffic()
    }
  }

  fun goBack() {
    if (host.previousBackStackEntry != null) {
      host.popBackStack()
    }
  }
}
