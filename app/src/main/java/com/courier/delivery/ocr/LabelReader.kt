package com.courier.delivery.ocr

/**
 * Turns the OCR lines of one parcel label into a line in the format of "Paste list":
 * "Name, phone, Street 12, 10563". The existing paste preview then lets the courier
 * fix or untick it before it is added.
 *
 * UPS label: only the block under "SHIP TO" is read (the sender at the top is ignored).
 */
object LabelReader {
    private val SHIP_TO = Regex("""(?i)\bship\s*to\b""")
    private val SECTION_END = Regex("""(?i)tracking|billing|\bshp\b|^ups\b""")
    private val NAME = Regex("""^\p{L}[\p{L} .'’-]{2,}$""")
    private val GREEK_PHONE = Regex("""^(?:\+?30)?(69\d{8}|2\d{9})$""")

    fun toPasteLine(lines: List<String>): String? {
        val cleaned = lines
            .map { it.replace('\u00A0', ' ').replace(Regex("""\s+"""), " ").trim() }
            .filter { it.isNotBlank() }
        val stop = AddressParser.parse(cleaned).firstOrNull() ?: return null

        var name: String? = null
        var phone: String? = null
        val shipTo = cleaned.indexOfFirst { SHIP_TO.containsMatchIn(it) }
        if (shipTo >= 0) {
            val section = cleaned.drop(shipTo + 1).takeWhile { !SECTION_END.containsMatchIn(it) }
            val addressAt = section.indexOfFirst { it.contains(stop.street, ignoreCase = true) }
            val head = if (addressAt >= 0) section.take(addressAt) else section
            name = head.firstOrNull { NAME.matches(it) }
            phone = head.firstNotNullOfOrNull { line ->
                val digits = line.filter { it.isDigit() || it == '+' }
                GREEK_PHONE.matchEntire(digits)?.groupValues?.get(1)
            }
        }

        return listOfNotNull(
            name,
            phone,
            "${stop.street} ${stop.number}".trim(),
            stop.postalCode.ifBlank { null }
        ).joinToString(", ")
    }
}
