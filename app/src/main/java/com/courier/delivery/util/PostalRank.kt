package com.courier.delivery.util

/**
 * When the address has a ΤΚ, matches in the same postcode area come first.
 * 1) same postcode  2) same first 3 digits (same wider area)  3) everything else.
 * If at least one match is in tier 1 or 2, matches from other areas are dropped
 * (a street of the same name in another city is not what the courier meant).
 * Inside a tier the order given is kept (the caller sorts by distance).
 */
fun rankByPostal(list: List<GeoCandidate>, wanted: String): List<GeoCandidate> {
    if (wanted.length != 5 || list.isEmpty()) return list
    fun tier(c: GeoCandidate): Int = when {
        c.postcode == wanted -> 0
        c.postcode.length == 5 && c.postcode.take(3) == wanted.take(3) -> 1
        else -> 2
    }
    val best = list.minOf { tier(it) }
    if (best >= 2) return list
    return list.filter { tier(it) == best }
}
