package com.example.mockgps

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Which simulation mode is active. */
enum class AppMode { SINGLE, ROUTE }

/** What happens when a route reaches its destination. */
enum class RepeatMode { NONE, LOOP, ROUND_TRIP }

/** Preferred map style (both served for free by OpenFreeMap, no API key). */
enum class MapStyle(val styleUrl: String) {
    DARK("https://tiles.openfreemap.org/styles/dark"),
    LIBERTY("https://tiles.openfreemap.org/styles/liberty")
}

data class GpsPoint(
    val latitude: Double,
    val longitude: Double
) {
    fun isValid(): Boolean = latitude in -90.0..90.0 && longitude in -180.0..180.0
}

/** A single vertex of a route, including the distance travelled up to this point. */
data class RoutePoint(
    val latitude: Double,
    val longitude: Double,
    val cumulativeMeters: Double
)

/** A polyline route (street route from OSRM or a direct fallback line). */
data class Route(
    val points: List<RoutePoint>,
    val distanceMeters: Double
) {
    val isEmpty: Boolean get() = points.size < 2

    fun pointAt(distance: Double): RoutePoint? {
        if (points.isEmpty()) return null
        if (distance <= 0.0) return points.first()
        if (distance >= this.distanceMeters) return points.last()

        var lower = 0
        var upper = points.lastIndex
        while (lower < upper) {
            val mid = (lower + upper) / 2
            if (points[mid].cumulativeMeters < distance) {
                lower = mid + 1
            } else {
                upper = mid
            }
        }

        val endIndex = lower
        val startPoint = points[maxOf(0, endIndex - 1)]
        val endPoint = points[endIndex]
        val segmentLength = endPoint.cumulativeMeters - startPoint.cumulativeMeters
        if (segmentLength <= 0.0) return endPoint

        val fraction = (distance - startPoint.cumulativeMeters) / segmentLength
        return RoutePoint(
            latitude = startPoint.latitude + (endPoint.latitude - startPoint.latitude) * fraction,
            longitude = startPoint.longitude + (endPoint.longitude - startPoint.longitude) * fraction,
            cumulativeMeters = distance
        )
    }

    fun bearingAt(distanceMeters: Double): Float {
        if (points.size < 2) return 0f
        val index = points.indexOfFirst { it.cumulativeMeters >= distanceMeters }.let {
            if (it <= 0) 1 else it
        }.coerceAtMost(points.lastIndex)
        val previous = points[index - 1]
        val current = points[index]
        return GeoUtils.bearing(
            previous.latitude,
            previous.longitude,
            current.latitude,
            current.longitude
        )
    }

    fun distanceMetersTotal(): Double = distanceMeters

    /** Returns the same geometry travelled in the opposite direction. */
    fun reversed(): Route = Route(
        points = points.asReversed().map {
            RoutePoint(it.latitude, it.longitude, distanceMeters - it.cumulativeMeters)
        },
        distanceMeters = distanceMeters
    )
}

object GeoUtils {

    private const val EARTH_RADIUS_METERS = 6_371_000.0

    /** Great-circle distance between two coordinates in meters. */
    fun distanceMeters(
        startLatitude: Double,
        startLongitude: Double,
        endLatitude: Double,
        endLongitude: Double
    ): Double {
        val lat1 = Math.toRadians(startLatitude)
        val lat2 = Math.toRadians(endLatitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(endLongitude - startLongitude)

        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    /** Initial bearing from start to end in degrees (0..360, north = 0). */
    fun bearing(
        startLatitude: Double,
        startLongitude: Double,
        endLatitude: Double,
        endLongitude: Double
    ): Float {
        val lat1 = Math.toRadians(startLatitude)
        val lat2 = Math.toRadians(endLatitude)
        val dLon = Math.toRadians(endLongitude - startLongitude)

        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val degrees = Math.toDegrees(atan2(y, x))
        return ((degrees + 360.0) % 360.0).toFloat()
    }

    /** Builds a route with cumulative distances from a list of raw coordinates. */
    fun buildRoute(coordinates: List<GpsPoint>): Route {
        if (coordinates.isEmpty()) return Route(emptyList(), 0.0)

        val routePoints = mutableListOf<RoutePoint>()
        var cumulative = 0.0
        coordinates.forEachIndexed { index, point ->
            if (index > 0) {
                val previous = coordinates[index - 1]
                cumulative += distanceMeters(
                    previous.latitude,
                    previous.longitude,
                    point.latitude,
                    point.longitude
                )
            }
            routePoints.add(
                RoutePoint(
                    latitude = point.latitude,
                    longitude = point.longitude,
                    cumulativeMeters = cumulative
                )
            )
        }
        return Route(routePoints, cumulative)
    }
}
