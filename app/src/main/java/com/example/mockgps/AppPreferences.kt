package com.example.mockgps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class FavoritePlace(
    val id: String,
    val name: String,
    val point: GpsPoint
)

data class HistoryEntry(
    val id: String,
    val label: String,
    val mode: AppMode,
    val pointA: GpsPoint,
    val pointB: GpsPoint?,
    val timestamp: Long
)

/**
 * Local persistence for user preferences, info popup state, favorites and
 * recently used places/routes. No account or network service is involved.
 */
class AppPreferences(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var mode: AppMode
        get() = if (prefs.getString(KEY_MODE, AppMode.SINGLE.name) == AppMode.ROUTE.name) {
            AppMode.ROUTE
        } else {
            AppMode.SINGLE
        }
        set(value) { prefs.edit().putString(KEY_MODE, value.name).apply() }

    var mapStyle: MapStyle
        get() = if (prefs.getString(KEY_MAP_STYLE, MapStyle.DARK.name) == MapStyle.LIBERTY.name) {
            MapStyle.LIBERTY
        } else {
            MapStyle.DARK
        }
        set(value) { prefs.edit().putString(KEY_MAP_STYLE, value.name).apply() }

    var speedKmh: Float
        get() = prefs.getFloat(KEY_SPEED_KMH, DEFAULT_SPEED_KMH)
        set(value) { prefs.edit().putFloat(KEY_SPEED_KMH, value).apply() }

    var repeatMode: RepeatMode
        get() = runCatching {
            RepeatMode.valueOf(prefs.getString(KEY_REPEAT_MODE, RepeatMode.NONE.name).orEmpty())
        }.getOrDefault(RepeatMode.NONE)
        set(value) { prefs.edit().putString(KEY_REPEAT_MODE, value.name).apply() }

    var singlePoint: GpsPoint?
        get() = readPoint(KEY_SINGLE_LAT, KEY_SINGLE_LON)
        set(value) { writePoint(value, KEY_SINGLE_LAT, KEY_SINGLE_LON) }

    var pointA: GpsPoint?
        get() = readPoint(KEY_A_LAT, KEY_A_LON)
        set(value) { writePoint(value, KEY_A_LAT, KEY_A_LON) }

    var pointB: GpsPoint?
        get() = readPoint(KEY_B_LAT, KEY_B_LON)
        set(value) { writePoint(value, KEY_B_LAT, KEY_B_LON) }

    fun isInfoDismissed(mode: AppMode): Boolean =
        prefs.getBoolean(if (mode == AppMode.SINGLE) KEY_INFO_SINGLE else KEY_INFO_ROUTE, false)

    fun setInfoDismissed(mode: AppMode, dismissed: Boolean) {
        val key = if (mode == AppMode.SINGLE) KEY_INFO_SINGLE else KEY_INFO_ROUTE
        prefs.edit().putBoolean(key, dismissed).apply()
    }

    fun resetInfoHints() {
        prefs.edit()
            .remove(KEY_INFO_SINGLE)
            .remove(KEY_INFO_ROUTE)
            .apply()
    }

    fun getFavorites(): List<FavoritePlace> = runCatching {
        val array = JSONArray(prefs.getString(KEY_FAVORITES, "[]").orEmpty())
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val lat = obj.optDouble("lat", Double.NaN)
            val lon = obj.optDouble("lon", Double.NaN)
            val point = GpsPoint(lat, lon)
            if (!point.isValid()) return@mapNotNull null
            FavoritePlace(
                id = obj.optString("id", "$index"),
                name = obj.optString("name", LABEL_UNNAMED),
                point = point
            )
        }
    }.getOrDefault(emptyList())

    fun saveFavorites(favorites: List<FavoritePlace>) {
        val array = JSONArray()
        favorites.forEach { favorite ->
            array.put(
                JSONObject().apply {
                    put("id", favorite.id)
                    put("name", favorite.name)
                    put("lat", favorite.point.latitude)
                    put("lon", favorite.point.longitude)
                }
            )
        }
        prefs.edit().putString(KEY_FAVORITES, array.toString()).apply()
    }

    fun getHistory(): List<HistoryEntry> = runCatching {
        val array = JSONArray(prefs.getString(KEY_HISTORY, "[]").orEmpty())
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val pointA = GpsPoint(obj.optDouble("aLat", Double.NaN), obj.optDouble("aLon", Double.NaN))
            if (!pointA.isValid()) return@mapNotNull null
            val bLat = obj.optDouble("bLat", Double.NaN)
            val bLon = obj.optDouble("bLon", Double.NaN)
            val pointB = GpsPoint(bLat, bLon).takeIf { it.isValid() }
            HistoryEntry(
                id = obj.optString("id", "$index"),
                label = obj.optString("label", LABEL_UNNAMED),
                mode = if (obj.optString("mode") == AppMode.ROUTE.name) AppMode.ROUTE else AppMode.SINGLE,
                pointA = pointA,
                pointB = pointB,
                timestamp = obj.optLong("timestamp", 0L)
            )
        }
    }.getOrDefault(emptyList())

    fun saveHistory(entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.take(MAX_HISTORY).forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("label", entry.label)
                    put("mode", entry.mode.name)
                    put("aLat", entry.pointA.latitude)
                    put("aLon", entry.pointA.longitude)
                    entry.pointB?.let { end ->
                        put("bLat", end.latitude)
                        put("bLon", end.longitude)
                    }
                    put("timestamp", entry.timestamp)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private fun readPoint(latKey: String, lonKey: String): GpsPoint? {
        val lat = prefs.getString(latKey, null)?.toDoubleOrNull() ?: return null
        val lon = prefs.getString(lonKey, null)?.toDoubleOrNull() ?: return null
        return GpsPoint(lat, lon).takeIf { it.isValid() }
    }

    private fun writePoint(point: GpsPoint?, latKey: String, lonKey: String) {
        prefs.edit().apply {
            if (point != null && point.isValid()) {
                putString(latKey, point.latitude.toString())
                putString(lonKey, point.longitude.toString())
            } else {
                remove(latKey)
                remove(lonKey)
            }
        }.apply()
    }

    companion object {
        private const val PREFS_NAME = "mock_gps_prefs"
        private const val LABEL_UNNAMED = "—"
        private const val DEFAULT_SPEED_KMH = 50f
        private const val MAX_HISTORY = 20

        private const val KEY_MODE = "routesim_mode"
        private const val KEY_MAP_STYLE = "routesim_map_style"
        private const val KEY_SPEED_KMH = "speed_kmh"
        private const val KEY_REPEAT_MODE = "routesim_repeat_mode"
        private const val KEY_SINGLE_LAT = "routesim_single_lat"
        private const val KEY_SINGLE_LON = "routesim_single_lon"
        private const val KEY_A_LAT = "point_a_latitude"
        private const val KEY_A_LON = "point_a_longitude"
        private const val KEY_B_LAT = "point_b_latitude"
        private const val KEY_B_LON = "point_b_longitude"
        private const val KEY_INFO_SINGLE = "routesim_info_single_dismissed"
        private const val KEY_INFO_ROUTE = "routesim_info_route_dismissed"
        private const val KEY_FAVORITES = "routesim_favorites"
        private const val KEY_HISTORY = "routesim_history"
    }
}
