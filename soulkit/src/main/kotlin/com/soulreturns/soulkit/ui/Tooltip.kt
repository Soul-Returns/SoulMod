package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** One line of a [KitTooltip]: [text] in [color] (null: the tooltip's body color). */
public class TooltipLine(
    /** The text; it wraps at the tooltip's width. */
    public val text: String,
    /** Its color, or null for the default. */
    public val color: Int? = null,
)

/**
 * A rich tooltip: an optional [title], body [lines] (each its own color) and the [keys] of a shortcut drawn as key
 * chips next to the title. Give a node one with `tooltip { title("…"); line("…"); keys("Ctrl", "K") }`.
 */
public class KitTooltip(
    /** The title (semibold, strong), or null. */
    public val title: String?,
    /** Body lines. */
    public val lines: List<TooltipLine>,
    /** Shortcut keys, one chip each (`"Ctrl"`, `"K"`). */
    public val keys: List<String>,
) {
    /** The whole tooltip as one line of plain text (narration, and the node's [Node.tooltip]). */
    public val plainText: String = buildString {
        if (title != null) append(title)
        for (l in lines) {
            if (isNotEmpty()) append(". ")
            append(l.text)
        }
        if (keys.isNotEmpty()) {
            if (isNotEmpty()) append(". ")
            append(keys.joinToString(" "))
        }
    }
}

/** Builds a [KitTooltip]; see [tooltip]. */
@KitDsl
public class TooltipBuilder internal constructor() {
    private var title: String? = null
    private val lines = ArrayList<TooltipLine>()
    private val keys = ArrayList<String>()

    /** Sets the title. */
    public fun title(text: String) {
        title = text
    }

    /** Adds a body line, in [color] when given (a warning in amber, a value in green). */
    public fun line(text: String, color: Int? = null) {
        lines.add(TooltipLine(text, color))
    }

    /** Sets the shortcut's keys, one chip each. */
    public fun keys(vararg keys: String) {
        this.keys.clear()
        this.keys.addAll(keys)
    }

    internal fun build(): KitTooltip = KitTooltip(title, lines.toList(), keys.toList())
}

/** A [KitTooltip] from a builder block. */
public fun kitTooltip(block: TooltipBuilder.() -> Unit): KitTooltip = TooltipBuilder().apply(block).build()

/** A rich tooltip ([KitTooltip]): title, colored lines, shortcut chips. Shown after the same hover delay as a plain one. */
public fun <T : Node> T.tooltip(tip: KitTooltip): T = apply {
    richTooltip = tip
    tooltip = tip.plainText
}

/** A rich tooltip built in [block]: `tooltip { title("Copy"); line("To the clipboard"); keys("Ctrl", "C") }`. */
public fun <T : Node> T.tooltip(block: TooltipBuilder.() -> Unit): T = tooltip(kitTooltip(block))

/** A rich tooltip's measured lines and size (once per tooltip shown, not per frame). */
internal class TooltipLayout(val tip: KitTooltip, ctx: LayoutContext) {
    val rows = ArrayList<String>()
    val rowColors = ArrayList<Int?>()
    val keyW = IntArray(tip.keys.size)
    val keysW: Int
    val titleW: Int
    val w: Int
    val h: Int

    init {
        var kw = 0
        for (i in tip.keys.indices) {
            keyW[i] = ceil(ctx.textWidth(tip.keys[i], KEY)).toInt() + 10
            kw += keyW[i] + if (i > 0) KEY_GAP else 0
        }
        keysW = kw
        titleW = if (tip.title != null) ceil(ctx.textWidth(tip.title, TITLE)).toInt() else 0
        val inner = MAX_W - PAD_X * 2
        var widest = if (tip.title != null) titleW + if (kw > 0) KEYS_GAP + kw else 0 else kw
        for (l in tip.lines) {
            for (row in Wrap.lines(l.text, inner, BODY, ctx)) {
                rows.add(row)
                rowColors.add(l.color)
                widest = maxOf(widest, ceil(ctx.textWidth(row, BODY)).toInt())
            }
        }
        w = minOf(widest, inner) + PAD_X * 2
        var hh = PAD_Y * 2
        if (tip.title != null) hh += lineHeightOf(TITLE)
        if (tip.title == null && kw > 0) hh += KEY_H
        if (rows.isNotEmpty()) hh += (if (tip.title != null || kw > 0) ROW_GAP else 0) + rows.size * lineHeightOf(BODY)
        h = hh
    }

    companion object {
        val TITLE = TypeStyle(10.5f, 600, 0f, false, 14f)
        val BODY = Tokens.Type.SMALL
        val KEY = TypeStyle(9.5f, 600, 0f, false, 12f)
        const val MAX_W = 240
        const val PAD_X = 8
        const val PAD_Y = 5
        const val KEY_H = 14
        const val KEY_GAP = 3
        const val KEYS_GAP = 12
        const val ROW_GAP = 3
    }
}

/** Draws a rich tooltip's panel at ([x], [y]) at [p] (0..1) of its opacity. */
internal fun drawTooltip(d: KitDraw, l: TooltipLayout, x: Int, y: Int, p: Float) {
    val t = d.theme
    SoulPanel.draw(d.g, x, y, x + l.w, y + l.h, Tokens.Radius.TOOLTIP, d.color(t.surfaceTooltip, p), d.color(t.borderTooltip, p), 1f, d.scissor)
    var cy = y + TooltipLayout.PAD_Y
    val title = l.tip.title
    if (title != null) {
        d.text(title, x + TooltipLayout.PAD_X.toFloat(), cy.toFloat(), TooltipLayout.TITLE, d.color(t.textStrong, p))
        if (l.keysW > 0) drawKeys(d, l, x + l.w - TooltipLayout.PAD_X - l.keysW, cy + (lineHeightOf(TooltipLayout.TITLE) - TooltipLayout.KEY_H) / 2, p)
        cy += lineHeightOf(TooltipLayout.TITLE)
    } else if (l.keysW > 0) {
        drawKeys(d, l, x + TooltipLayout.PAD_X, cy, p)
        cy += TooltipLayout.KEY_H
    }
    if (l.rows.isEmpty()) return
    if (title != null || l.keysW > 0) cy += TooltipLayout.ROW_GAP
    val body = if (title != null) t.textSecondary else t.textPrimary
    val lh = lineHeightOf(TooltipLayout.BODY)
    for (i in l.rows.indices) {
        d.text(l.rows[i], x + TooltipLayout.PAD_X.toFloat(), cy.toFloat(), TooltipLayout.BODY, d.color(l.rowColors[i] ?: body, p))
        cy += lh
    }
}

private fun drawKeys(d: KitDraw, l: TooltipLayout, x0: Int, y: Int, p: Float) {
    val t = d.theme
    var x = x0
    for (i in l.tip.keys.indices) {
        val kw = l.keyW[i]
        d.panel(x, y, x + kw, y + TooltipLayout.KEY_H, Tokens.Radius.KBD, d.color(t.surfaceKbd, p), d.color(t.borderControl, p))
        d.text(l.tip.keys[i], x + 5f, y + (TooltipLayout.KEY_H - lineHeightOf(TooltipLayout.KEY)) / 2f, TooltipLayout.KEY, d.color(t.textSecondary, p))
        x += kw + TooltipLayout.KEY_GAP
    }
}

/** A rich tooltip's panel drawn in place, as a static specimen (galleries, docs); the live one follows the pointer. */
public class TooltipPanel(
    /** The tooltip shown. */
    public val tip: KitTooltip,
) : Node() {
    private var layout: TooltipLayout? = null

    init {
        label = tip.plainText
    }

    override val radius: Float get() = Tokens.Radius.TOOLTIP

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val l = TooltipLayout(tip, ctx)
        layout = l
        return size(l.w, l.h)
    }

    override fun drawSelf(d: KitDraw) {
        val l = layout ?: return
        drawTooltip(d, l, x, y, 1f)
    }
}

/** A rich tooltip's panel in place (a specimen of what [tooltip] shows on hover). */
public fun KitBuilder.tooltipPanel(tip: KitTooltip): TooltipPanel = add(TooltipPanel(tip))
