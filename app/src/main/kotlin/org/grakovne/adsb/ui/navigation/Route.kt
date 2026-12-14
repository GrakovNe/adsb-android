package org.grakovne.adsb.ui.navigation

const val ROUTE_TRAFFIC = "traffic_screen"
const val ROUTE_STATUS = "status_screen"
const val ROUTE_CONNECTION = "connection_screen"
const val ROUTE_AIRCRAFT = "aircraft_screen"

const val ARG_ICAO = "icao"

const val ROUTE_AIRCRAFT_PATTERN = "$ROUTE_AIRCRAFT/{$ARG_ICAO}"

fun aircraftRoute(icao: String): String = "$ROUTE_AIRCRAFT/$icao"
