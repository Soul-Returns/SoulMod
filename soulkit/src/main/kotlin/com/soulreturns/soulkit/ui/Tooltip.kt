package com.soulreturns.soulkit.ui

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
 * chips. Give a node one with `tooltip { title("…"); line("…"); keys("Ctrl", "K") }`.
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
        fun part(text: String) {
            for (line in text.lineSequence()) {
                val words = line.trim()
                if (words.isEmpty()) continue
                if (isNotEmpty()) {
                    if (last() !in ".!?…") append('.')
                    append(' ')
                }
                append(words)
            }
        }
        if (title != null) part(title)
        for (line in lines) part(line.text)
        if (keys.isNotEmpty()) part(keys.joinToString(" "))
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

/** A rich tooltip ([KitTooltip]): title, colored lines and shortcut chips, shown on hover or keyboard focus. */
public fun <T : Node> T.tooltip(tip: KitTooltip): T = apply {
    richTooltip = tip
    tooltip = tip.plainText
}

/** A rich tooltip built in [block]: `tooltip { title("Copy"); line("To the clipboard"); keys("Ctrl", "C") }`. */
public fun <T : Node> T.tooltip(block: TooltipBuilder.() -> Unit): T = tooltip(kitTooltip(block))

/** Shared measurement for live and specimen tooltips, with the viewport width applied before wrapping. */
internal class TooltipLayout(tip: KitTooltip, ctx: LayoutContext, val maxWidth: Int) {
    class KeyChip(val text: String, val x: Int, val y: Int, val w: Int)

    val padX = minOf(8, (maxWidth - 1).coerceAtLeast(0) / 2)
    val titleRows: List<String>
    val rows = ArrayList<TooltipLine>()
    val chips = ArrayList<KeyChip>()
    val keysX: Int
    val keysY: Int
    val bodyY: Int
    val w: Int
    val h: Int
    val clip = ClipCache()

    init {
        val inner = (maxWidth - padX * 2).coerceAtLeast(0)
        titleRows = tip.title?.takeIf { it.isNotBlank() }?.let { Wrap.lines(it, inner, TITLE, ctx) } ?: emptyList()
        var titleW = 0
        for (row in titleRows) titleW = maxOf(titleW, ceil(ctx.textWidth(row, TITLE)).toInt())
        var keysW = 0
        var keyX = 0
        var keyY = 0
        for (key in tip.keys) {
            val labelW = ceil(ctx.textWidth(key, KEY)).toInt()
            val keyW = minOf(labelW + KEY_PAD * 2, inner)
            if (keyX > 0 && keyX + keyW > inner) {
                keyX = 0
                keyY += KEY_H + KEY_GAP
            }
            val label = if (labelW + KEY_PAD * 2 <= keyW) key else Wrap.ellipsize(key, keyW - KEY_PAD * 2, KEY, ctx)
            chips.add(KeyChip(label, keyX, keyY, keyW))
            keysW = maxOf(keysW, keyX + keyW)
            keyX += keyW + KEY_GAP
        }
        val hasKeys = chips.isNotEmpty()
        val titleH = titleRows.size * lineHeightOf(TITLE)
        val keysH = if (hasKeys) keyY + KEY_H else 0
        val inlineKeys = titleRows.size == 1 && hasKeys && keyY == 0 && titleW + KEYS_GAP + keysW <= inner
        var widest = if (inlineKeys) titleW + KEYS_GAP + keysW else maxOf(titleW, keysW)
        for (line in tip.lines) {
            for (row in Wrap.lines(line.text, inner, BODY, ctx)) {
                rows.add(if (row == line.text) line else TooltipLine(row, line.color))
                widest = maxOf(widest, ceil(ctx.textWidth(row, BODY)).toInt())
            }
        }
        w = minOf(widest, inner) + padX * 2
        keysX = if (inlineKeys) w - padX - keysW else padX
        keysY = when {
            inlineKeys -> (titleH - KEY_H) / 2
            titleH > 0 && hasKeys -> titleH + ROW_GAP
            else -> 0
        }
        val headerH = maxOf(titleH, keysY + keysH)
        bodyY = PAD_Y + headerH + if (headerH > 0 && rows.isNotEmpty()) ROW_GAP else 0
        h = bodyY + rows.size * lineHeightOf(BODY) + PAD_Y
    }

    companion object {
        val TITLE = TypeStyle(10.5f, 600, 0f, false, 14f)
        val BODY = Tokens.Type.SMALL
        val KEY = TypeStyle(9.5f, 600, 0f, false, 12f)
        const val MAX_W = 240
        const val PAD_Y = 5
        const val KEY_H = 14
        const val KEY_PAD = 5
        const val KEY_GAP = 3
        const val KEYS_GAP = 12
        const val ROW_GAP = 3
    }
}

internal fun tooltipWidth(screenW: Int): Int =
    minOf(TooltipLayout.MAX_W, (screenW - 2 * Anchoring.MARGIN).coerceAtLeast(0))

internal fun placeTooltip(ax: Int, ay: Int, aw: Int, ah: Int, w: Int, h: Int, screenW: Int, screenH: Int): Placed? {
    val margin = Anchoring.MARGIN
    val height = minOf(h, screenH - 2 * margin)
    if (w <= 0 || height <= 0) return null
    val at = Anchoring.place(Placement.ABOVE, ax, ay, aw, ah, w, height, screenW, screenH, gap = 6)
    // Keep an oversized tooltip on-screen even when neither side has room for it.
    val y = if (at.above) at.y - (height - at.h) else at.y
    return Placed(at.x, y.coerceIn(margin, screenH - height - margin), height, at.above)
}

/** Draws the panel and its visible rows; returns false when no part can be presented. */
internal fun drawTooltip(d: KitDraw, l: TooltipLayout, x: Int, y: Int, p: Float, h: Int = l.h): Boolean {
    val outer = d.scissor
    val clip = l.clip.clip(d, x, y, l.w, h, outer) ?: return false
    val alpha = d.alpha
    d.alpha = alpha * p
    val t = d.theme
    d.panel(x, y, x + l.w, y + h, Tokens.Radius.TOOLTIP, t.surfaceTooltip, t.borderTooltip)
    d.scissor = clip
    val top = y + TooltipLayout.PAD_Y
    val bottom = y + h - TooltipLayout.PAD_Y
    val textX = x + l.padX.toFloat()
    val titleH = lineHeightOf(TooltipLayout.TITLE)
    var cy = top
    for (i in l.titleRows.indices) {
        if (cy + titleH > bottom) break
        d.text(l.titleRows[i], textX, cy.toFloat(), TooltipLayout.TITLE, t.textStrong)
        cy += titleH
    }
    for (i in l.chips.indices) {
        val key = l.chips[i]
        val ky = top + l.keysY + key.y
        if (ky + TooltipLayout.KEY_H > bottom) break
        val kx = x + l.keysX + key.x
        d.panel(kx, ky, kx + key.w, ky + TooltipLayout.KEY_H, Tokens.Radius.KBD, t.surfaceKbd, t.borderControl)
        d.text(key.text, kx + TooltipLayout.KEY_PAD.toFloat(),
            ky + (TooltipLayout.KEY_H - lineHeightOf(TooltipLayout.KEY)) / 2f, TooltipLayout.KEY, t.textSecondary)
    }
    val body = if (l.titleRows.isNotEmpty()) t.textSecondary else t.textPrimary
    val lh = lineHeightOf(TooltipLayout.BODY)
    cy = y + l.bodyY
    val count = minOf(l.rows.size, (bottom - cy) / lh)
    for (i in 0 until count) {
        val row = l.rows[i]
        val text = if (i == count - 1 && count < l.rows.size) "…" else row.text
        d.text(text, textX, cy.toFloat(), TooltipLayout.BODY, row.color ?: body)
        cy += lh
    }
    d.scissor = outer
    d.alpha = alpha
    return true
}

/** A rich tooltip's panel drawn in place as a static specimen, without requiring hover or focus. */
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
        val l = TooltipLayout(tip, ctx, minOf(TooltipLayout.MAX_W, maxW))
        layout = l
        return size(l.w, minOf(l.h, maxH))
    }

    override fun drawSelf(d: KitDraw) {
        val l = layout ?: return
        drawTooltip(d, l, contentX, contentY, 1f, minOf(l.h, contentH))
    }
}

/** A rich tooltip's panel in place (a specimen of what [tooltip] shows on hover). */
public fun KitBuilder.tooltipPanel(tip: KitTooltip): TooltipPanel = add(TooltipPanel(tip))
