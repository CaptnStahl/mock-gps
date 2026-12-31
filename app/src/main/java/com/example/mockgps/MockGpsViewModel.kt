package com.example.mockgps

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/** Which point is currently edited by tapping the map or manual input. */
enum class MapTarget { SINGLE, A, B }

/** Current state of an OSRM route request. */
enum class RouteStatus { IDLE, LOADING, STREET_ROUTE, DIRECT_LINE, ERROR }

/** Current state of the Nominatim place search. */
enum class SearchStatus { IDLE, LOADING, FOUND, EMPTY, ERROR }

data class CameraFocus(
    val point: GpsPoint,
    val zoom: Double? = null,
    val eventId: Long = System.nanoTime()
)

class MockGpsViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = AppPreferences(application)
    private var routeRequestJob: Job? = null
    private var searchJob: Job? = null
    private var lastSearchRequestMs = 0L

    var mode by mutableStateOf(preferences.mode)
        private set
    var mapStyle by mutableStateOf(preferences.mapStyle)
        private set

    var singlePoint by mutableStateOf(preferences.singlePoint)
        private set
    var pointA by mutableStateOf(preferences.pointA)
        private set
    var pointB by mutableStateOf(preferences.pointB)
        private set
    var mapTarget by mutableStateOf(
        if (preferences.mode == AppMode.SINGLE) MapTarget.SINGLE else MapTarget.A
    )
        private set

    var route by mutableStateOf<Route?>(null)
        private set
    var routeStatus by mutableStateOf(RouteStatus.IDLE)
        private set

    var speedKmh by mutableStateOf(preferences.speedKmh)
        private set
    var repeatMode by mutableStateOf(preferences.repeatMode)
        private set

    var isRunning by mutableStateOf(false)
        private set
    var isPaused by mutableStateOf(false)
        private set
    var progressPercent by mutableStateOf(0f)
        private set
    var remainingMeters by mutableStateOf<Double?>(null)
        private set
    var totalMeters by mutableStateOf<Double?>(null)
        private set
    var etaSeconds by mutableStateOf<Long?>(null)
        private set
    var arrived by mutableStateOf(false)
        private set
    var mockLocationError by mutableStateOf(false)
        private set

    var favorites by mutableStateOf(preferences.getFavorites())
        private set
    var history by mutableStateOf(preferences.getHistory())
        private set

    var searchQuery by mutableStateOf("")
        private set
    var searchResults by mutableStateOf<List<SearchPlace>>(emptyList())
        private set
    var searchStatus by mutableStateOf(SearchStatus.IDLE)
        private set

    var infoPopupMode by mutableStateOf<AppMode?>(null)
        private set
    var infoResetDone by mutableStateOf(false)
        private set
    var cameraFocus by mutableStateOf<CameraFocus?>(null)
        private set
    var fitRouteEvent by mutableStateOf(0L)
        private set
    var statusMessage by mutableStateOf<String?>(null)
        private set

    init {
        if (mode == AppMode.ROUTE) refreshRoute()
    }

    // region Messages

    fun clearStatusMessage() {
        statusMessage = null
        infoResetDone = false
    }

    private fun showMessage(message: String) {
        statusMessage = message
    }

    // endregion

    // region Modes & info popups

    fun selectMode(newMode: AppMode) {
        if (mode == newMode) {
            maybeShowInfoPopup(newMode)
            return
        }
        mode = newMode
        preferences.mode = newMode
        mapTarget = if (newMode == AppMode.SINGLE) MapTarget.SINGLE else MapTarget.A
        maybeShowInfoPopup(newMode)
        if (newMode == AppMode.ROUTE) refreshRoute()
    }

    private fun maybeShowInfoPopup(targetMode: AppMode) {
        if (!preferences.isInfoDismissed(targetMode)) {
            infoPopupMode = targetMode
        }
    }

    fun dismissInfoPopup(dontShowAgain: Boolean) {
        infoPopupMode?.let { targetMode ->
            if (dontShowAgain) preferences.setInfoDismissed(targetMode, true)
        }
        infoPopupMode = null
    }

    fun resetInfoHints() {
        preferences.resetInfoHints()
        infoResetDone = true
    }

    fun updateMapStyle(style: MapStyle) {
        mapStyle = style
        preferences.mapStyle = style
    }

    // endregion

    // region Points

    fun selectMapTarget(target: MapTarget) {
        if (mode == AppMode.ROUTE && target == MapTarget.SINGLE) return
        if (mode == AppMode.SINGLE && target != MapTarget.SINGLE) return
        mapTarget = target
    }

    fun setMapPoint(point: GpsPoint) {
        if (!point.isValid()) return
        when (mapTarget) {
            MapTarget.SINGLE -> updateSinglePoint(point)
            MapTarget.A -> setPoint(MapTarget.A, point)
            MapTarget.B -> setPoint(MapTarget.B, point)
        }
    }

    fun updateSinglePoint(point: GpsPoint) {
        if (!point.isValid()) return
        singlePoint = point
        preferences.singlePoint = point
    }

    fun setPoint(target: MapTarget, point: GpsPoint) {
        if (!point.isValid()) return
        when (target) {
            MapTarget.SINGLE -> singlePoint = point.also { preferences.singlePoint = it }
            MapTarget.A -> pointA = point.also { preferences.pointA = it }
            MapTarget.B -> pointB = point.also { preferences.pointB = it }
        }
        if (mode == AppMode.ROUTE) refreshRoute()
    }

    fun clearPoints() {
        when (mode) {
            AppMode.SINGLE -> {
                singlePoint = null
                preferences.singlePoint = null
            }
            AppMode.ROUTE -> {
                pointA = null
                pointB = null
                preferences.pointA = null
                preferences.pointB = null
                route = null
                routeStatus = RouteStatus.IDLE
            }
        }
    }

    fun clearPoint(target: MapTarget) {
        when (target) {
            MapTarget.SINGLE -> {
                singlePoint = null
                preferences.singlePoint = null
            }
            MapTarget.A -> {
                pointA = null
                preferences.pointA = null
                if (mode == AppMode.ROUTE) refreshRoute()
            }
            MapTarget.B -> {
                pointB = null
                preferences.pointB = null
                route = null
                routeStatus = RouteStatus.IDLE
            }
        }
    }

    fun setManualPoint(target: MapTarget, latitudeText: String, longitudeText: String): Boolean {
        val latitude = latitudeText.trim().replace(',', '.').toDoubleOrNull() ?: return false
        val longitude = longitudeText.trim().replace(',', '.').toDoubleOrNull() ?: return false
        val point = GpsPoint(latitude, longitude)
        if (!point.isValid()) return false

        setPoint(target, point)
        focusOn(point, fitRoute = mode == AppMode.ROUTE && target != MapTarget.SINGLE)
        return true
    }

    // endregion

    // region Route (OSRM)

    fun refreshRoute() {
        routeRequestJob?.cancel()
        val start = pointA
        val end = pointB

        if (start == null || end == null) {
            route = null
            routeStatus = RouteStatus.IDLE
            totalMeters = null
            return
        }

        routeRequestJob = viewModelScope.launch {
            routeStatus = RouteStatus.LOADING
            when (val result = RouteClient.fetchStreetRoute(start, end)) {
                is RouteClient.RouteResult.StreetRoute -> {
                    route = result.route
                    totalMeters = result.route.distanceMeters
                    routeStatus = RouteStatus.STREET_ROUTE
                    fitRouteEvent = System.nanoTime()
                }

                is RouteClient.RouteResult.DirectLine -> {
                    route = result.route
                    totalMeters = result.route.distanceMeters
                    routeStatus = RouteStatus.DIRECT_LINE
                    fitRouteEvent = System.nanoTime()
                }

                is RouteClient.RouteResult.Failure -> {
                    route = RouteClient.buildDirectLine(start, end)
                    totalMeters = route?.distanceMeters
                    routeStatus = RouteStatus.DIRECT_LINE
                    showMessage("OSRM: ${result.message}")
                }
            }
        }
    }

    // endregion

    // region Search (Nominatim)

    fun onSearchQueryChange(query: String) {
        searchQuery = query
        searchJob?.cancel()
        if (query.isBlank()) {
            searchResults = emptyList()
            searchStatus = SearchStatus.IDLE
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val wait = MIN_SEARCH_INTERVAL_MS - (System.currentTimeMillis() - lastSearchRequestMs)
            if (wait > 0) delay(wait)
            lastSearchRequestMs = System.currentTimeMillis()

            searchStatus = SearchStatus.LOADING
            when (val result = NominatimClient.search(query)) {
                is NominatimClient.SearchResult.Found -> {
                    searchResults = result.places
                    searchStatus = SearchStatus.FOUND
                }
                NominatimClient.SearchResult.Empty -> {
                    searchResults = emptyList()
                    searchStatus = SearchStatus.EMPTY
                }
                is NominatimClient.SearchResult.Failure -> {
                    searchResults = emptyList()
                    searchStatus = SearchStatus.ERROR
                    showMessage("Nominatim: ${result.reason}")
                }
            }
        }
    }

    fun closeSearch() {
        searchJob?.cancel()
        searchQuery = ""
        searchResults = emptyList()
        searchStatus = SearchStatus.IDLE
    }

    fun selectSearchPlace(place: SearchPlace) {
        setMapPoint(place.point)
        focusOn(place.point)
        closeSearch()
    }

    // endregion

    // region Favorites & history

    fun addFavorite(name: String, point: GpsPoint) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || !point.isValid()) return
        val updated = favorites + FavoritePlace(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            point = point
        )
        favorites = updated
        preferences.saveFavorites(updated)
    }

    fun removeFavorite(id: String) {
        val updated = favorites.filterNot { it.id == id }
        favorites = updated
        preferences.saveFavorites(updated)
    }

    fun applyFavorite(favorite: FavoritePlace) {
        setMapPoint(favorite.point)
        focusOn(favorite.point)
    }

    fun applyHistory(entry: HistoryEntry) {
        if (entry.mode == AppMode.SINGLE) {
            selectMode(AppMode.SINGLE)
            updateSinglePoint(entry.pointA)
            focusOn(entry.pointA)
        } else {
            selectMode(AppMode.ROUTE)
            pointA = entry.pointA
            preferences.pointA = entry.pointA
            pointB = entry.pointB
            preferences.pointB = entry.pointB
            refreshRoute()
            focusOn(entry.pointA, zoom = 12.0)
        }
    }

    fun clearHistory() {
        history = emptyList()
        preferences.clearHistory()
    }

    private fun recordHistory(label: String, entryMode: AppMode, start: GpsPoint, end: GpsPoint?) {
        val entry = HistoryEntry(
            id = UUID.randomUUID().toString(),
            label = label,
            mode = entryMode,
            pointA = start,
            pointB = end,
            timestamp = System.currentTimeMillis()
        )
        val updated = buildList {
            add(entry)
            // Remove older duplicates with the same coordinates.
            preferences.getHistory().forEach { existing ->
                val same = existing.pointA.latitude == start.latitude &&
                    existing.pointA.longitude == start.longitude &&
                    existing.pointB?.latitude == end?.latitude &&
                    existing.pointB?.longitude == end?.longitude
                if (!same) add(existing)
            }
        }.take(MAX_HISTORY)
        history = updated
        preferences.saveHistory(updated)
    }

    // endregion

    // region Camera

    fun focusOn(point: GpsPoint, zoom: Double? = null, fitRoute: Boolean = false) {
        cameraFocus = CameraFocus(point = point, zoom = zoom)
        if (fitRoute) fitRouteEvent = System.nanoTime()
    }

    fun fitRoute() {
        fitRouteEvent = System.nanoTime()
    }

    // endregion

    // region Speed & repeat

    fun setSpeed(kilometersPerHour: Float) {
        val clamped = kilometersPerHour.coerceIn(MIN_SPEED_KMH, MAX_SPEED_KMH)
        speedKmh = clamped
        preferences.speedKmh = clamped
        if (isRunning) {
            MockLocationService.sendCommand(getApplication(), MockLocationService.ACTION_SET_SPEED, clamped)
        }
    }

    fun updateRepeatMode(value: RepeatMode) {
        repeatMode = value
        preferences.repeatMode = value
    }

    // endregion

    // region Simulation

    fun startSimulation() {
        val start = when (mode) {
            AppMode.SINGLE -> singlePoint
            AppMode.ROUTE -> pointA
        } ?: return

        val end = if (mode == AppMode.ROUTE) pointB else null
        var effectiveRoute = if (mode == AppMode.ROUTE) route else null

        if (mode == AppMode.ROUTE && end != null && effectiveRoute == null) {
            // OSRM still loading: use a temporary direct line so Start always works.
            val fallback = RouteClient.buildDirectLine(start, end)
            effectiveRoute = fallback
            route = fallback
            routeStatus = RouteStatus.DIRECT_LINE
            showMessage("OSRM route not available yet, using direct line")
        }

        val label = end?.let { _ ->
            val distanceKm = effectiveRoute?.distanceMeters?.div(1000.0)?.let { "%.1f km".format(it) } ?: "route"
            "$distanceKm → B"
        } ?: "%.4f, %.4f".format(start.latitude, start.longitude)

        recordHistory(label, mode, start, end)

        val simulation = RouteStorage.StoredSimulation(
            startPoint = start,
            endPoint = end,
            speedKmh = speedKmh,
            route = effectiveRoute,
            mode = mode,
            repeatMode = repeatMode
        )

        mockLocationError = false
        arrived = false
        isPaused = false
        progressPercent = 0f
        remainingMeters = effectiveRoute?.distanceMeters
        totalMeters = effectiveRoute?.distanceMeters
        etaSeconds = effectiveRoute?.let { (it.distanceMeters / (speedKmh / 3.6)).toLong() }
        isRunning = true

        MockLocationService.start(getApplication(), simulation)
    }

    fun pauseSimulation() {
        if (!isRunning) return
        isPaused = true
        MockLocationService.sendCommand(getApplication(), MockLocationService.ACTION_PAUSE)
    }

    fun resumeSimulation() {
        if (!isRunning) return
        isPaused = false
        MockLocationService.sendCommand(getApplication(), MockLocationService.ACTION_RESUME)
    }

    fun stopSimulation() {
        MockLocationService.stop(getApplication())
        isRunning = false
        isPaused = false
        arrived = false
        progressPercent = 0f
        remainingMeters = null
        etaSeconds = null
    }

    fun onProgressUpdate(
        percent: Float,
        arrived: Boolean,
        remaining: Double?,
        etaSeconds: Long?,
        paused: Boolean
    ) {
        progressPercent = percent
        this.arrived = arrived
        remainingMeters = remaining
        this.etaSeconds = etaSeconds
        isPaused = paused
        if (arrived) isRunning = false
    }

    fun onMockLocationError() {
        mockLocationError = true
        isRunning = false
        isPaused = false
    }

    // endregion

    companion object {
        const val MIN_SPEED_KMH = 5f
        const val MAX_SPEED_KMH = 120f
        private const val SEARCH_DEBOUNCE_MS = 450L
        private const val MIN_SEARCH_INTERVAL_MS = 1100L
        private const val MAX_HISTORY = 20
    }
}
