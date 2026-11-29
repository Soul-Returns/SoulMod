package com.soulreturns.features.cosmetics.name

/**
 * Finds player names in plain text: word-bounded tokens of Minecraft name characters (`A-Z a-z 0-9 _`,
 * 1..16 long) that the lookup knows. No closed set of chat formats: any position counts as long as the
 * name is not part of a longer word (`Soul` never matches inside `SoulTester` or `Soul_`).
 */
object NameMatcher {
    const val MAX_NAME = 16

    fun isNameChar(cp: Int): Boolean =
        (cp in 'a'.code..'z'.code) || (cp in 'A'.code..'Z'.code) || (cp in '0'.code..'9'.code) || cp == '_'.code

    /** Every token of [cps] for which [accept] returns non-null, as (start, length, value) in codepoint indices. */
    fun <T : Any> tokens(cps: IntArray, accept: (String) -> T?): List<Match<T>> {
        var out: MutableList<Match<T>>? = null
        var i = 0
        val n = cps.size
        while (i < n) {
            if (!isNameChar(cps[i])) { i++; continue }
            var j = i
            while (j < n && isNameChar(cps[j])) j++
            val len = j - i
            if (len <= MAX_NAME) {
                val value = accept(String(cps, i, len))
                if (value != null) (out ?: ArrayList<Match<T>>(2).also { out = it }).add(Match(i, len, value))
            }
            i = j
        }
        return out ?: emptyList()
    }

    /** First word-bounded occurrence of exactly [name] in [cps], or -1. */
    fun find(cps: IntArray, name: String): Int {
        val target = name.codePoints().toArray()
        if (target.isEmpty()) return -1
        val last = cps.size - target.size
        var i = 0
        outer@ while (i <= last) {
            for (k in target.indices) if (cps[i + k] != target[k]) { i++; continue@outer }
            val before = i == 0 || !isNameChar(cps[i - 1])
            val after = i + target.size == cps.size || !isNameChar(cps[i + target.size])
            if (before && after) return i
            i++
        }
        return -1
    }

    data class Match<T>(val start: Int, val length: Int, val value: T)
}
