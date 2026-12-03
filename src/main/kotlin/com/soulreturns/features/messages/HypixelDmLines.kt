package com.soulreturns.features.messages

import com.soulreturns.util.MessageDetector

/**
 * A Hypixel private message line as the server sent it: `From [MVP+] Kaeso: text` or `To Kaeso: text`.
 * [display] is the rank and name with their `§` colors (`§b[MVP§c+§b] Kaeso`), the form Soul's own lines reuse.
 */
data class HypixelDm(val outgoing: Boolean, val name: String, val display: String, val text: String)

/** Reads Hypixel's `/msg` lines and the rank-colored names in them. Pure string logic. */
object HypixelDmLines {
    private val LINE = Regex("^(From|To) ((?:\\[[^\\]]+] )?([A-Za-z0-9_]{1,16})): (.*)$", RegexOption.DOT_MATCHES_ALL)

    /** [legacy] = the line with its `§` codes ([com.soulreturns.util.toLegacyText]), trimmed. */
    fun parse(legacy: String): HypixelDm? {
        val plain = MessageDetector.stripColorCodes(legacy)
        val match = LINE.matchEntire(plain) ?: return null
        val keyword = match.groupValues[1]
        val rankName = match.groupValues[2]
        val start = keyword.length + 1
        return HypixelDm(
            outgoing = keyword == "To",
            name = match.groupValues[3],
            display = legacySlice(legacy, start, start + rankName.length),
            text = match.groupValues[4],
        )
    }

    private val CHANNEL = Regex("^(Party > |Guild > )((?:\\[[^\\]]+] )?([A-Za-z0-9_]{1,16}))(?: \\[[^\\]]+])?: .*$", RegexOption.DOT_MATCHES_ALL)

    /** The name and rank-colored name of a party or guild chat line's sender, so Soul lines can show the rank. */
    fun chatDisplay(legacy: String): Pair<String, String>? {
        val plain = MessageDetector.stripColorCodes(legacy)
        val match = CHANNEL.matchEntire(plain) ?: return null
        val start = match.groupValues[1].length
        return match.groupValues[3] to legacySlice(legacy, start, start + match.groupValues[2].length)
    }

    /** The plain name in gray, as Hypixel shows a player without a rank. */
    fun plainDisplay(name: String): String = "§7$name"

    /**
     * The part of [legacy] whose visible characters are [start] until [end] (indices into the text without codes),
     * with the colors and formats in effect at [start] in front and `§r` dropped.
     */
    fun legacySlice(legacy: String, start: Int, end: Int): String {
        val out = StringBuilder()
        var active = ""
        var started = false
        var plain = 0
        var i = 0
        while (i < legacy.length && plain < end) {
            val c = legacy[i]
            if (c == '§' && i + 1 < legacy.length) {
                val code = legacy[i + 1].lowercaseChar()
                if (started) {
                    if (code != 'r') out.append('§').append(code)
                } else if (code == 'r') {
                    active = ""
                } else if (code in "0123456789abcdef") {
                    active = "§$code"
                } else {
                    active += "§$code"
                }
                i += 2
                continue
            }
            if (plain >= start) {
                if (!started) {
                    out.append(active)
                    started = true
                }
                out.append(c)
            }
            plain++
            i++
        }
        return out.toString()
    }
}
