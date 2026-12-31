package com.example.mockgps

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SearchPlace(
    val id: String,
    val name: String,
    val displayName: String,
    val point: GpsPoint
)

/**
 * Free OpenStreetMap Nominatim geocoding (no API key, no payment).
 * The caller is responsible for debouncing input and limiting request rate
 * (Nominatim usage policy: max. 1 request/second).
 */
object NominatimClient {

    private const val SEARCH_URL = "https://nominatim.openstreetmap.org/search"
    private const val USER_AGENT = "RouteSim-Android-App/1.2 (https://github.com/CaptnStahl/mock-gps)"
    private const val TIMEOUT_MS = 12_000
    private const val MAX_RESULTS = 5

    sealed interface SearchResult {
        data class Found(val places: List<SearchPlace>) : SearchResult
        data object Empty : SearchResult
        data class Failure(val reason: String) : SearchResult
    }

    suspend fun search(query: String): SearchResult = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext SearchResult.Empty

        try {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "$SEARCH_URL?format=jsonv2&limit=$MAX_RESULTS&addressdetails=0&q=$encoded"
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Accept-Language", "de,en;q=0.8")
            }

            try {
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    return@withContext SearchResult.Failure("HTTP $code")
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val places = parse(body)
                if (places.isEmpty()) SearchResult.Empty else SearchResult.Found(places)
            } finally {
                connection.disconnect()
            }
        } catch (exception: Exception) {
            SearchResult.Failure(exception.message ?: "Network error")
        }
    }

    private fun parse(json: String): List<SearchPlace> {
        val array = JSONArray(json)
        val places = mutableListOf<SearchPlace>()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            val lat = obj.optString("lat").toDoubleOrNull() ?: continue
            val lon = obj.optString("lon").toDoubleOrNull() ?: continue
            val point = GpsPoint(lat, lon)
            if (!point.isValid()) continue
            val displayName = obj.optString("display_name", "")
            val shortName = obj.optString("name").ifBlank {
                displayName.substringBefore(',').trim().ifBlank { displayName }
            }
            places.add(
                SearchPlace(
                    id = obj.optString("place_id", "$index"),
                    name = shortName,
                    displayName = displayName,
                    point = point
                )
            )
        }
        return places
    }
}
