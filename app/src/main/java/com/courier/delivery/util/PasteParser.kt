package com.courier.delivery.util

import android.content.Context
import com.courier.delivery.model.Order
import com.courier.delivery.model.OrderType

/**
 * Turns pasted text (one order per line) into orders.
 * Recognises: phone (10 digits, 69… or 2…), ΤΚ (5 digits), "έως 12:00", "μετά 14:00", the word "παραλαβή".
 * With commas/semicolons/tabs: name, address and notes are taken in order; without them everything before the
 * phone is the name and everything after is the address. Known phones and streets fill in missing data.
 */
object PasteParser {
    private val phoneRegex = Regex("(?<![\\d])(?:\\+30[\\s-]?)?(?:69(?:[\\s-]?\\d){8}|2(?:[\\s-]?\\d){9})(?![\\d])")
    private val postalRegex = Regex("(?<![\\d])\\d{5}(?![\\d])")
    private val untilRegex = Regex("(?iu)(?:μέχρι|μεχρι|έως|εως|until|before)\\s*(?:τις|την)?\\s*(\\d{1,2}[:.]\\d{2})")
    private val afterRegex = Regex("(?iu)(?:μετά|μετα|από|απο|after|from)\\s*(?:τις|την)?\\s*(\\d{1,2}[:.]\\d{2})")
    private val pickupRegex = Regex("(?iu)παραλαβ\\p{L}*|pick\\s?up")
    private val deliveryRegex = Regex("(?iu)παράδοση|παραδοση|delivery")
    private val addressLike = Regex("\\p{L}.*\\s\\d+\\p{L}?$")
    private val delimiters = Regex("[,;\\t|]")

    fun parse(context: Context, text: String): List<Order> =
        text.lines().mapNotNull { parseLine(context, it) }

    private fun parseLine(context: Context, raw: String): Order? {
        var line = raw.trim().trimStart('-', '•', '*', ' ')
        line = line.replace(Regex("^\\d{1,3}[.)]\\s+"), "")
        if (line.isBlank()) return null

        var type = OrderType.DELIVERY
        if (pickupRegex.containsMatchIn(line)) type = OrderType.PICKUP
        line = line.replace(pickupRegex, " ").replace(deliveryRegex, " ")

        var timeTo: String? = null
        untilRegex.find(line)?.let {
            timeTo = TimeUtil.clean(it.groupValues[1].replace('.', ':'))
            line = line.replace(it.value, " ")
        }
        var timeFrom: String? = null
        afterRegex.find(line)?.let {
            timeFrom = TimeUtil.clean(it.groupValues[1].replace('.', ':'))
            line = line.replace(it.value, " ")
        }

        var phone = ""
        phoneRegex.find(line)?.let {
            var d = it.value.filter { c -> c.isDigit() }
            if (d.length == 12 && d.startsWith("30")) d = d.substring(2)
            phone = d
            line = line.replaceRange(it.range, "§")
        }
        var postal = ""
        postalRegex.find(line)?.let {
            postal = it.value
            line = line.replaceRange(it.range, " ")
        }

        var name = ""
        var address = ""
        val extra = mutableListOf<String>()

        if (delimiters.containsMatchIn(line)) {
            val parts = line.replace("§", " ").split(delimiters).map { it.trim() }.filter { it.isNotBlank() }
            var addrIdx = parts.indexOfFirst { addressLike.containsMatchIn(it) }
            if (addrIdx < 0) addrIdx = parts.indexOfFirst { p -> p.any { it.isDigit() } && p.any { it.isLetter() } }
            if (addrIdx < 0 && parts.size >= 2) addrIdx = parts.indices.maxByOrNull { parts[it].length } ?: -1
            for ((i, p) in parts.withIndex()) {
                when {
                    i == addrIdx -> address = p
                    name.isBlank() -> name = p
                    else -> extra.add(p)
                }
            }
            if (addrIdx < 0 && name.isNotBlank() && address.isBlank()) {
                address = name
                name = ""
            }
        } else if (line.contains("§")) {
            val before = line.substringBefore("§").trim()
            val after = line.substringAfter("§").trim()
            if (after.isNotBlank()) {
                name = before
                address = after
            } else {
                address = before
            }
        } else {
            address = line.trim()
        }

        address = address.replace(Regex("\\s+"), " ").trim(' ', ',', '.', '-')
        name = name.replace(Regex("\\s+"), " ").trim(' ', ',', '.', '-')
        var area = ""
        var info = extra.joinToString(", ")

        // Fill in what the address book already knows
        if (phone.isNotBlank()) {
            val c = AddressBook.findByPhone(context, phone)
            if (c != null) {
                if (name.isBlank()) name = c.name
                if (address.isBlank()) address = c.address
                if (postal.isBlank()) postal = c.postalCode
                if (area.isBlank()) area = c.area
                if (info.isBlank()) info = c.info.orEmpty()
            }
        }
        if (address.isBlank()) return null
        if (postal.isBlank() || area.isBlank()) {
            val known = AddressBook.lookupStreet(context, AddressBook.streetName(address))
            if (known != null) {
                if (postal.isBlank()) postal = known.postalCode
                if (area.isBlank()) area = known.area
            }
        }

        return Order(
            customerName = name.ifBlank { address },
            phone = phone,
            postalCode = postal,
            address = address,
            area = area,
            type = type,
            info = info.ifBlank { null },
            timeFrom = timeFrom,
            timeTo = timeTo
        )
    }
}
