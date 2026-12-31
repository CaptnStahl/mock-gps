package com.example.mockgps.ui

import android.content.Context
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.mockgps.AppMode
import com.example.mockgps.CameraFocus
import com.example.mockgps.GpsPoint
import com.example.mockgps.MapStyle
import com.example.mockgps.R
import com.example.mockgps.Route
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.IconFactory
import org.maplibre.android.annotations.Marker
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.Polyline
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.OnMapReadyCallback
import org.maplibre.android.maps.Style

private const val DEFAULT_ZOOM = 12.0
private const val MIN_ZOOM = 2.0
private const val MAX_ZOOM = 19.0
private const val ROUTE_PADDING_PX = 72
private const val START_LATITUDE = 51.1657
private const val START_LONGITUDE = 10.4515

/**
 * MapLibre Native vector map using the free OpenFreeMap styles (no API key).
 * Markers use fixed-size vector icons so their screen size stays proportional
 * and stable while zooming; tapping a marker copies its coordinates.
 */
@Composable
fun RouteMap(
    mode: AppMode,
    mapStyle: MapStyle,
    singlePoint: GpsPoint?,
    pointA: GpsPoint?,
    pointB: GpsPoint?,
    route: Route?,
    cameraFocus: CameraFocus?,
    fitRouteEvent: Long,
    bottomInsetPx: Int,
    onMapClick: (GpsPoint) -> Unit,
    onMarkerClick: (GpsPoint) -> Unit,
    onMapReadyChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var retryKey by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(retryKey, ready) {
        if (ready) return@LaunchedEffect
        kotlinx.coroutines.delay(20_000)
        if (!ready && loadError == null) {
            loadError = "Map style did not load"
        }
    }

    DisposableEffect(ready) {
        onMapReadyChanged(ready)
        onDispose { onMapReadyChanged(false) }
    }

    val controller = remember(context) { MapController(context) }
    controller.onMapClick = onMapClick
    controller.onMarkerClick = onMarkerClick
    controller.onReady = {
        ready = true
        loadError = null
    }
    controller.onError = { message ->
        loadError = message
        ready = false
    }

    Box(modifier = modifier.fillMaxSize()) {
        androidx.compose.runtime.key(retryKey) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    try {
                        MapLibre.getInstance(ctx.applicationContext)
                        val mapView = MapView(ctx)
                        mapView.onCreate(null)
                        controller.attach(mapView)
                        mapView
                    } catch (error: Throwable) {
                        val msg = error.message ?: "MapLibre could not be initialized"
                        loadError = msg
                        ready = false
                        android.view.View(ctx)
                    }
                },
                update = { _ ->
                    controller.sync(
                        mode = mode,
                        style = mapStyle,
                        singlePoint = singlePoint,
                        pointA = pointA,
                        pointB = pointB,
                        route = route,
                        cameraFocus = cameraFocus,
                        fitRouteEvent = fitRouteEvent,
                        bottomPaddingPx = bottomInsetPx
                    )
                }
            )
        }

        DisposableEffect(lifecycleOwner, retryKey) {
            val observer = LifecycleEventObserver { _, event ->
                controller.mapView?.let { view ->
                    when (event) {
                        Lifecycle.Event.ON_START -> view.onStart()
                        Lifecycle.Event.ON_RESUME -> view.onResume()
                        Lifecycle.Event.ON_PAUSE -> view.onPause()
                        Lifecycle.Event.ON_STOP -> view.onStop()
                        Lifecycle.Event.ON_DESTROY -> view.onDestroy()
                        else -> Unit
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            // The composable can be entered while the activity is already started/resumed;
            // forward the current state once so the native map is never left inactive.
            val currentState = lifecycleOwner.lifecycle.currentState
            controller.mapView?.let { view ->
                if (currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStart()
                if (currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onResume()
            }
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                if (lifecycleOwner.lifecycle.currentState != Lifecycle.State.DESTROYED) {
                    controller.mapView?.onDestroy()
                }
                controller.detach()
            }
        }

        if (!ready) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                if (loadError != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.map_error),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = {
                            loadError = null
                            retryKey += 1
                        }) {
                            Text(stringResource(R.string.map_retry))
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(40.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.map_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Holds native map objects and synchronizes them with Compose state. */
private class MapController(private val context: Context) {

    var mapView: MapView? = null
        private set
    private var map: MapLibreMap? = null
    private var markers = mutableListOf<Marker>()
    private var polylines = mutableListOf<Polyline>()
    private val markerPoints = mutableMapOf<Long, GpsPoint>()
    private var appliedStyle: MapStyle? = null
    private var lastCameraFocusId: Long = -1L
    private var lastFitRouteEvent: Long = -1L
    private var lastBottomPaddingPx = -1
    private var lastAnnotationsSignature: String? = null
    private var pendingCameraFocus: CameraFocus? = null

    var onMapClick: ((GpsPoint) -> Unit)? = null
    var onMarkerClick: ((GpsPoint) -> Unit)? = null
    var onReady: (() -> Unit)? = null
    var onError: ((String?) -> Unit)? = null

    fun attach(view: MapView) {
        mapView = view
        view.addOnDidFailLoadingMapListener { message -> onError?.invoke(message) }
        view.addOnDidFinishLoadingStyleListener { onReady?.invoke() }
        view.getMapAsync(OnMapReadyCallback { readyMap ->
            map = readyMap
            readyMap.setMinZoomPreference(MIN_ZOOM)
            readyMap.setMaxZoomPreference(MAX_ZOOM)
            readyMap.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isCompassEnabled = true
                isAttributionEnabled = true
                isLogoEnabled = true
            }
            readyMap.addOnMapClickListener { latLng ->
                onMapClick?.invoke(GpsPoint(latLng.latitude, latLng.longitude))
                true
            }
            readyMap.setOnMarkerClickListener { marker ->
                markerPoints[marker.id]?.let { point -> onMarkerClick?.invoke(point) }
                true
            }
            appliedStyle = null
            pendingCameraFocus?.let { focus -> moveTo(focus) }
            pendingCameraFocus = null
            applyStyleFromPending()
        })
    }

    fun detach() {
        mapView = null
        map = null
        markers = mutableListOf()
        polylines = mutableListOf()
        markerPoints.clear()
        appliedStyle = null
        lastAnnotationsSignature = null
        lastBottomPaddingPx = -1
    }

    private var pendingStyle: MapStyle = MapStyle.DARK
    private var pendingMode: AppMode = AppMode.SINGLE
    private var pendingSinglePoint: GpsPoint? = null
    private var pendingPointA: GpsPoint? = null
    private var pendingPointB: GpsPoint? = null
    private var pendingRoute: Route? = null
    private var hasInitialCamera = false

    fun sync(
        mode: AppMode,
        style: MapStyle,
        singlePoint: GpsPoint?,
        pointA: GpsPoint?,
        pointB: GpsPoint?,
        route: Route?,
        cameraFocus: CameraFocus?,
        fitRouteEvent: Long,
        bottomPaddingPx: Int
    ) {
        pendingStyle = style
        pendingMode = mode
        pendingSinglePoint = singlePoint
        pendingPointA = pointA
        pendingPointB = pointB
        pendingRoute = route

        val readyMap = map ?: return
        applyStyleFromPending()
        if (lastBottomPaddingPx != bottomPaddingPx) {
            lastBottomPaddingPx = bottomPaddingPx
            readyMap.setPadding(0, 0, 0, bottomPaddingPx)
        }
        renderAnnotations()

        if (cameraFocus != null && cameraFocus.eventId != lastCameraFocusId) {
            lastCameraFocusId = cameraFocus.eventId
            moveTo(cameraFocus)
            hasInitialCamera = true
        }

        if (fitRouteEvent != 0L && fitRouteEvent != lastFitRouteEvent) {
            lastFitRouteEvent = fitRouteEvent
            fitRoute()
        }

        if (!hasInitialCamera) {
            hasInitialCamera = true
            val initial = pointA ?: singlePoint ?: GpsPoint(START_LATITUDE, START_LONGITUDE)
            readyMap.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(initial.latLng())
                        .zoom(DEFAULT_ZOOM)
                        .build()
                )
            )
        }
    }

    private fun applyStyleFromPending() {
        val readyMap = map ?: return
        if (appliedStyle == pendingStyle) return
        appliedStyle = pendingStyle
        lastAnnotationsSignature = null
        readyMap.setStyle(pendingStyle.styleUrl, Style.OnStyleLoaded {
            onReady?.invoke()
            renderAnnotations()
        })
    }

    private fun moveTo(focus: CameraFocus) {
        val readyMap = map ?: run {
            pendingCameraFocus = focus
            return
        }
        val update = if (focus.zoom != null) {
            CameraUpdateFactory.newLatLngZoom(focus.point.latLng(), focus.zoom)
        } else {
            CameraUpdateFactory.newLatLng(focus.point.latLng())
        }
        readyMap.animateCamera(update, 450)
    }

    private fun fitRoute() {
        val readyMap = map ?: return
        val coordinates = buildList {
            pendingRoute?.points?.forEach { add(it.latLng()) }
            pendingPointA?.let { add(it.latLng()) }
            pendingPointB?.let { add(it.latLng()) }
        }
        if (coordinates.isEmpty()) return
        if (coordinates.size == 1) {
            readyMap.animateCamera(CameraUpdateFactory.newLatLngZoom(coordinates.first(), DEFAULT_ZOOM), 450)
            return
        }
        val bounds = coordinates.fold(LatLngBounds.from(coordinates.first().latitude, coordinates.first().longitude, coordinates.first().latitude, coordinates.first().longitude)) { acc, point ->
            acc.include(point)
        }
        readyMap.animateCamera(
            CameraUpdateFactory.newLatLngBounds(bounds, ROUTE_PADDING_PX),
            500
        )
    }

    private fun renderAnnotations() {
        val readyMap = map ?: return
        if (readyMap.style == null) return

        val signature = listOf(
            pendingMode.name,
            pendingSinglePoint?.latitude?.toString(),
            pendingSinglePoint?.longitude?.toString(),
            pendingPointA?.latitude?.toString(),
            pendingPointA?.longitude?.toString(),
            pendingPointB?.latitude?.toString(),
            pendingPointB?.longitude?.toString(),
            pendingRoute?.points?.size?.toString(),
            pendingRoute?.distanceMeters?.toString()
        ).joinToString("|")
        if (signature == lastAnnotationsSignature) return
        lastAnnotationsSignature = signature

        markers.forEach { it.remove() }
        polylines.forEach { it.remove() }
        markers = mutableListOf()
        polylines = mutableListOf()
        markerPoints.clear()

        val iconFactory = IconFactory.getInstance(context)
        val iconSingle = iconFactory.fromResource(R.drawable.ic_marker_single)
        val iconA = iconFactory.fromResource(R.drawable.ic_marker_a)
        val iconB = iconFactory.fromResource(R.drawable.ic_marker_b)

        fun addMarker(point: GpsPoint, icon: org.maplibre.android.annotations.Icon) {
            val marker = readyMap.addMarker(
                MarkerOptions().position(point.latLng()).icon(icon)
            ) ?: return
            markerPoints[marker.id] = point
            markers.add(marker)
        }

        pendingRoute?.let { activeRoute ->
            if (!activeRoute.isEmpty) {
                val options = PolylineOptions()
                    .addAll(activeRoute.points.map { it.latLng() })
                    .color(Color.parseColor("#38BDF8"))
                    .width(5f)
                    .alpha(0.95f)
                readyMap.addPolyline(options)?.let { polylines.add(it) }
            }
        }

        when (pendingMode) {
            AppMode.SINGLE -> pendingSinglePoint?.let { addMarker(it, iconSingle) }
            AppMode.ROUTE -> {
                pendingPointA?.let { addMarker(it, iconA) }
                pendingPointB?.let { addMarker(it, iconB) }
            }
        }
    }
}

private fun GpsPoint.latLng(): LatLng = LatLng(latitude, longitude)
