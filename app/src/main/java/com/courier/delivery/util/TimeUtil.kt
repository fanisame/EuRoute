package com.courier.delivery.util

import java.util.Locale

/** Delivery times are stored as "HH:mm" text. */
object TimeUtil {
    private val pattern = Regex("^(\\d{1,2})[:.]?(\\d{2})$")

    fun minutes(s: String?): Int? {
        if (s.isNullOrBlank()) return null
        val m = pattern.find(s.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val mi = m.groupValues[2].toInt()
        if (h > 23 || mi > 59) return null
        return h * 60 + mi
    }

    fun format(totalMinutes: Int): String =
        String.format(Locale.US, "%02d:%02d", totalMinutes / 60, totalMinutes % 60)

    /** "9.30" / "0930" / "9:30" -> "09:30"; anything invalid -> null */
    fun clean(s: String?): String? = minutes(s)?.let { format(it) }

    fun nowMinutes(): Int {
        val t = java.time.LocalTime.now()
        return t.hour * 60 + t.minute
    }
}
