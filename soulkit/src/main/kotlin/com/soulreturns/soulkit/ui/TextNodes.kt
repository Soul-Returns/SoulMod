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
            var line = StringBuilder()
            for (word in paragraph.split(' ')) {
                if (word.isEmpty()) continue
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (ctx.textWidth(candidate, style) <= maxW + 0.5f || line.isEmpty() && fits(word, maxW, style, ctx)) {
                    line = StringBuilder(candidate)
                    continue
                }
                if (line.isNotEmpty()) out.add(line.toString())
                line = StringBuilder()
                var rest = word
                // A word longer than the line is cut where it stops fitting.
                while (ctx.textWidth(rest, style) > maxW + 0.5f && rest.length > 1) {
                    var n = rest.length - 1
                    while (n > 1 && ctx.textWidth(rest.substring(0, n), style) > maxW + 0.5f) n--
                    out.add(rest.substring(0, n))
                    rest = rest.substring(n)
                }
                line.append(rest)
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

    private val pieces = ArrayList<Piece>()
    private var lineCount = 1

    init {
        label = runs.joinToString("") { it.text }
        // A space between pieces, wherever it was: inside a run, or at the end of one and the start of the next.
        var pending = false
        for ((i, r) in runs.withIndex()) {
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

    private fun flow(maxW: Int, ctx: LayoutContext): Int {
        val space = ctx.textWidth(" ", style)
        var x = 0f
        var line = 0
        var widest = 0f
        for (p in pieces) {
            p.width = ctx.textWidth(p.text, styleOf(p.run))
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
        var m = 0f
        for (p in pieces) m = maxOf(m, p.width)
        return ceil(m).toInt()
    }

    override fun layoutContent(ctx: LayoutContext) {
        flow(contentW, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        val base = color ?: d.theme.textColorOf(style)
        for (i in pieces.indices) {
            val p = pieces[i]
            val r = runs[p.run]
            d.text(p.text, contentX + p.x, (contentY + p.line * lineH).toFloat(), styleOf(p.run), r.color ?: base)
        }
    }
}
