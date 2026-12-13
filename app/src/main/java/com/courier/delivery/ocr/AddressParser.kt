package com.courier.delivery.ocr

data class ParsedStop(
    val street: String,
    val number: String,
    val postalCode: String,
    val city: String
) {
    /** Μορφή "ODOS 12, 10563 ATHINA", έτοιμη για το πεδίο παραγγελίας / γεωκωδικοποίηση. */
    fun toLine(): String = buildString {
        append(street)
        if (number.isNotBlank()) append(" ").append(number)
        val tail = listOf(postalCode, city).filter { it.isNotBlank() }.joinToString(" ")
        if (tail.isNotBlank()) append(", ").append(tail)
    }
}

/**
 * Διαβάζει το κείμενο μιας ετικέτας UPS (ή μιας λίστας) και βγάζει διευθύνσεις.
 *
 * Ετικέτα: αν βρεθεί η γραμμή "SHIP TO", διαβάζεται ΜΟΝΟ το μπλοκ από κάτω της
 * (ο αποστολέας πάνω αριστερά αγνοείται) μέχρι τη γραμμή "UPS ..." / "TRACKING" / "BILLING",
 * και επιστρέφεται μία διεύθυνση, του παραλήπτη.
 * Αλλιώς (λίστα/screenshot): κάθε γραμμή με οδό + αριθμό είναι στάση.
 * Το αποτέλεσμα ελέγχεται πάντα από τον χρήστη πριν την εισαγωγή.
 */
object AddressParser {

    private val POSTAL = Regex("""\b(\d{3})\s?(\d{2})\b""")
    private val STREET_FIRST = Regex("""^(.*?\p{L}.*?)\s+(\d{1,4}\s?\p{L}?)(?=\s|,|$)""")
    private val NUMBER_FIRST = Regex("""^(\d{1,4}\s?\p{L}?)\s+(\p{L}.*)$""")
    private val SHIP_TO = Regex("""(?i)\bship\s*to\b""")
    private val SECTION_END = Regex("""(?i)tracking|billing|\bshp\b|^ups\b""")

    fun parse(lines: List<String>): List<ParsedStop> {
        val cleaned = lines.map { collapse(it) }.filter { it.isNotBlank() }
        val shipTo = cleaned.indexOfFirst { SHIP_TO.containsMatchIn(it) }
        val result = if (shipTo >= 0) {
            val section = cleaned.drop(shipTo + 1).takeWhile { !SECTION_END.containsMatchIn(it) }
            parseSection(section, labelMode = true).take(1)
        } else {
            parseSection(cleaned, labelMode = false)
        }
        return result.distinctBy { it.toLine().lowercase() }
    }

    private fun parseSection(lines: List<String>, labelMode: Boolean): List<ParsedStop> {
        val result = mutableListOf<ParsedStop>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val postal = POSTAL.find(line)
            val base = collapse(if (postal != null) line.removeRange(postal.range) else line)
            val parts = split(base)
            if (parts == null) {
                i++
                continue
            }
            val street = parts.first
            val number = parts.second
            var city = parts.third
            var postalCode = postal?.let { it.groupValues[1] + it.groupValues[2] } ?: ""
            var consumed = 1

            // Το ΤΚ και η πόλη είναι συνήθως στην επόμενη γραμμή.
            if (postalCode.isEmpty() && i + 1 < lines.size) {
                val next = lines[i + 1]
                val p = POSTAL.find(next)
                val nextBase = collapse(if (p != null) next.removeRange(p.range) else next)
                if (split(nextBase) == null) {
                    if (p != null) {
                        postalCode = p.groupValues[1] + p.groupValues[2]
                        city = nextBase.trim(' ', ',', '-')
                        consumed = 2
                    } else if (labelMode && city.isEmpty()) {
                        city = nextBase.trim(' ', ',', '-')
                        consumed = 2
                    }
                }
            }

            result += ParsedStop(street, number, postalCode, city)
            i += consumed
        }
        return result
    }

    /** Επιστρέφει (οδός, αριθμός, υπόλοιπο) ή null. Δοκιμάζει "ODOS 12" και μετά "12 ODOS". */
    private fun split(base: String): Triple<String, String, String>? {
        STREET_FIRST.find(base)?.let { m ->
            return Triple(
                m.groupValues[1].trim(),
                m.groupValues[2].replace(" ", "").uppercase(),
                base.substring(m.range.last + 1).trim(' ', ',', '-')
            )
        }
        NUMBER_FIRST.find(base)?.let { m ->
            return Triple(
                m.groupValues[2].trim(),
                m.groupValues[1].replace(" ", "").uppercase(),
                ""
            )
        }
        return null
    }

    private fun collapse(s: String): String =
        s.replace('\u00A0', ' ').replace(Regex("""\s+"""), " ").trim()
}
