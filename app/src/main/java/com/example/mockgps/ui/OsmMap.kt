package com.example.mockgps.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.mockgps.GpsPoint
import com.example.mockgps.R
import com.example.mockgps.Route
import com.example.mockgps.ui.theme.AccentCyan
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

private const val DEFAULT_ZOOM = 13.0
private const val ROUTE_STROKE_WIDTH = 14f

/**
 * Full screen OpenStreetMap view (osmdroid).
 *
 * Tapping the map reports the tapped coordinate, markers for point A/B and the
 * route polyline are kept in sync with the given state.
 */
@Composable
fun OsmMap(
    pointA: GpsPoint?,
    pointB: GpsPoint?,
    route: Route?,
    onMapTap: (GpsPoint) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentOnMapTap by rememberUpdatedState(onMapTap)

    val mapView = remember(context) {
        configureOsmdroid(context)

        MapView(context).apply {
            setMultiTouchControls(true)
            controller.setZoom(DEFAULT_ZOOM)
            pointA?.let { start ->
                controller.setCenter(GeoPoint(start.latitude, start.longitude))
            }
        }
    }

    val markerA = remember(mapView, context) {
        Marker(mapView).apply {
            icon = ContextCompat.getDrawable(context, R.drawable.ic_marker_a)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
    }

    val markerB = remember(mapView, context) {
        Marker(mapView).apply {
            icon = ContextCompat.getDrawable(context, R.drawable.ic_marker_b)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
    }

    val routePolyline = remember(mapView) {
        Polyline().apply {
            setColor(AccentCyan.toArgb())
            setWidth(ROUTE_STROKE_WIDTH)
        }
    }

    val mapEventsOverlay = remember {
        MapEventsOverlay(
            object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                    p?.let { currentOnMapTap(GpsPoint(it.latitude, it.longitude)) }
                    return true
                }

                override fun longPressHelper(p: GeoPoint?): Boolean = false
            }
        )
    }

    DisposableEffect(mapView) {
        mapView.overlays.add(mapEventsOverlay)
        mapView.onResume()

        onDispose {
            mapView.onPause()
            mapView.overlays.remove(mapEventsOverlay)
            mapView.overlays.remove(routePolyline)
            mapView.overlays.remove(markerA)
            mapView.overlays.remove(markerB)
        }
    }

    // Recenter when the user sets a point (map tap or manual input).
    LaunchedEffect(pointA?.latitude, pointA?.longitude) {
        pointA?.let {
            mapView.controller.setCenter(GeoPoint(it.latitude, it.longitude))
        }
    }

    LaunchedEffect(pointB?.latitude, pointB?.longitude) {
        pointB?.let {
            mapView.controller.setCenter(GeoPoint(it.latitude, it.longitude))
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        onRelease = { view -> view.onPause() },
        update = { view ->
            syncMarker(view, markerA, pointA)
            syncMarker(view, markerB, pointB)
            syncPolyline(view, routePolyline, route)
            view.invalidate()
        }
    )
}

private fun configureOsmdroid(context: Context) {
    val configuration = Configuration.getInstance()

    configuration.load(
        context,
        context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE)
    )

    // Unique user agent so OSM tile servers reliably serve our requests.
    configuration.userAgentValue = "${context.packageName} (MockGPS Android app)"

    // Keep cache inside app-private storage (no external storage permissions needed).
    val basePath = File(context.filesDir, "osmdroid")
    configuration.osmdroidBasePath = basePath
    configuration.osmdroidTileCache = File(basePath, "tiles")
}

private fun syncMarker(mapView: MapView, marker: Marker, point: GpsPoint?) {
    val overlays = mapView.overlays

    if (point == null) {
        if (overlays.contains(marker)) overlays.remove(marker)
        return
    }

    marker.position = GeoPoint(point.latitude, point.longitude)
    if (!overlays.contains(marker)) overlays.add(marker)
}

private fun syncPolyline(mapView: MapView, polyline: Polyline, route: Route?) {
    val overlays = mapView.overlays
    val points = route?.points.orEmpty()

    if (points.size < 2) {
        if (overlays.contains(polyline)) overlays.remove(polyline)
        return
    }

    polyline.setPoints(points.map { GeoPoint(it.latitude, it.longitude) })
    polyline.setColor(AccentCyan.toArgb())
    polyline.setWidth(ROUTE_STROKE_WIDTH)
    if (!overlays.contains(polyline)) overlays.add(polyline)
}
