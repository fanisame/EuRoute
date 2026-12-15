package com.courier.delivery.util

/**
 * Builds the list of address variants to try, from the exact one to simpler ones.
 * Nominatim needs every word of the query to match, so one wrong word (area name, ΤΚ, house number)
 * means "not found". The first variant that returns something wins.
 * approximate = true when the house number or the street had to be dropped.
 */
object GeoQueries {
    private val postalRegex = Regex("(?<!\\d)\\d{5}(?!\\d)")
    private val trailingNumber = Regex("[\\s,]+\\d+[\\p{L}]?(\\s*[-/]\\s*\\d+)?\\s*$")

    private fun queryOf(address: String, area: String, postal: String): String {
        val place = "$area $postal".trim()
        return listOf(address.trim(), place).filter { it.isNotBlank() }.joinToString(", ") + ", Greece"
    }

    /** "Ermou 10" -> "Ermou" */
    fun streetOnly(address: String): String = address.replace(trailingNumber, "").trim()

    /** Splits a query made as "address, area postal, Greece" back into its parts. */
    fun parse(query: String): Triple<String, String, String> {
        val parts = query.split(", ").map { it.trim() }.filter { it.isNotEmpty() && !it.equals("Greece", true) }
        val address = parts.firstOrNull().orEmpty()
        val rest = parts.drop(1).joinToString(" ")
        val postal = postalRegex.find(rest)?.value.orEmpty()
        val area = rest.replace(postal, "").trim()
        return Triple(address, area, postal)
    }

    fun buildVariants(address: String, area: String, postal: String, greekAddress: String?): List<Pair<String, Boolean>> {
        val out = LinkedHashMap<String, Boolean>()
        fun add(a: String, ar: String, p: String, approx: Boolean) {
            if (a.isBlank() && p.isBlank()) return
            out.putIfAbsent(queryOf(a, ar, p), approx)
        }
        val addresses = listOfNotNull(greekAddress, address).filter { it.isNotBlank() }.distinct()
        for (a in addresses) {
            add(a, area, postal, false)
            add(a, area, "", false)
            add(a, "", postal, false)
        }
        for (a in addresses) add(a, "", "", false)
        val streets = addresses.map { streetOnly(it) }.distinct().filter { it.isNotBlank() && it !in addresses }
        for (st in streets) {
            add(st, area, postal, true)
            add(st, "", postal, true)
            add(st, area, "", true)
            add(st, "", "", true)
        }
        if (postal.isNotBlank()) add("", "", postal, true)
        return out.entries.map { it.key to it.value }
    }
}
