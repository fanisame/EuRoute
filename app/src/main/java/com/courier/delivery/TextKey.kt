package com.courier.delivery

import java.text.Normalizer

/**
 * Κανονικοποίηση κειμένου ώστε ελληνικά και greeklish να δίνουν το ίδιο "κλειδί".
 * Π.χ. "Αριστοτέλους", "ARISTOTELOUS" και "Aristotelus" -> "aristotelus".
 * Είναι ευρετική (heuristic): δουλεύει καλά για αναζήτηση/αυτόματη συμπλήρωση.
 */
object TextKey {
    private val letters = mapOf(
        'α' to "a", 'β' to "v", 'γ' to "g", 'δ' to "d", 'ε' to "e", 'ζ' to "z",
        'η' to "i", 'θ' to "th", 'ι' to "i", 'κ' to "k", 'λ' to "l", 'μ' to "m",
        'ν' to "n", 'ξ' to "x", 'ο' to "o", 'π' to "p", 'ρ' to "r", 'σ' to "s",
        'ς' to "s", 'τ' to "t", 'υ' to "i", 'φ' to "f", 'χ' to "x", 'ψ' to "ps",
        'ω' to "o"
    )
    private val greekDigraphs = listOf(
        "ου" to "u", "μπ" to "b", "ντ" to "d", "γκ" to "g", "γγ" to "g",
        "ει" to "i", "οι" to "i", "αι" to "e", "υι" to "i"
    )
    private val latinDigraphs = listOf(
        "ou" to "u", "mp" to "b", "nt" to "d", "gk" to "g", "gg" to "g",
        "ei" to "i", "oi" to "i", "ai" to "e", "ph" to "f", "ch" to "x",
        "kh" to "x", "ks" to "x", "y" to "i"
    )
    private val marks = Regex("\\p{Mn}+")
    private val nonAlnum = Regex("[^a-z0-9]+")

    fun key(input: String): String {
        var s = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD).replace(marks, "")
        for ((g, l) in greekDigraphs) s = s.replace(g, l)
        val sb = StringBuilder()
        for (c in s) sb.append(letters[c] ?: c.toString())
        s = sb.toString()
        for ((a, b) in latinDigraphs) s = s.replace(a, b)
        return s.replace(nonAlnum, " ").trim()
    }
}
