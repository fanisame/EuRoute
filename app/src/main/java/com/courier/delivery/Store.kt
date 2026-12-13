package com.courier.delivery

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Τοπική αποθήκευση (SharedPreferences, JSON). Δεν χρειάζεται server ή API. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("euroute", Context.MODE_PRIVATE)

    fun loadStops(): List<Stop> = try {
        val arr = JSONArray(prefs.getString("stops", null) ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Stop(
                id = o.getLong("id"),
                street = o.optString("street"),
                number = o.optString("number"),
                postalCode = o.optString("postal"),
                city = o.optString("city"),
                info = o.optString("info"),
                packages = o.optInt("packages", 1),
                lat = if (o.has("lat")) o.getDouble("lat") else null,
                lng = if (o.has("lng")) o.getDouble("lng") else null,
                done = o.optBoolean("done", false),
                doneAt = if (o.has("doneAt")) o.getLong("doneAt") else null
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun saveStops(stops: List<Stop>) {
        val arr = JSONArray()
        for (s in stops) {
            val o = JSONObject()
            o.put("id", s.id)
            o.put("street", s.street)
            o.put("number", s.number)
            o.put("postal", s.postalCode)
            o.put("city", s.city)
            o.put("info", s.info)
            o.put("packages", s.packages)
            o.put("done", s.done)
            s.lat?.let { o.put("lat", it) }
            s.lng?.let { o.put("lng", it) }
            s.doneAt?.let { o.put("doneAt", it) }
            arr.put(o)
        }
        prefs.edit().putString("stops", arr.toString()).apply()
    }

    fun loadStreets(): List<String> = try {
        val arr = JSONArray(prefs.getString("streets", null) ?: "[]")
        (0 until arr.length()).map { arr.getString(it) }
    } catch (e: Exception) {
        emptyList()
    }

    fun saveStreets(streets: List<String>) {
        val arr = JSONArray()
        streets.forEach { arr.put(it) }
        prefs.edit().putString("streets", arr.toString()).apply()
    }

    var lang: String
        get() = prefs.getString("lang", null)
            ?: if (Locale.getDefault().language == "el") "el" else "en"
        set(value) {
            prefs.edit().putString("lang", value).apply()
        }
}
