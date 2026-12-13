package com.courier.delivery

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object Route {

    /** Απόσταση σε μέτρα (haversine). */
    fun distance(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(bLat - aLat)
        val dLng = Math.toRadians(bLng - aLng)
        val h = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    /** Πλησιέστερος γείτονας από την τρέχουσα θέση. Στάσεις χωρίς συντεταγμένες πάνε στο τέλος. */
    fun nearestFirst(lat: Double, lng: Double, stops: List<Stop>): List<Stop> {
        val withGeo = stops.filter { it.lat != null && it.lng != null }.toMutableList()
        val without = stops.filter { it.lat == null || it.lng == null }
        val out = mutableListOf<Stop>()
        var curLat = lat
        var curLng = lng
        while (withGeo.isNotEmpty()) {
            val next = withGeo.minByOrNull { distance(curLat, curLng, it.lat!!, it.lng!!) }!!
            out.add(next)
            withGeo.remove(next)
            curLat = next.lat!!
            curLng = next.lng!!
        }
        return out + without
    }
}
