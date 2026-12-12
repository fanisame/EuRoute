package com.courier.delivery.util

import java.text.Normalizer

/**
 * One "sound key" for Greek and Latin (Greeklish) text, so that "Ermou", "Ermoy" and "Ερμού"
 * give the same key and can be matched with each other, even while the word is still being typed.
 */
object Phonetic {
    private val greekToLatin: Map<Char, String> = mapOf(
        'α' to "a", 'β' to "v", 'γ' to "g", 'δ' to "d", 'ε' to "e", 'ζ' to "z",
        'η' to "i", 'θ' to "th", 'ι' to "i", 'κ' to "k", 'λ' to "l", 'μ' to "m",
        'ν' to "n", 'ξ' to "ks", 'ο' to "o", 'π' to "p", 'ρ' to "r", 'σ' to "s",
        'τ' to "t", 'υ' to "i", 'φ' to "f", 'χ' to "ch", 'ψ' to "ps", 'ω' to "o"
    )

    /**
     * Every typed word must be the start of a street word, in order:
     * "ag nik" matches "Αγίου Νικολάου". With [anywhere] the words may start in the middle of the name.
     */
    fun prefixMatch(typedKey: String, streetKey: String, anywhere: Boolean): Boolean {
        val t = typedKey.split(" ").filter { it.isNotEmpty() }
        val w = streetKey.split(" ").filter { it.isNotEmpty() }
        if (t.isEmpty() || w.size < t.size) return false
        val lastStart = if (anywhere) w.size - t.size else 0
        for (start in 0..lastStart) {
            if (t.indices.all { w[start + it].startsWith(t[it]) }) return true
        }
        return false
    }

    fun key(input: String): String {
        var t = Normalizer.normalize(input.trim().lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace('ς', 'σ')
        // Greek digraphs whose sound differs from their letters
        t = t.replace("ου", "ou").replace("αυ", "av").replace("ευ", "ev")
        val sb = StringBuilder()
        for (ch in t) sb.append(greekToLatin[ch] ?: ch.toString())
        t = sb.toString()
        // Latin spellings of the same sounds
        t = t.replace("oy", "u").replace("ay", "av").replace("ey", "ev")
            .replace("ou", "u").replace("au", "av").replace("eu", "ev")
            .replace("ai", "e").replace("ei", "i").replace("oi", "i").replace("ui", "i")
            .replace("mp", "v").replace("nt", "d").replace("gk", "g").replace("gg", "g")
            .replace("ks", "x").replace("ch", "h").replace("ph", "v").replace("th", "t")
        t = t.replace('b', 'v').replace('f', 'v').replace('c', 'k').replace('q', 'k')
            .replace('y', 'i').replace('w', 'o').replace('j', 'i')
        // fold similar vowels, so a half-typed "Ermo" still matches "Ερμού"
        t = t.replace('u', 'o').replace('e', 'i')

        val out = StringBuilder()
        var prev = ' '
        for (ch in t) {
            if (!(ch.isLetterOrDigit() || ch == ' ')) continue
            if (ch == ' ' && prev == ' ') continue
            if (ch.isLetter() && ch == prev) continue // ll -> l
            out.append(ch)
            prev = ch
        }
        return out.toString().trim()
    }
}
