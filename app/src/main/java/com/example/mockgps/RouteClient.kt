package com.example.mockgps

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches a real street route between two points using the free OSRM demo API.
 * No API key required. Falls back to a direct line when the request fails.
 */
object RouteClient {

    private const val OSRM_BASE_URL = "https://router.project-osrm.org/route/v1/driving/"
    private const val TIMEOUT_MS = 15_000

    sealed interface RouteResult {
        data class StreetRoute(val route: Route) : RouteResult
        data class DirectLine(val route: Route) : RouteResult
        data class Failure(val message: String) : RouteResult
    }

    suspend fun fetchStreetRoute(start: GpsPoint, end: GpsPoint): RouteResult =
        withContext(Dispatchers.IO) {
            try {
                val url = buildUrl(start, end)
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty(
                        "User-Agent",
                        "RouteSim-Android-App/1.2 (https://github.com/CaptnStahl/mock-gps)"
                    )
                    setRequestProperty("Accept", "application/json")
                }

                try {
                    val responseCode = connection.responseCode
                    if (responseCode != HttpURLConnection.HTTP_OK) {
                        return@withContext RouteResult.Failure("OSRM HTTP $responseCode")
                    }

                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val route = parseGeoJson(body)

                    if (route == null || route.isEmpty) {
                        RouteResult.Failure("OSRM returned no usable geometry")
                    } else {
                        RouteResult.StreetRoute(route)
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (exception: Exception) {
                RouteResult.Failure(exception.message ?: "Unknown error")
            }
        }

    /** Always-available fallback: a straight line between start and end. */
    fun buildDirectLine(start: GpsPoint, end: GpsPoint): Route =
        GeoUtils.buildRoute(listOf(start, end))

    private fun buildUrl(start: GpsPoint, end: GpsPoint): String =
        "$OSRM_BASE_URL${start.longitude},${start.latitude};${end.longitude},${end.latitude}" +
            "?overview=full&geometries=geojson&alternatives=false&steps=false"

    private fun parseGeoJson(json: String): Route? {
        val root = JSONObject(json)
        val code = root.optString("code")
        if (code != "Ok") return null

        val routes = root.optJSONArray("routes") ?: return null
        if (routes.length() == 0) return null

        val geometry = routes.optJSONObject(0)?.optJSONObject("geometry") ?: return null
        val coordinates = geometry.optJSONArray("coordinates") ?: return null
        if (coordinates.length() < 2) return null

        val points = mutableListOf<GpsPoint>()
        for (index in 0 until coordinates.length()) {
            val pair = coordinates.optJSONArray(index) ?: continue
            if (pair.length() < 2) continue
            val longitude = pair.optDouble(0, Double.NaN)
            val latitude = pair.optDouble(1, Double.NaN)
            if (latitude.isNaN() || longitude.isNaN()) continue
            points.add(GpsPoint(latitude, longitude))
        }

        if (points.size < 2) return null
        return GeoUtils.buildRoute(points)
    }
}
