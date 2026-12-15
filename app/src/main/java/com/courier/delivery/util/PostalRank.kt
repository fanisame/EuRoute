package com.courier.delivery.util

/**
 * When the address has a ΤΚ, results are ordered: same postcode, same wider area (first 3 digits),
 * postcode unknown (OpenStreetMap often has none), and last a different area. Results of a clearly
 * different area are dropped when something better exists (same street name in another city).
 * Inside a tier the nearest to the courier comes first.
 */
fun rankByPostal(list: List<GeoCandidate>, wanted: String): List<GeoCandidate> {
    if (wanted.length != 5 || list.isEmpty()) return list
    fun tier(c: GeoCandidate): Int = when {
        c.postcode == wanted -> 0
        c.postcode.length == 5 && c.postcode.take(3) == wanted.take(3) -> 1
        c.postcode.isBlank() -> 2
        else -> 3
    }
    val best = list.minOf { tier(it) }
    val kept = if (best >= 3) list else list.filter { tier(it) <= 2 }
    return kept.sortedWith(compareBy({ tier(it) }, { it.distanceMeters ?: 0f }))
}
