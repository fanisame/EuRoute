package com.courier.delivery.util

import android.content.Context
import com.courier.delivery.model.Order
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.Normalizer

/** A remembered customer/address (kept on the phone, survives completed orders). */
data class Contact(
    val name: String = "",
    val phone: String = "",
    val postalCode: String = "",
    val address: String = "",
    val area: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    val info: String? = null,
    val uses: Int = 1,
    val lastUsed: Long = 0L
)

data class StreetSuggestion(
    val street: String,
    val postalCode: String,
    val area: String,
    val local: Boolean
)

/**
 * Local address book: every order entered is remembered, so that next time
 * - street names are suggested from the first letter (instantly, offline)
 * - typing a known phone number fills in name, address, ΤΚ, area, pin and info
 * - a confirmed pin is reused instead of asking the geocoder again
 */
object AddressBook {
    private const val PREFS_NAME = "euroute_orders"
    private const val KEY = "addressbook"
    private const val MAX_ENTRIES = 1500
    private val gson = Gson()
    private var cache: MutableList<Contact>? = null

    fun norm(s: String): String =
        Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace('ς', 'σ')

    private fun digits(s: String): String = s.filter { it.isDigit() }

    /** "Ερμού 10" -> "Ερμού" */
    fun streetName(address: String): String =
        address.replace(Regex("[\\s,]+\\d+[\\p{L}]?(\\s*[-/]\\s*\\d+)?\\s*$"), "").trim()

    @Synchronized
    private fun all(context: Context): MutableList<Contact> {
        cache?.let { return it }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY, null)
        val list: MutableList<Contact> = if (json == null) {
            mutableListOf()
        } else {
            try {
                val type = object : TypeToken<MutableList<Contact>>() {}.type
                gson.fromJson<MutableList<Contact>>(json, type) ?: mutableListOf()
            } catch (e: Exception) {
                mutableListOf()
            }
        }
        cache = list
        return list
    }

    private fun persist(context: Context, list: List<Contact>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(list)).apply()
    }

    private fun same(c: Contact, o: Order): Boolean =
        norm(c.address) == norm(o.address) && c.postalCode.trim() == o.postalCode.trim()

    @Synchronized
    fun remember(context: Context, o: Order, countUse: Boolean = true) {
        if (o.address.isBlank()) return
        val list = all(context)
        val idx = list.indexOfFirst { same(it, o) }
        val now = System.currentTimeMillis()
        if (idx >= 0) {
            val old = list[idx]
            list[idx] = old.copy(
                name = o.customerName.ifBlank { old.name },
                phone = o.phone.ifBlank { old.phone },
                area = o.area.ifBlank { old.area },
                lat = o.latitude ?: old.lat,
                lon = o.longitude ?: old.lon,
                info = if (o.info.isNullOrBlank()) old.info else o.info,
                uses = if (countUse) old.uses + 1 else old.uses,
                lastUsed = if (countUse) now else old.lastUsed
            )
        } else {
            list.add(
                Contact(
                    name = o.customerName,
                    phone = o.phone,
                    postalCode = o.postalCode.trim(),
                    address = o.address.trim(),
                    area = o.area.trim(),
                    lat = o.latitude,
                    lon = o.longitude,
                    info = o.info,
                    uses = 1,
                    lastUsed = now
                )
            )
        }
        if (list.size > MAX_ENTRIES) {
            list.sortByDescending { it.lastUsed }
            while (list.size > MAX_ENTRIES) list.removeAt(list.size - 1)
        }
        persist(context, list)
    }

    /** First run after the update: learn from the orders that are already saved. */
    @Synchronized
    fun seedIfEmpty(context: Context, orders: List<Order>) {
        if (all(context).isNotEmpty()) return
        orders.forEach { remember(context, it, countUse = false) }
    }

    @Synchronized
    fun findByPhone(context: Context, phone: String): Contact? {
        val d = digits(phone)
        if (d.length < 6) return null
        return all(context).filter { digits(it.phone) == d }.maxByOrNull { it.lastUsed }
    }

    /** Forgets every remembered pin (names, phones and addresses stay). */
    @Synchronized
    fun clearCoords(context: Context) {
        val list = all(context)
        for (i in list.indices) list[i] = list[i].copy(lat = null, lon = null)
        persist(context, list)
    }

    @Synchronized
    fun findCoords(context: Context, address: String, postal: String): Pair<Double, Double>? {
        val a = norm(address)
        val c = all(context).firstOrNull {
            norm(it.address) == a && it.postalCode.trim() == postal.trim() && it.lat != null && it.lon != null
        } ?: return null
        return Pair(c.lat!!, c.lon!!)
    }

    /** A remembered street with exactly this name (to fill in ΤΚ and area). */
    @Synchronized
    fun lookupStreet(context: Context, street: String): StreetSuggestion? {
        val n = norm(street)
        if (n.isEmpty()) return null
        val c = all(context).filter { norm(streetName(it.address)) == n }.maxByOrNull { it.uses } ?: return null
        return StreetSuggestion(streetName(c.address), c.postalCode, c.area, true)
    }

    /** Street suggestions from the history, from the very first letter (Greek or Latin letters). */
    @Synchronized
    fun streetSuggestions(context: Context, prefix: String, postal: String, limit: Int = 6): List<StreetSuggestion> {
        val p = Phonetic.key(prefix)
        if (p.isEmpty()) return emptyList()
        val starts = mutableListOf<Pair<Contact, String>>()
        val wordStarts = mutableListOf<Pair<Contact, String>>()
        for (c in all(context)) {
            val street = streetName(c.address)
            if (street.isBlank()) continue
            val n = Phonetic.key(street)
            when {
                Phonetic.prefixMatch(p, n, anywhere = false) -> starts.add(c to street)
                Phonetic.prefixMatch(p, n, anywhere = true) -> wordStarts.add(c to street)
            }
        }
        val cmp = compareByDescending<Pair<Contact, String>> { it.first.postalCode == postal.trim() && postal.isNotBlank() }
            .thenByDescending { it.first.uses }
            .thenByDescending { it.first.lastUsed }
        val seen = HashSet<String>()
        val out = mutableListOf<StreetSuggestion>()
        for ((c, street) in starts.sortedWith(cmp) + wordStarts.sortedWith(cmp)) {
            val key = norm(street) + "|" + c.postalCode
            if (seen.add(key)) {
                out.add(StreetSuggestion(street, c.postalCode, c.area, local = true))
                if (out.size >= limit) break
            }
        }
        return out
    }
}
