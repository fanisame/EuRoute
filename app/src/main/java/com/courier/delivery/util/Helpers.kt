package com.courier.delivery.util

import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import com.courier.delivery.model.Order
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.*

object LocationHelper {
    fun getLastKnownLocation(context: Context): Location? {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (e: SecurityException) {
            null
        }
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val R = 6371000.0 // Earth radius in meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2.0) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2.0)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (R * c).toFloat()
    }
}

object GeocoderHelper {
    fun geocode(address: String): Pair<Double, Double>? {
        return try {
            val query = URLEncoder.encode("$address, Greece", "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?q=$query&format=json&limit=1")
            val connection = url.openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "EuRoute/1.0 (courier app)")
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            val response = connection.inputStream.bufferedReader().readText()
            val json = JSONArray(response)
            if (json.length() > 0) {
                val obj = json.getJSONObject(0)
                val lat = obj.getDouble("lat")
                val lon = obj.getDouble("lon")
                Pair(lat, lon)
            } else null
        } catch (e: Exception) {
            null
        }
    }

    fun getAreaFromPostal(postalCode: String): String? {
        return try {
            val query = URLEncoder.encode("$postalCode Greece", "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?q=$query&format=json&limit=1&addressdetails=1")
            val connection = url.openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "EuRoute/1.0 (courier app)")
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            val response = connection.inputStream.bufferedReader().readText()
            val json = JSONArray(response)
            if (json.length() > 0) {
                val address = json.getJSONObject(0).optJSONObject("address")
                address?.optString("suburb")?.takeIf { it.isNotBlank() }
                    ?: address?.optString("city")?.takeIf { it.isNotBlank() }
                    ?: address?.optString("town")?.takeIf { it.isNotBlank() }
                    ?: address?.optString("village")?.takeIf { it.isNotBlank() }
                    ?: address?.optString("municipality")
            } else null
        } catch (e: Exception) {
            null
        }
    }

    fun suggestStreets(prefix: String, postal: String): List<String> {
        if (prefix.length < 2) return emptyList()
        return try {
            val query = URLEncoder.encode("$prefix $postal Greece", "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?q=$query&format=json&limit=8&addressdetails=1")
            val connection = url.openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "EuRoute/1.0 (courier app)")
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            val response = connection.inputStream.bufferedReader().readText()
            val json = JSONArray(response)
            val suggestions = mutableListOf<String>()
            for (i in 0 until json.length()) {
                val road = json.getJSONObject(i).optJSONObject("address")?.optString("road")
                if (!road.isNullOrBlank() && road.contains(prefix, ignoreCase = true)) {
                    suggestions.add(road)
                }
            }
            suggestions.distinct().take(6)
        } catch (e: Exception) {
            emptyList()
        }
    }
}

object NavigationHelper {
    fun openGoogleMaps(
        context: Context,
        address: String,
        lat: Double? = null,
        lon: Double? = null,
        notInstalledMsg: String = "Google Maps is not installed"
    ) {
        val q = if (lat != null && lon != null) "$lat,$lon" else Uri.encode(address)
        val uri = Uri.parse("google.navigation:q=$q&mode=d")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        } else {
            Toast.makeText(context, notInstalledMsg, Toast.LENGTH_SHORT).show()
        }
    }

    fun openWaze(
        context: Context,
        address: String,
        lat: Double? = null,
        lon: Double? = null,
        notInstalledMsg: String = "Waze is not installed"
    ) {
        val q = if (lat != null && lon != null) "$lat,$lon" else Uri.encode(address)
        val uri = Uri.parse("https://waze.com/ul?q=$q&navigate=yes")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.waze")
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        } else {
            Toast.makeText(context, notInstalledMsg, Toast.LENGTH_SHORT).show()
        }
    }

    fun callPhone(context: Context, phone: String) {
        if (phone.isBlank()) return
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
        context.startActivity(intent)
    }
}

object PersistenceHelper {
    private const val PREFS_NAME = "euroute_orders"
    private const val KEY_ORDERS = "orders"
    private const val KEY_LANG = "lang"
    private const val KEY_DONE_COUNT = "done_count"
    private const val KEY_DONE_DATE = "done_date"
    private val gson = Gson()

    fun saveOrders(context: Context, orders: List<Order>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = gson.toJson(orders)
        prefs.edit().putString(KEY_ORDERS, json).apply()
    }

    fun loadOrders(context: Context): List<Order> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_ORDERS, null) ?: return emptyList()
        val type = object : TypeToken<List<Order>>() {}.type
        return gson.fromJson(json, type) ?: emptyList()
    }

    fun saveLang(context: Context, code: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_LANG, code).apply()
    }

    fun loadLang(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_LANG, null)

    // Completed-stops counter, resets automatically every new day
    fun saveCompleted(context: Context, count: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_DONE_COUNT, count)
            .putString(KEY_DONE_DATE, java.time.LocalDate.now().toString())
            .apply()
    }

    fun loadCompleted(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val date = prefs.getString(KEY_DONE_DATE, null)
        return if (date == java.time.LocalDate.now().toString()) prefs.getInt(KEY_DONE_COUNT, 0) else 0
    }
}

object Optimizer {
    private const val METERS_PER_MIN = 500.0   // ~30 km/h in town
    private const val SERVICE_MINUTES = 3.0     // time spent at each stop
    private const val URGENT_BONUS_METERS = 100000.0

    /**
     * Nearest-neighbour route that also respects time windows: a stop that must be reached "until" a time gets
     * more and more priority as the deadline gets close, a stop that is only allowed "from" a time is not
     * visited early (waiting is penalised).
     */
    fun optimize(
        orders: List<Order>,
        currentLat: Double,
        currentLon: Double,
        nowMinutes: Int = TimeUtil.nowMinutes()
    ): List<Order> {
        if (orders.isEmpty()) return orders
        val remaining = orders.filter { it.latitude != null && it.longitude != null }.toMutableList()
        val withoutCoords = orders.filter { it.latitude == null || it.longitude == null }
        val optimized = mutableListOf<Order>()

        var curLat = currentLat
        var curLon = currentLon
        var clock = nowMinutes.toDouble()

        while (remaining.isNotEmpty()) {
            var best: Order = remaining.first()
            var bestCost = Double.MAX_VALUE
            var bestArrival = clock
            for (order in remaining) {
                val dist = LocationHelper.haversineMeters(curLat, curLon, order.latitude!!, order.longitude!!).toDouble()
                val arrival = clock + dist / METERS_PER_MIN
                val from = TimeUtil.minutes(order.timeFrom)
                val to = TimeUtil.minutes(order.timeTo)
                var cost = dist
                if (from != null && arrival < from) cost += (from - arrival) * METERS_PER_MIN
                if (to != null) {
                    val slack = to - maxOf(arrival, from?.toDouble() ?: 0.0)
                    if (slack < 0.0) {
                        cost -= URGENT_BONUS_METERS
                    } else if (slack < 60.0) {
                        cost -= (60.0 - slack) * METERS_PER_MIN * 0.8
                    }
                }
                if (cost < bestCost) {
                    best = order
                    bestCost = cost
                    bestArrival = arrival
                }
            }
            val bestFrom = TimeUtil.minutes(best.timeFrom)
            clock = maxOf(bestArrival, bestFrom?.toDouble() ?: 0.0) + SERVICE_MINUTES
            optimized.add(best)
            remaining.remove(best)
            curLat = best.latitude!!
            curLon = best.longitude!!
        }
        // untangle the nearest-neighbour route; stops with a time window never move
        val improved = TwoOpt.improve(
            optimized, currentLat, currentLon,
            { it.latitude!! }, { it.longitude!! },
            { !it.timeFrom.isNullOrBlank() || !it.timeTo.isNullOrBlank() }
        )
        return improved + withoutCoords
    }

    fun updateDistances(orders: List<Order>, currentLat: Double?, currentLon: Double?): List<Order> {
        if (orders.isEmpty()) return orders
        val result = orders.toMutableList()
        for (i in result.indices) {
            val order = result[i]
            val dist = when {
                i == 0 && currentLat != null && currentLon != null && order.latitude != null && order.longitude != null ->
                    LocationHelper.haversineMeters(currentLat, currentLon, order.latitude, order.longitude)
                i > 0 && result[i - 1].latitude != null && result[i - 1].longitude != null &&
                        order.latitude != null && order.longitude != null ->
                    LocationHelper.haversineMeters(
                        result[i - 1].latitude!!, result[i - 1].longitude!!,
                        order.latitude, order.longitude
                    )
                else -> 0f
            }
            result[i] = order.copy(distanceToNext = dist)
        }
        return result
    }
}
