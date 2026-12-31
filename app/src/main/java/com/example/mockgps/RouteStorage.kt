package com.example.mockgps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists the active simulation (plus progress and controls) so the
 * [MockLocationService] can keep running even when the UI is gone.
 */
object RouteStorage {

    private const val FILE_NAME = "active_route.json"

    data class StoredSimulation(
        val startPoint: GpsPoint,
        val endPoint: GpsPoint?,
        val speedKmh: Float,
        val route: Route?,
        val mode: AppMode = if (route == null) AppMode.SINGLE else AppMode.ROUTE,
        val repeatMode: RepeatMode = RepeatMode.NONE,
        val travelledMeters: Double = 0.0,
        val paused: Boolean = false
    )

    fun save(context: Context, simulation: StoredSimulation) {
        val file = File(context.filesDir, FILE_NAME)

        val json = JSONObject().apply {
            put("startLatitude", simulation.startPoint.latitude)
            put("startLongitude", simulation.startPoint.longitude)
            put("speedKmh", simulation.speedKmh.toDouble())
            put("mode", simulation.mode.name)
            put("repeatMode", simulation.repeatMode.name)
            put("travelledMeters", simulation.travelledMeters)
            put("paused", simulation.paused)

            simulation.endPoint?.let { end ->
                put("endLatitude", end.latitude)
                put("endLongitude", end.longitude)
            }

            simulation.route?.let { route ->
                val pointsArray = JSONArray()
                route.points.forEach { point ->
                    pointsArray.put(
                        JSONArray().apply {
                            put(point.latitude)
                            put(point.longitude)
                            put(point.cumulativeMeters)
                        }
                    )
                }
                put("routePoints", pointsArray)
                put("routeDistanceMeters", route.distanceMeters)
            }
        }

        runCatching { file.writeText(json.toString()) }
    }

    fun load(context: Context): StoredSimulation? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return null

        return runCatching {
            val json = JSONObject(file.readText())

            val startLatitude = json.optDouble("startLatitude", Double.NaN)
            val startLongitude = json.optDouble("startLongitude", Double.NaN)
            if (startLatitude.isNaN() || startLongitude.isNaN()) return@runCatching null

            val startPoint = GpsPoint(startLatitude, startLongitude)

            val endLatitude = json.optDouble("endLatitude", Double.NaN)
            val endLongitude = json.optDouble("endLongitude", Double.NaN)
            val endPoint = if (endLatitude.isNaN() || endLongitude.isNaN()) {
                null
            } else {
                GpsPoint(endLatitude, endLongitude)
            }

            val speedKmh = json.optDouble("speedKmh", 50.0).toFloat()
            val mode = runCatching {
                AppMode.valueOf(json.optString("mode", AppMode.SINGLE.name))
            }.getOrDefault(if (endPoint != null) AppMode.ROUTE else AppMode.SINGLE)
            val repeatMode = runCatching {
                RepeatMode.valueOf(json.optString("repeatMode", RepeatMode.NONE.name))
            }.getOrDefault(RepeatMode.NONE)
            val travelledMeters = json.optDouble("travelledMeters", 0.0)
            val paused = json.optBoolean("paused", false)

            val routePointsArray = json.optJSONArray("routePoints")
            val route = if (routePointsArray != null && routePointsArray.length() >= 2) {
                val points = mutableListOf<RoutePoint>()
                for (index in 0 until routePointsArray.length()) {
                    val pointArray = routePointsArray.optJSONArray(index) ?: continue
                    if (pointArray.length() < 3) continue
                    points.add(
                        RoutePoint(
                            latitude = pointArray.optDouble(0),
                            longitude = pointArray.optDouble(1),
                            cumulativeMeters = pointArray.optDouble(2)
                        )
                    )
                }
                if (points.size >= 2) {
                    Route(points, json.optDouble("routeDistanceMeters", 0.0))
                } else {
                    null
                }
            } else {
                null
            }

            StoredSimulation(
                startPoint = startPoint,
                endPoint = endPoint,
                speedKmh = speedKmh,
                route = route,
                mode = mode,
                repeatMode = repeatMode,
                travelledMeters = travelledMeters,
                paused = paused
            )
        }.getOrNull()
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }
}
