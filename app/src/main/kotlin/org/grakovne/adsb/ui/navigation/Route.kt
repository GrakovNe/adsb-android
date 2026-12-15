package org.grakovne.adsb.ui.navigation

const val ROUTE_TRAFFIC = "traffic_screen"
const val ROUTE_MAP = "map_screen"
const val ROUTE_STATS = "stats_screen"
const val ROUTE_SETTINGS = "settings_screen"
const val ROUTE_HELP = "help_screen"
const val ROUTE_AIRCRAFT = "aircraft_screen"

const val ARG_ICAO = "icao"

const val ROUTE_AIRCRAFT_PATTERN = "$ROUTE_AIRCRAFT/{$ARG_ICAO}"

fun aircraftRoute(icao: String): String = "$ROUTE_AIRCRAFT/$icao"

/** Map accepts an optional preselected aircraft (from the detail screen). */
const val ROUTE_MAP_PATTERN = "$ROUTE_MAP?$ARG_ICAO={$ARG_ICAO}"

fun mapRoute(icao: String? = null): String = if (icao == null) ROUTE_MAP else "$ROUTE_MAP?$ARG_ICAO=$icao"
