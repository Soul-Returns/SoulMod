package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import java.util.Locale
import kotlin.math.ceil

/** The text level's color of [style] in this theme: titles strong, headings heading, body body, small sizes dim, captions the accent label. */
public fun KitTheme.textColorOf(style: TypeStyle): Int =
    if (style === Tokens.Type.CAPTION) {
        accentLabel
    } else if (style === Tokens.Type.TITLE || style === Tokens.Type.TOOL_TITLE || style === Tokens.Type.PAGE_TITLE || style === Tokens.Type.DISPLAY) {
        textStrong
    } else if (style === Tokens.Type.HEADING) {
        textHeading
    } else if (style === Tokens.Type.SMALL || style === Tokens.Type.DETAIL) {
        textDim
    } else {
        textBody
    }

/** The line height of [style] in whole px. */
internal fun lineHeightOf(style: TypeStyle): Int = ceil(style.lineHeight - 0.01f).toInt()

/**
 * Text in one [TypeStyle]: one line that ends in an ellipsis when its box is narrower, or with [wrap] a paragraph
 * broken at spaces (words longer than the line are cut), at most [maxLines] lines (the last ending in an ellipsis).
 */
public class TextNode(
    text: String,
    /** The type style. */
    public val style: TypeStyle,
    /** The color, or null for the style's level color ([textColorOf]). */
    public val color: Int?,
    /** Whether the text wraps. */
    public val wrap: Boolean,
    /** Most lines shown when wrapping. */
    public val maxLines: Int,
) : Node() {
    /** The text as drawn (upper-cased for an uppercase style). */
    public val text: String = if (style.uppercase) text.uppercase(Locale.ROOT) else text

    private var lines: List<String> = emptyList()
    private val lineH = lineHeightOf(style)

    /**
     * A wrapping text that may break inside any word, so it never asks for more width than it gets (CSS
     * `word-break: break-all`): codes, URLs, hashes. Off, a word only breaks when it is wider than the whole line, and the
     * longest word is the text's min-content.
     */
    public var breakAnywhere: Boolean = false

    init {
        shrink = !wrap
        label = text
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        if (!wrap) return size(ceil(ctx.textWidth(text, style)).toInt(), lineH)
        val ls = Wrap.lines(text, maxW, style, ctx, maxLines)
        var w = 0
        for (l in ls) w = maxOf(w, ceil(ctx.textWidth(l, style)).toInt())
        return size(w, lineH * ls.size.coerceAtLeast(1))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        if (!wrap) return if (shrink) 0 else natural
        if (breakAnywhere) return 0
        // The longest word: wrapping never breaks inside one unless it is wider than the line.
        var m = 0f
        for (w in text.split(' ')) m = maxOf(m, ctx.textWidth(w, style))
        return ceil(m).toInt()
    }

    override fun layoutContent(ctx: LayoutContext) {
        lines = if (wrap) Wrap.lines(text, contentW, style, ctx, maxLines) else listOf(Wrap.ellipsize(text, contentW, style, ctx))
    }

    override fun drawSelf(d: KitDraw) {
        val c = color ?: d.theme.textColorOf(style)
        for (i in lines.indices) d.text(lines[i], contentX.toFloat(), (contentY + i * lineH).toFloat(), style, c)
    }
}

/** Line breaking and ellipses for text nodes. */
public object Wrap {
    private const val ELLIPSIS = "…"

    /** [text] cut to fit [maxW] px in [style], ending in an ellipsis when cut. */
    public fun ellipsize(text: String, maxW: Int, style: TypeStyle, ctx: LayoutContext): String {
        if (ctx.textWidth(text, style) <= maxW + 0.5f) return text
        var lo = 0
        var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (ctx.textWidth(text.substring(0, mid).trimEnd() + ELLIPSIS, style) <= maxW + 0.5f) lo = mid else hi = mid - 1
        }
        return if (lo == 0) ELLIPSIS else text.substring(0, lo).trimEnd() + ELLIPSIS
    }

    /** [text] broken into lines of at most [maxW] px at spaces (and explicit newlines), at most [maxLines]. */
    public fun lines(text: String, maxW: Int, style: TypeStyle, ctx: LayoutContext, maxLines: Int = Int.MAX_VALUE): List<String> {
        val out = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            val line = StringBuilder()
            for (word in paragraph.split(' ')) {
                if (word.isEmpty()) continue
                if (line.isNotEmpty()) {
                    val candidate = "$line $word"
                    if (fits(candidate, maxW, style, ctx)) {
                        line.append(' ').append(word)
                        continue
                    }
                    out.add(line.toString())
                    line.clear()
                }
                if (fits(word, maxW, style, ctx)) line.append(word)
                else line.append(splitWord(word, maxW, style, ctx) { out.add(it) })
            }
            out.add(line.toString())
        }
        if (out.size > maxLines) {
            val kept = ArrayList(out.subList(0, maxLines))
            kept[maxLines - 1] = ellipsize(kept[maxLines - 1] + " " + out[maxLines], maxW, style, ctx)
            return kept
        }
        return out
    }

    private fun fits(word: String, maxW: Int, style: TypeStyle, ctx: LayoutContext): Boolean = ctx.textWidth(word, style) <= maxW + 0.5f
}

// Probe outwards from each break rather than repeatedly measuring the entire tail of a long URL or hash.
private inline fun splitWord(text: String, width: Int, style: TypeStyle, ctx: LayoutContext, emit: (String) -> Unit): String {
    var start = 0
    var remaining = text.codePointCount(0, text.length)
    while (remaining > 1) {
        var lo = 1
        var hi = minOf(remaining, 16)
        while (lo < hi) {
            val end = text.offsetByCodePoints(start, hi)
            if (ctx.textWidth(text.substring(start, end), style) > width + 0.5f) break
            lo = hi
            hi = minOf(remaining, hi * 2)
        }
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            val end = text.offsetByCodePoints(start, mid)
            if (ctx.textWidth(text.substring(start, end), style) <= width + 0.5f) lo = mid else hi = mid - 1
        }
        if (lo == remaining) break
        val end = text.offsetByCodePoints(start, lo)
        emit(text.substring(start, end))
        start = end
        remaining -= lo
    }
    return text.substring(start)
}

/**
 * A paragraph of [Run]s: each run its own color and weight, wrapping at spaces like [TextNode] (runs may break inside),
 * or one line when not [wrap].
 */
public class RichTextNode(
    /** The runs. */
    public val runs: List<Run>,
    /** The type style (runs marked bold use its semibold weight). */
    public val style: TypeStyle,
    /** The paragraph's color, or null for the style's level color. */
    public val color: Int?,
    /** Whether the paragraph wraps. */
    public val wrap: Boolean,
) : Node() {
    private val bold = TypeStyle(style.px, 600, style.tracking, style.uppercase, style.lineHeight)
    private val lineH = lineHeightOf(style)

    /** One word piece: its run, text, x and line after layout. */
    private class Piece(val run: Int, val text: String, val space: Boolean) {
        var width = 0f
        var x = 0f
        var line = 0
    }

    /** Allow an oversized word or code chip to break across lines and not set a minimum width, as in [TextNode.breakAnywhere]. */
    public var breakAnywhere: Boolean = false

    private val pieces = ArrayList<Piece>()
    private var laidOut = pieces
    private var lineCount = 1

    init {
        label = runs.joinToString("") { it.text }
        // A space between pieces, wherever it was: inside a run, or at the end of one and the start of the next.
        var pending = false
        for ((i, r) in runs.withIndex()) {
            if (r.code) {
                pieces.add(Piece(i, r.text, pending && pieces.isNotEmpty()))
                pending = false
                continue
            }
            var first = true
            for (w in r.text.split(' ')) {
                if (!first) pending = true
                if (w.isNotEmpty()) {
                    pieces.add(Piece(i, w, pending && pieces.isNotEmpty()))
                    pending = false
                }
                first = false
            }
        }
    }

    private fun styleOf(run: Int): TypeStyle = if (runs[run].bold) bold else style

    private fun measurePieces(maxW: Int, ctx: LayoutContext) {
        laidOut = pieces
        for (i in pieces.indices) {
            val p = pieces[i]
            val pad = if (runs[p.run].code) 2 * CODE_PAD else 0
            val face = styleOf(p.run)
            p.width = ctx.textWidth(p.text, face) + pad
            if (wrap && breakAnywhere && p.width > maxW + 0.5f) {
                if (laidOut === pieces) {
                    laidOut = ArrayList(pieces.size)
                    for (j in 0 until i) laidOut.add(pieces[j])
                }
                val last = splitWord(p.text, maxW - pad, face, ctx) { part ->
                    laidOut.add(Piece(p.run, part, p.space).also { it.width = ctx.textWidth(part, face) + pad })
                }
                laidOut.add(Piece(p.run, last, p.space).also { it.width = ctx.textWidth(last, face) + pad })
            } else if (laidOut !== pieces) {
                laidOut.add(p)
            }
        }
    }

    private fun flow(maxW: Int, ctx: LayoutContext): Int {
        measurePieces(maxW, ctx)
        val space = ctx.textWidth(" ", style)
        var x = 0f
        var line = 0
        var widest = 0f
        for (p in laidOut) {
            val gap = if (p.space && x > 0f) space else 0f
            if (wrap && x > 0f && x + gap + p.width > maxW + 0.5f) {
                line++
                x = 0f
            } else {
                x += gap
            }
            p.x = x
            p.line = line
            x += p.width
            widest = maxOf(widest, x)
        }
        lineCount = line + 1
        return ceil(widest).toInt()
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val w = flow(maxW, ctx)
        return size(w, lineH * lineCount)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        if (!wrap) return natural
        if (breakAnywhere) return 0
        var m = 0f
        for (p in pieces) m = maxOf(m, p.width)
        return ceil(m).toInt()
    }

    override fun layoutContent(ctx: LayoutContext) {
        flow(contentW, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        val base = color ?: d.theme.textColorOf(style)
        for (i in laidOut.indices) {
            val p = laidOut[i]
            val r = runs[p.run]
            val x = contentX + p.x
            val y = contentY + p.line * lineH
            if (r.code) {
                val left = Math.round(x)
                d.panel(left, y, Math.round(x + p.width), y + lineH, Tokens.Radius.KBD, d.theme.surfaceControl)
            }
            d.text(p.text, if (r.code) x + CODE_PAD else x, y.toFloat(), styleOf(p.run), r.color ?: base)
        }
    }

    private companion object {
        const val CODE_PAD = 3
    }
}
