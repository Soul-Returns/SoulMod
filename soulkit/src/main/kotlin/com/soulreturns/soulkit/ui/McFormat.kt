package com.soulreturns.soulkit.ui

/** The look of a [McRun]: [color] (RGB, or null for the text's own color) and the formats Minecraft has. */
public data class McStyle(
    /** RGB, or null for the paragraph's color. */
    public val color: Int? = null,
    /** Bold (drawn semibold). */
    public val bold: Boolean = false,
    /** Italic (drawn slanted). */
    public val italic: Boolean = false,
    /** Underlined. */
    public val underline: Boolean = false,
    /** Struck through. */
    public val strikethrough: Boolean = false,
    /** Obfuscated (drawn as a fixed scramble, not a changing one). */
    public val obfuscated: Boolean = false,
) {
    /** Shared styles. */
    public companion object {
        /** No color, no format. */
        public val PLAIN: McStyle = McStyle()
    }
}

/** A run of Minecraft-formatted text in one [style]. */
public data class McRun(
    /** The text (without format codes). */
    public val text: String,
    /** Its look. */
    public val style: McStyle,
)

/**
 * Legacy `§` codes into [McRun]s, the way Minecraft reads them: a color code (`§0`-`§f`, or `§x` followed by six
 * `§`-prefixed hex digits) sets the color and clears the formats, `§k §l §m §n §o` add obfuscated, bold, strikethrough,
 * underline and italic, `§r` goes back to the starting style; unknown codes and a trailing `§` are dropped.
 */
public object McFormat {
    private const val CODES = "0123456789abcdef"

    /** Minecraft's RGB of the sixteen color codes, `§0` to `§f`. */
    public val COLORS: IntArray = intArrayOf(
        0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
        0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF,
    )

    /** [text] with its `§` codes read into runs, starting in [base]. Empty runs are left out. */
    public fun parse(text: String, base: McStyle = McStyle.PLAIN): List<McRun> {
        val out = ArrayList<McRun>()
        parseInto(text, base, out)
        return out
    }

    /** [parse], adding to [out]. */
    public fun parseInto(text: String, base: McStyle, out: MutableList<McRun>) {
        var st = base
        val run = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c != '§') {
                run.append(c)
                i++
                continue
            }
            if (run.isNotEmpty()) {
                out.add(McRun(run.toString(), st))
                run.setLength(0)
            }
            if (i + 1 >= text.length) break
            val code = text[i + 1].lowercaseChar()
            val hex = if (code == 'x') hexColor(text, i) else -1
            val color = CODES.indexOf(code)
            if (hex >= 0) {
                st = McStyle(color = hex)
                i += 14
                continue
            } else if (color >= 0) {
                st = McStyle(color = COLORS[color])
            } else if (code == 'r') {
                st = base
            } else if (code == 'k') {
                st = st.copy(obfuscated = true)
            } else if (code == 'l') {
                st = st.copy(bold = true)
            } else if (code == 'm') {
                st = st.copy(strikethrough = true)
            } else if (code == 'n') {
                st = st.copy(underline = true)
            } else if (code == 'o') {
                st = st.copy(italic = true)
            }
            i += 2
        }
        if (run.isNotEmpty()) out.add(McRun(run.toString(), st))
    }

    /** The RGB of a `§x§R§R§G§G§B§B` color starting at [at], or -1 when it is not one. */
    private fun hexColor(text: String, at: Int): Int {
        if (at + 13 >= text.length) return -1
        var rgb = 0
        for (k in 0 until 6) {
            if (text[at + 2 + k * 2] != '§') return -1
            val d = Character.digit(text[at + 3 + k * 2], 16)
            if (d < 0) return -1
            rgb = rgb shl 4 or d
        }
        return rgb
    }

    /** The text of [runs] without codes. */
    public fun plain(runs: List<McRun>): String {
        val sb = StringBuilder()
        for (r in runs) sb.append(r.text)
        return sb.toString()
    }

    /** [text] without its `§` codes. */
    public fun strip(text: String): String = plain(parse(text))

    private const val SCRAMBLE = "abcdeghkmnopqrsuvwxyz0123456789"

    /**
     * [text] scrambled the same way every time (obfuscated text drawn still): each character but spaces becomes one
     * picked from its code and position, so the run keeps about its length.
     */
    public fun scramble(text: String): String {
        val chars = text.toCharArray()
        for (i in chars.indices) {
            if (chars[i] == ' ' || chars[i] == '\n') continue
            chars[i] = SCRAMBLE[Math.floorMod(chars[i].code * 31 + i * 17, SCRAMBLE.length)]
        }
        return String(chars)
    }
}
