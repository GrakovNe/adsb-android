package org.grakovne.adsb.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.grakovne.adsb.R
import org.grakovne.adsb.common.ColorScheme
import org.grakovne.adsb.persistence.entity.PositionEntity
import org.grakovne.adsb.traffic.Aircraft
import org.grakovne.adsb.viewmodel.MapViewModel
import org.maplibre.android.annotations.Icon
import org.maplibre.android.annotations.IconFactory
import org.maplibre.android.annotations.Marker
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.Polyline
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

/** Aircraft positions on an OpenFreeMap vector canvas, with the selected one's trail. */
@Composable
fun MapScreen(
  viewModel: MapViewModel,
  onAircraftClick: (String) -> Unit,
) {
  val snapshot by viewModel.snapshot.collectAsState()
  val selected by viewModel.selectedIcao.collectAsState()
  val trail by viewModel.selectedTrail.collectAsState()
  val scheme by viewModel.colorScheme.collectAsState()
  val context = LocalContext.current
  val positioned = snapshot.aircraft.filter { it.position != null }
  val selectedAircraft = positioned.firstOrNull { it.icao == selected }
  // The basemap follows the app theme so a light app never shows a black map.
  val isDark =
    when (scheme) {
      ColorScheme.DARK, ColorScheme.BLACK -> true
      ColorScheme.LIGHT -> false
      ColorScheme.FOLLOW_SYSTEM -> isSystemInDarkTheme()
    }

  // MapLibre hands the map back asynchronously; hold it in state so the sync
  // effect below re-runs once it is ready.
  var map by remember { mutableStateOf<MapLibreMap?>(null) }
  val markers = remember { HashMap<String, Marker>() }
  val icons = remember { HashMap<String, Icon>() }
  val iconFactory = remember(context) { IconFactory.getInstance(context) }
  var trailLine by remember { mutableStateOf<Polyline?>(null) }
  var lastSelected by remember { mutableStateOf<String?>(null) }
  var fitted by remember { mutableStateOf(false) }

  val mapView =
    remember(context) {
      MapView(context).apply {
        getMapAsync { m ->
          map = m
          m.addOnMapClickListener {
            viewModel.select(null)
            true
          }
          m.setOnMarkerClickListener { marker ->
            markers.entries
              .firstOrNull { it.value == marker }
              ?.key
              ?.let(viewModel::select)
            true
          }
        }
      }
    }

  // MapLibre only loads tiles while the view is resumed; forward the lifecycle
  // so the map stops pulling tiles with the app in the pocket.
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, mapView) {
    val observer =
      LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_START -> mapView.onStart()
          Lifecycle.Event.ON_RESUME -> mapView.onResume()
          Lifecycle.Event.ON_PAUSE -> mapView.onPause()
          Lifecycle.Event.ON_STOP -> mapView.onStop()
          Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
          else -> Unit
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(map, isDark) {
    map?.setStyle(if (isDark) STYLE_DARK else STYLE_LIGHT)
  }

  LaunchedEffect(map, positioned, selected, trail) {
    val m = map ?: return@LaunchedEffect
    // Selection drives the marker highlight; rebuild markers when it changes so
    // the chosen aircraft switches to the amber blip.
    if (selected != lastSelected) {
      markers.values.forEach { m.removeMarker(it) }
      markers.clear()
      lastSelected = selected
    }
    syncMarkers(m, positioned, selected, markers, icons, iconFactory)
    trailLine = syncTrail(m, selected, trail, trailLine)
    if (!fitted && positioned.isNotEmpty()) {
      fitted = true
      fitBounds(m, positioned)
    }
  }

  Box(modifier = Modifier.fillMaxSize().testTag("mapScreen")) {
    AndroidView(
      factory = { mapView },
      modifier = Modifier.fillMaxSize(),
    )

    if (positioned.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
          text = stringResource(R.string.map_empty),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    selectedAircraft?.let { ac ->
      Card(
        modifier =
          Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("selectedAircraftCard"),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = ac.callsign ?: ac.icao,
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text =
                buildString {
                  append(ac.icao)
                  ac.altitudes
                    .lastOrNull()
                    ?.ft
                    ?.let { append(" · $it ft") }
                  ac.groundSpeed?.let { append(" · $it kt") }
                },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TextButton(onClick = { onAircraftClick(ac.icao) }) {
            Text(stringResource(R.string.aircraft_details))
          }
        }
      }
    }
  }
}

private const val STYLE_DARK = "https://tiles.openfreemap.org/styles/dark"
private const val STYLE_LIGHT = "https://tiles.openfreemap.org/styles/positron"

private const val SELECTED_COLOR = "#FFFB8C00"
private const val NORMAL_COLOR = "#FF039BE5"
private const val TRAIL_COLOR = "#FF4FC3F7"

private fun syncMarkers(
  map: MapLibreMap,
  aircraft: List<Aircraft>,
  selected: String?,
  markers: HashMap<String, Marker>,
  icons: HashMap<String, Icon>,
  iconFactory: IconFactory,
) {
  aircraft.forEach { ac ->
    val pos = ac.position ?: return@forEach
    val isSelected = ac.icao == selected
    val marker =
      markers.getOrPut(ac.icao) {
        map.addMarker(
          MarkerOptions()
            .position(LatLng(pos.lat, pos.lon))
            .title(ac.callsign ?: ac.icao)
            .icon(iconFor(icons, iconFactory, ac.icao, isSelected)),
        )
      }
    if (marker.position.latitude != pos.lat || marker.position.longitude != pos.lon) {
      marker.setPosition(LatLng(pos.lat, pos.lon))
      map.updateMarker(marker)
    }
  }
}

private fun iconFor(
  icons: HashMap<String, Icon>,
  iconFactory: IconFactory,
  icao: String,
  isSelected: Boolean,
): Icon =
  icons.getOrPut("$icao|$isSelected") {
    iconFactory.fromBitmap(markerBitmap(if (isSelected) SELECTED_COLOR else NORMAL_COLOR))
  }

private fun syncTrail(
  map: MapLibreMap,
  selected: String?,
  trail: List<PositionEntity>,
  existing: Polyline?,
): Polyline? {
  existing?.let { map.removePolyline(it) }
  if (selected == null || trail.size < 2) return null
  return map.addPolyline(
    PolylineOptions()
      .addAll(trail.map { LatLng(it.lat, it.lon) })
      .color(Color.parseColor(TRAIL_COLOR))
      .width(3f),
  )
}

private fun fitBounds(
  map: MapLibreMap,
  aircraft: List<Aircraft>,
) {
  val points = aircraft.mapNotNull { ac -> ac.position?.let { LatLng(it.lat, it.lon) } }
  if (points.isEmpty()) return
  val bounds = LatLngBounds.fromLatLngs(points)
  map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 96))
}

/** A radar-blip bitmap: filled dot with a lighter ring, tinted per selection. */
private fun markerBitmap(hex: String): Bitmap {
  val size = 48
  val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bmp)
  val base = Color.parseColor(hex)
  val ring =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = size * 0.10f
      // ~45% alpha via ARGB bitmask; Color.parseColor yields a plain Int.
      setColor((base and 0x00FFFFFF) or (115 shl 24))
    }
  val fill =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      setColor(base)
    }
  val r = size / 2f
  canvas.drawCircle(r, r, r * 0.62f, ring)
  canvas.drawCircle(r, r, r * 0.40f, fill)
  return bmp
}
