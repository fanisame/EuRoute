package com.courier.delivery.util

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Untangles a route made by the nearest-neighbour method (2-opt): reverses a part of the route
 * whenever that makes the total distance shorter. The start (courier) is fixed, the end is free.
 * Stops with a time window ("locked") never move: only stretches without locked stops are reversed.
 */
object TwoOpt {

    private fun meters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val h = sin(dLat / 2).pow(2.0) + cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2).pow(2.0)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    fun <T> improve(
        items: List<T>,
        startLat: Double,
        startLon: Double,
        lat: (T) -> Double,
        lon: (T) -> Double,
        locked: (T) -> Boolean
    ): List<T> {
        val n = items.size
        if (n < 3) return items
        val la = DoubleArray(n) { lat(items[it]) }
        val lo = DoubleArray(n) { lon(items[it]) }
        val lk = BooleanArray(n) { locked(items[it]) }
        val order = MutableList(n) { it }

        fun d(a: Int, b: Int): Double {
            val aLat = if (a < 0) startLat else la[a]
            val aLon = if (a < 0) startLon else lo[a]
            return meters(aLat, aLon, la[b], lo[b])
        }

        var improved = true
        var passes = 0
        while (improved && passes < 100) {
            improved = false
            passes++
            for (i in 0 until n - 1) {
                for (j in i + 1 until n) {
                    if (lk[order[i]] || lk[order[j]]) break
                    val prev = if (i == 0) -1 else order[i - 1]
                    val a = order[i]
                    val b = order[j]
                    val hasNext = j < n - 1
                    val before = d(prev, a) + (if (hasNext) d(b, order[j + 1]) else 0.0)
                    val after = d(prev, b) + (if (hasNext) d(a, order[j + 1]) else 0.0)
                    if (after < before - 1.0) {
                        order.subList(i, j + 1).reverse()
                        improved = true
                    }
                }
            }
        }
        return order.map { items[it] }
    }
}
