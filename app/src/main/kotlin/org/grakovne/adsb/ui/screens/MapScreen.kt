package org.grakovne.adsb.ui.screens

import android.graphics.Color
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
import org.grakovne.adsb.traffic.Aircraft
import org.grakovne.adsb.ui.TimeAgo
import org.grakovne.adsb.viewmodel.MapViewModel
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

/** Aircraft positions on an OpenStreetMap canvas, with the selected one's trail. */
@Composable
fun MapScreen(
  viewModel: MapViewModel,
  onAircraftClick: (String) -> Unit,
) {
  val snapshot by viewModel.snapshot.collectAsState()
  val selected by viewModel.selectedIcao.collectAsState()
  val trail by viewModel.selectedTrail.collectAsState()
  val context = LocalContext.current
  val positioned = snapshot.aircraft.filter { it.position != null }
  val selectedAircraft = positioned.firstOrNull { it.icao == selected }

  // Keyed by context: Marker objects belong to the MapView of their context.
  val markers = remember(context) { HashMap<String, Marker>() }
  // Keyed by context: drawables inflated from a stale context must not survive it.
  val icons = remember(context) { HashMap<String, android.graphics.drawable.Drawable>() }
  var fitted by remember(context) { mutableStateOf(false) }

  val mapView =
    remember(context) {
      MapView(context).apply {
        setTileSource(TileSourceFactory.MAPNIK)
        isTilesScaledToDpi = true
        zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        val receiver =
          object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: org.osmdroid.util.GeoPoint?): Boolean {
              viewModel.select(null)
              return true
            }

            override fun longPressHelper(p: org.osmdroid.util.GeoPoint?): Boolean = false
          }
        overlays.add(0, MapEventsOverlay(receiver))
      }
    }

  // osmdroid only downloads tiles while resumed; without this the map keeps
  // pulling tiles with the app in the pocket.
  val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, mapView) {
    val observer =
      LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_RESUME -> mapView.onResume()
          Lifecycle.Event.ON_PAUSE -> mapView.onPause()
          else -> Unit
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      mapView.onDetach()
    }
  }

  Box(modifier = Modifier.fillMaxSize().testTag("mapScreen")) {
    AndroidView(
      factory = { mapView },
      modifier = Modifier.fillMaxSize(),
      update = { map ->
        syncMarkers(map, positioned, markers, icons, selected) { icao -> viewModel.select(icao) }
        syncTrail(map, selected, trail)
        if (!fitted && positioned.isNotEmpty()) {
          fitted = true
          val points = positioned.mapNotNull { ac -> ac.position?.let { GeoPoint(it.lat, it.lon) } }
          if (points.isNotEmpty()) {
            map.zoomToBoundingBox(
              org.osmdroid.util.BoundingBox
                .fromGeoPoints(points),
              false,
              48,
            )
          }
        }
      },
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

private const val MAX_CACHED_ICONS = 512

private fun syncMarkers(
  map: MapView,
  aircraft: List<Aircraft>,
  markers: HashMap<String, Marker>,
  icons: HashMap<String, android.graphics.drawable.Drawable>,
  selected: String?,
  onSelect: (String) -> Unit,
) {
  val alive = aircraft.map { it.icao }.toSet()
  // Evict dead aircraft first; a full clear would thrash near the cap.
  if (icons.size > MAX_CACHED_ICONS) {
    icons.keys.filter { it.substringBefore('|') !in alive }.forEach { icons.remove(it) }
    if (icons.size > MAX_CACHED_ICONS) icons.clear()
  }
  markers.keys.filter { it !in alive }.forEach { icao ->
    markers.remove(icao)?.let { map.overlays.remove(it) }
  }
  aircraft.forEach { ac ->
    val pos = ac.position ?: return@forEach
    val marker =
      markers.getOrPut(ac.icao) {
        Marker(map).apply {
          setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
          map.overlays.add(this)
        }
      }
    marker.position = GeoPoint(pos.lat, pos.lon)
    marker.title = ac.callsign ?: ac.icao
    // Tinting a fresh drawable per update churned allocations on every
    // snapshot emission; one drawable per (icao, selection) is enough.
    marker.icon =
      icons.getOrPut("${ac.icao}|${ac.icao == selected}") {
        aircraftMarkerIcon(map.context, ac.icao == selected)
      }
    marker.setOnMarkerClickListener { _, _ ->
      onSelect(ac.icao)
      true
    }
  }
  map.invalidate()
}

private fun aircraftMarkerIcon(
  context: android.content.Context,
  isSelected: Boolean,
): android.graphics.drawable.Drawable {
  val tint =
    if (isSelected) {
      Color.parseColor("#FFFB8C00") // amber for the selected aircraft
    } else {
      Color.parseColor("#FF039BE5") // radar blue
    }
  val drawable =
    androidx.core.content.ContextCompat
      .getDrawable(context, android.R.drawable.ic_menu_compass)
      ?.mutate()
  drawable?.setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN)
  return drawable ?: android.graphics.drawable.ColorDrawable(tint)
}

private fun syncTrail(
  map: MapView,
  selected: String?,
  trail: List<org.grakovne.adsb.persistence.entity.PositionEntity>,
) {
  map.overlays.filterIsInstance<Polyline>().forEach { map.overlays.remove(it) }
  if (selected == null || trail.size < 2) {
    map.invalidate()
    return
  }
  val polyline =
    Polyline().apply {
      setPoints(trail.map { GeoPoint(it.lat, it.lon) })
      outlinePaint.color = Color.parseColor("#FF4FC3F7")
      outlinePaint.strokeWidth = 6f
    }
  map.overlays.add(polyline)
  map.invalidate()
}
