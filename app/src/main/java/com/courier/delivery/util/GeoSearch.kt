package com.courier.delivery.util

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GeoCandidate(
    val lat: Double,
    val lon: Double,
    val label: String,
    val distanceMeters: Float?,
    val postcode: String = "",
    /** false = the street was found but not the house number that was asked for */
    val numberMatch: Boolean = true
)

fun geoQuery(address: String, area: String, postal: String): String {
    val place = "$area $postal".trim()
    return listOf(address.trim(), place).filter { it.isNotBlank() }.joinToString(", ") + ", Greece"
}

data class GeoResult(val candidates: List<GeoCandidate>, val approximate: Boolean)

/**
 * Geocoding that keeps ALL plausible matches (several streets can share a name and a ΤΚ).
 * With a reference position the results are sorted by distance from it.
 */
object GeoSearch {
    fun candidates(query: String, nearLat: Double?, nearLon: Double?): List<GeoCandidate> {
        val wanted = Regex("(?<!\\d)\\d{5}(?!\\d)").find(query)?.value.orEmpty()
        val requested = GeoQueries.requestedNumber(GeoQueries.parse(query).first)
        return try {
            val sb = StringBuilder("https://nominatim.openstreetmap.org/search?q=")
            sb.append(URLEncoder.encode(query, "UTF-8"))
            sb.append("&format=json&limit=10&addressdetails=1&countrycodes=gr")
            if (nearLat != null && nearLon != null) {
                sb.append("&viewbox=")
                    .append(nearLon - 0.3).append(',').append(nearLat + 0.2).append(',')
                    .append(nearLon + 0.3).append(',').append(nearLat - 0.2)
                    .append("&bounded=0")
            }
            val connection = URL(sb.toString()).openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "EuRoute/2.1 (courier app)")
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            val json = JSONArray(connection.inputStream.bufferedReader().readText())
            val list = mutableListOf<GeoCandidate>()
            for (i in 0 until json.length()) {
                val obj = json.getJSONObject(i)
                val lat = obj.getDouble("lat")
                val lon = obj.getDouble("lon")
                // skip near-duplicates (same place found twice)
                if (list.any { LocationHelper.haversineMeters(it.lat, it.lon, lat, lon) < 150f }) continue
                val a = obj.optJSONObject("address")
                val road = a?.optString("road").orEmpty()
                val house = a?.optString("house_number").orEmpty()
                val district = a?.optString("suburb").orEmpty()
                    .ifBlank { a?.optString("neighbourhood").orEmpty() }
                    .ifBlank { a?.optString("city_district").orEmpty() }
                val city = a?.optString("city").orEmpty()
                    .ifBlank { a?.optString("town").orEmpty() }
                    .ifBlank { a?.optString("village").orEmpty() }
                val postcode = a?.optString("postcode").orEmpty()
                val label = listOf("$road $house".trim(), district, city, postcode)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { obj.optString("display_name").take(70) }
                val dist = if (nearLat != null && nearLon != null) {
                    LocationHelper.haversineMeters(nearLat, nearLon, lat, lon)
                } else null
                list.add(GeoCandidate(lat, lon, label, dist, postcode.replace(" ", ""), GeoQueries.numberMatches(requested, house)))
            }
            val ranked = if (wanted.length == 5) {
                rankByPostal(list, wanted)
            } else if (nearLat != null && nearLon != null) {
                list.sortedBy { it.distanceMeters }
            } else {
                list
            }
            // a result with the exact house number always comes before a street-only result
            ranked.sortedBy { if (it.numberMatch) 0 else 1 }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Tries the exact address first and then simpler ones (without ΤΚ, without area, without house number...)
     * until something is found. A Latin street name (e.g. from a label) is first turned into its Greek name.
     * Blocking: call it from a background thread. approximate = the house number or street was dropped.
     */
    fun candidatesWithFallback(query: String, nearLat: Double?, nearLon: Double?): GeoResult {
        val (address, area, postal) = GeoQueries.parse(query)
        var greekAddress: String? = null
        val street = GeoQueries.streetOnly(address)
        val hasLatin = street.any { it in 'A'..'Z' || it in 'a'..'z' }
        val hasGreek = street.any { it in '\u0370'..'\u03FF' }
        if (hasLatin && !hasGreek) {
            val number = address.removePrefix(street).trim()
            val suggestions = try {
                PhotonHelper.streets(street, postal, nearLat, nearLon)
            } catch (e: Exception) {
                emptyList()
            }
            val name = suggestions.firstOrNull()?.street
            if (name != null) greekAddress = (name + " " + number).trim()
        }
        var first = true
        for ((q, approximate) in GeoQueries.buildVariants(address, area, postal, greekAddress)) {
            if (!first) Thread.sleep(1100)
            first = false
            val list = candidates(q, nearLat, nearLon)
            if (list.isNotEmpty()) return GeoResult(list, approximate || !list.first().numberMatch)
        }
        return GeoResult(emptyList(), false)
    }

    /** True when the matches are really different places (more than 400 m apart). */
    fun isAmbiguous(list: List<GeoCandidate>): Boolean {
        if (list.size < 2) return false
        val first = list[0]
        return list.drop(1).any { LocationHelper.haversineMeters(first.lat, first.lon, it.lat, it.lon) > 400f }
    }
}
