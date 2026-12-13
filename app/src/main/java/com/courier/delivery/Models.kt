package com.courier.delivery

fun tr(el: Boolean, gr: String, en: String): String = if (el) gr else en

data class Stop(
    val id: Long,
    val street: String,
    val number: String = "",
    val postalCode: String = "",
    val city: String = "",
    val info: String = "",          // όροφος / θέση στο φορτηγό
    val packages: Int = 1,
    val lat: Double? = null,
    val lng: Double? = null,
    val done: Boolean = false,
    val doneAt: Long? = null
) {
    val addressLine: String
        get() = buildString {
            append(street)
            if (number.isNotBlank()) append(" ").append(number)
            val tail = listOf(postalCode, city).filter { it.isNotBlank() }.joinToString(" ")
            if (tail.isNotBlank()) append(", ").append(tail)
        }

    /** Ίδιο κλειδί = ίδια διεύθυνση, άρα τα δέματα ομαδοποιούνται σε μία στάση. */
    val groupKey: String
        get() = TextKey.key("$street $number $postalCode")
}
