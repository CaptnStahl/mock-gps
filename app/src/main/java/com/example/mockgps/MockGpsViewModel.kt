package com.example.mockgps

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** Which point is set by tapping the map. */
enum class MapTarget { A, B }

/** Current state of the route request. */
enum class RouteStatus { IDLE, LOADING, STREET_ROUTE, DIRECT_LINE, ERROR }

class MockGpsViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var pointA by androidx.compose.runtime.mutableStateOf<GpsPoint?>(null)
        private set
    var pointB by androidx.compose.runtime.mutableStateOf<GpsPoint?>(null)
        private set
    var route by androidx.compose.runtime.mutableStateOf<Route?>(null)
        private set
    var routeStatus by androidx.compose.runtime.mutableStateOf(RouteStatus.IDLE)
        private set
    var speedKmh by androidx.compose.runtime.mutableStateOf(DEFAULT_SPEED_KMH)
    var mapTarget by androidx.compose.runtime.mutableStateOf(MapTarget.A)
    var isRunning by androidx.compose.runtime.mutableStateOf(false)
        private set
    var progressPercent by androidx.compose.runtime.mutableStateOf(0f)
        private set
    var remainingMeters by androidx.compose.runtime.mutableStateOf<Double?>(null)
        private set
    var arrived by androidx.compose.runtime.mutableStateOf(false)
        private set
    var mockLocationError by androidx.compose.runtime.mutableStateOf(false)
        private set

    init {
        restoreSettings()
    }

    // region Points

    fun selectMapTarget(target: MapTarget) {
        mapTarget = target
    }

    fun setPoint(target: MapTarget, point: GpsPoint) {
        if (!point.isValid()) return

        when (target) {
            MapTarget.A -> pointA = point
            MapTarget.B -> pointB = point
        }
        persistSettings()
        refreshRoute()
    }

    fun setManualPoint(target: MapTarget, latitudeText: String, longitudeText: String): Boolean {
        val latitude = latitudeText.trim().replace(',', '.').toDoubleOrNull() ?: return false
        val longitude = longitudeText.trim().replace(',', '.').toDoubleOrNull() ?: return false
        val point = GpsPoint(latitude, longitude)
        if (!point.isValid()) return false

        setPoint(target, point)
        return true
    }

    fun clearPoints() {
        pointA = null
        pointB = null
        route = null
        routeStatus = RouteStatus.IDLE
        persistSettings()
    }

    fun clearPoint(target: MapTarget) {
        when (target) {
            MapTarget.A -> pointA = null
            MapTarget.B -> {
                pointB = null
                route = null
                routeStatus = RouteStatus.IDLE
            }
        }
        persistSettings()
        if (pointA != null) refreshRoute()
    }

    // endregion

    // region Route

    fun refreshRoute() {
        val start = pointA
        val end = pointB

        if (start == null || end == null) {
            route = null
            routeStatus = RouteStatus.IDLE
            return
        }

        viewModelScope.launch {
            routeStatus = RouteStatus.LOADING

            when (val result = RouteClient.fetchStreetRoute(start, end)) {
                is RouteClient.RouteResult.StreetRoute -> {
                    route = result.route
                    routeStatus = RouteStatus.STREET_ROUTE
                }

                is RouteClient.RouteResult.DirectLine -> {
                    route = result.route
                    routeStatus = RouteStatus.DIRECT_LINE
                }

                is RouteClient.RouteResult.Failure -> {
                    route = RouteClient.buildDirectLine(start, end)
                    routeStatus = RouteStatus.DIRECT_LINE
                }
            }
        }
    }

    // endregion

    // region Simulation

    fun setSpeed(kilometersPerHour: Float) {
        speedKmh = kilometersPerHour.coerceIn(MIN_SPEED_KMH, MAX_SPEED_KMH)
        persistSettings()
    }

    fun startSimulation() {
        val start = pointA ?: return
        val end = pointB
        val activeRoute = if (end != null) route else null

        val simulation = RouteStorage.StoredSimulation(
            startPoint = start,
            endPoint = end,
            speedKmh = speedKmh,
            route = activeRoute
        )

        mockLocationError = false
        arrived = false
        progressPercent = 0f
        remainingMeters = activeRoute?.distanceMeters
        isRunning = true

        MockLocationService.start(getApplication(), simulation)
    }

    fun stopSimulation() {
        MockLocationService.stop(getApplication())
        isRunning = false
        arrived = false
        progressPercent = 0f
        remainingMeters = null
    }

    fun onProgressUpdate(percent: Float, arrived: Boolean, remaining: Double?) {
        progressPercent = percent
        this.arrived = arrived
        remainingMeters = remaining
        if (arrived) isRunning = false
    }

    fun onMockLocationError() {
        mockLocationError = true
        isRunning = false
    }

    // endregion

    // region Persistence

    private fun restoreSettings() {
        val latitudeA = preferences.getFloat(KEY_LATITUDE_A, Float.NaN).toDouble()
        val longitudeA = preferences.getFloat(KEY_LONGITUDE_A, Float.NaN).toDouble()
        if (!latitudeA.isNaN() && !longitudeA.isNaN()) {
            pointA = GpsPoint(latitudeA, longitudeA)
        }

        val latitudeB = preferences.getFloat(KEY_LATITUDE_B, Float.NaN).toDouble()
        val longitudeB = preferences.getFloat(KEY_LONGITUDE_B, Float.NaN).toDouble()
        if (!latitudeB.isNaN() && !longitudeB.isNaN()) {
            pointB = GpsPoint(latitudeB, longitudeB)
        }

        speedKmh = preferences.getFloat(KEY_SPEED_KMH, DEFAULT_SPEED_KMH)

        if (pointA != null && pointB != null) refreshRoute()
    }

    private fun persistSettings() {
        preferences.edit().apply {
            pointA?.let {
                putFloat(KEY_LATITUDE_A, it.latitude.toFloat())
                putFloat(KEY_LONGITUDE_A, it.longitude.toFloat())
            }
            pointB?.let {
                putFloat(KEY_LATITUDE_B, it.latitude.toFloat())
                putFloat(KEY_LONGITUDE_B, it.longitude.toFloat())
            }
            putFloat(KEY_SPEED_KMH, speedKmh)
        }.apply()
    }

    // endregion

    companion object {
        const val MIN_SPEED_KMH = 5f
        const val MAX_SPEED_KMH = 120f
        private const val DEFAULT_SPEED_KMH = 50f

        private const val PREFS_NAME = "mock_gps_prefs"
        private const val KEY_LATITUDE_A = "point_a_latitude"
        private const val KEY_LONGITUDE_A = "point_a_longitude"
        private const val KEY_LATITUDE_B = "point_b_latitude"
        private const val KEY_LONGITUDE_B = "point_b_longitude"
        private const val KEY_SPEED_KMH = "speed_kmh"
    }
}
