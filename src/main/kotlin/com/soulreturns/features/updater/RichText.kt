package com.soulreturns.features.updater

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Run

/** Inline update markup: `**bold**` and `` `code` ``. Unclosed markers stay literal. */
object RichText {
    const val PLAIN = 0
    const val BOLD = 1
    const val CODE = 2

    /** A run of text in one style ([PLAIN], [BOLD], [CODE]). */
    data class Span(val text: String, val style: Int)

    fun runs(spans: List<Span>): List<Run> = spans.map {
        when (it.style) {
            CODE -> Run(it.text, Tokens.Accent.LABEL, code = true)
            BOLD -> Run(it.text, Tokens.Text.STRONG, bold = true)
            else -> Run(it.text)
        }
    }

    fun parse(text: String): List<Span> {
        val out = ArrayList<Span>()
        val plain = StringBuilder()
        var i = 0
        fun flush() {
            if (plain.isNotEmpty()) out += Span(plain.toString(), PLAIN)
            plain.clear()
        }
        while (i < text.length) {
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    flush()
                    out += Span(text.substring(i + 2, end), BOLD)
                    i = end + 2
                    continue
                }
            } else if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flush()
                    out += Span(text.substring(i + 1, end), CODE)
                    i = end + 1
                    continue
                }
            }
            plain.append(text[i])
            i++
        }
        flush()
        return out
    }
}
