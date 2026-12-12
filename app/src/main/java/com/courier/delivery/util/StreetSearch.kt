package com.courier.delivery.util

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Online street-name suggestions (Photon by Komoot, built for search-as-you-type, OpenStreetMap data).
 * Results are biased towards the given position, so streets near the courier come first.
 */
object PhotonHelper {
    fun streets(prefix: String, postal: String, nearLat: Double?, nearLon: Double?): List<StreetSuggestion> {
        return try {
            val sb = StringBuilder("https://photon.komoot.io/api/?q=")
            sb.append(URLEncoder.encode(prefix, "UTF-8"))
            sb.append("&limit=15&osm_tag=highway")
            if (nearLat != null && nearLon != null) sb.append("&lat=").append(nearLat).append("&lon=").append(nearLon)
            val connection = URL(sb.toString()).openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "EuRoute/2.1 (courier app)")
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            val text = connection.inputStream.bufferedReader().readText()
            val features = JSONObject(text).optJSONArray("features") ?: return emptyList()
            val p = Phonetic.key(prefix)
            if (p.isEmpty()) return emptyList()
            val result = mutableListOf<StreetSuggestion>()
            for (i in 0 until features.length()) {
                val props = features.getJSONObject(i).optJSONObject("properties") ?: continue
                if (props.optString("osm_key") != "highway") continue
                val name = props.optString("name")
                if (name.isBlank()) continue
                val nameKey = Phonetic.key(name)
                if (!nameKey.contains(p) && !Phonetic.prefixMatch(p, nameKey, anywhere = true)) continue
                val postcode = props.optString("postcode")
                val area = props.optString("district").ifBlank { props.optString("locality") }
                    .ifBlank { props.optString("city") }
                result.add(StreetSuggestion(name, postcode, area, local = false))
            }
            // streets with the typed ΤΚ first
            val wanted = postal.trim()
            if (wanted.length == 5) {
                result.sortedByDescending { it.postalCode == wanted }
            } else {
                result
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
