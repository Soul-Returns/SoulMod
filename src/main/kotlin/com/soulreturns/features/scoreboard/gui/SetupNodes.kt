package com.soulreturns.features.scoreboard.gui

import com.soulreturns.config.ScoreboardLook
import com.soulreturns.features.scoreboard.BuiltLine
import com.soulreturns.features.scoreboard.LegacyText
import com.soulreturns.features.scoreboard.ScoreboardHud
import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Wrap
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** One line of scoreboard text (legacy codes, `§#rrggbb`, `§z` chroma) at [style]'s size, cut with an ellipsis to its box. */
internal class LegacyTextNode(
    private val text: String,
    private val style: TypeStyle,
    private val color: Int = Tokens.Text.BODY,
    private val shadow: Boolean = true,
) : Node() {
    init {
        shrink = true
        label = LegacyText.strip(text)
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(LegacyDraw.width(text, style.size), ceil(style.lineHeight).toInt())

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun dynamic(now: Long): Boolean = LegacyText.CHROMA in text

    override fun drawSelf(d: KitDraw) {
        LegacyDraw.draw(d.g, text, contentX, contentY + contentH / 2, style.size, color, d.scissor, (d.alpha * 255f).roundToInt(), contentW, shadow)
    }
}

/** A text that takes the room it is given (never asking for any) and sits at its right edge, cut with an ellipsis. */
internal class EndText(private val text: String, private val style: TypeStyle, private val color: Int) : Node() {
    private var shown = text

    init {
        label = text
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(0, ceil(style.lineHeight).toInt())

    override fun layoutContent(ctx: LayoutContext) {
        shown = Wrap.ellipsize(text, contentW, style, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        val w = d.textWidth(shown, style)
        d.text(shown, contentX + contentW - w, contentY.toFloat(), style, color)
    }
}

/** The drag handle of a list row: a 2×3 dot grip, or [pin] for the rows that cannot move (Header, Footer). */
internal class GripNode(private val color: Int, private val pin: KitIcon? = null) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(10, 12)

    override fun drawSelf(d: KitDraw) {
        val p = pin
        if (p != null) {
            d.icon(p, x - 1f, y + 0f, 12f, color)
            return
        }
        for (gy in 0..2) for (gx in 0..1) {
            val dx = x + 2 + gx * 4
            val dy = y + 1 + gy * 4
            d.panel(dx, dy, dx + 2, dy + 2, 1f, color)
        }
    }
}

/** A hairline across the row: the list's gap rows. */
internal class Divider : Node() {
    init {
        grow = 1f
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(0, 1)

    override fun drawSelf(d: KitDraw) {
        d.panel(x, y, x + w, y + 1, 0f, 0x14FFFFFF)
    }
}

/** A preset card's mini preview: the preset's lines on a dark panel, as many as fit, then how many more. */
internal class PresetMini(private val lines: List<String>) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(120, 86)

    override fun dynamic(now: Long): Boolean = lines.any { LegacyText.CHROMA in it }

    override fun drawSelf(d: KitDraw) {
        d.panel(x, y, x + w, y + h, 6f, 0x8C000000.toInt())
        val fit = ((h - PAD * 2) / LINE).coerceAtLeast(1)
        val shown = if (lines.size <= fit) lines else lines.take(fit - 1) + "§8… ${lines.size - fit + 1} more"
        val alpha = (d.alpha * 255f).roundToInt()
        for ((i, l) in shown.withIndex()) {
            if (l.isBlank()) continue
            val cy = y + PAD + i * LINE + LINE / 2
            LegacyDraw.draw(d.g, l, x + 7, cy, SIZE, Tokens.Text.STRONG, d.scissor, alpha, w - 14)
        }
    }

    private companion object {
        const val PAD = 5
        const val LINE = 10
        val SIZE = TypeStyle(9f, 400, 0f, false, 10f).size
    }
}

/**
 * The live preview: the scoreboard drawn by [ScoreboardHud] itself, zoomed to fit, over a soft panel with where it
 * stands in and the zoom. With [Host.clickable], hovering outlines a line and a click selects its entry (again: none).
 */
internal class PreviewNode(private val host: Host) : Node() {
    /** What the preview shows, read every frame. */
    interface Host {
        val result: ScoreboardPreview.Result
        val look: ScoreboardLook
        val placeIcon: KitIcon
        val selected: Int
        val clickable: Boolean
        val hint: String

        fun pick(entry: Int)
    }

    private var lines: List<BuiltLine> = emptyList()
    private var bx = 0f
    private var by = 0f
    private var zoom = 1f
    private var boxW = 0
    private var pressX = 0f
    private var pressY = 0f

    init {
        onClick = { lineAt(pressX, pressY)?.let { host.pick(it) } }
        label = "Scoreboard preview"
    }

    override val radius: Float get() = Tokens.Radius.TILE

    override val focusable: Boolean get() = false

    override val pressable: Boolean get() = host.clickable && enabled

    override val hoverable: Boolean get() = true

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(160, 200)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 160

    override fun dynamic(now: Long): Boolean = true

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        pressX = px
        pressY = py
        return false
    }

    /** The entry of the line under ([px], [py]), or null. */
    private fun lineAt(px: Float, py: Float): Int? {
        if (!host.clickable) return null
        val look = host.look
        val pad = look.padding.coerceIn(0, 20)
        if (px < bx + pad * zoom || px > bx + (boxW - pad) * zoom) return null
        for ((i, l) in lines.withIndex()) {
            if (l.entry < 0) continue
            val top = by + ScoreboardHud.rowTop(i, look) * zoom
            if (py >= top && py < top + ScoreboardHud.rowHeight() * zoom) return l.entry
        }
        return null
    }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        d.surface(x, y, x + w, y + h, radius, 0x40000000, 0x0FFFFFFF, tint = PREVIEW_LIGHT, light = 0.6f, lightX = w / 2f, lightY = 0f)
        val r = host.result
        val look = host.look
        lines = r.lines
        val (hw, hh) = ScoreboardHud.measure(lines, look)
        boxW = hw
        val fit = minOf((h - 56f) / hh, (w - 24f) / hw)
        zoom = (floor(fit * 20f) / 20f).coerceIn(0.5f, 1.4f)
        bx = x + (w - hw * zoom) / 2f
        by = y + (h - hh * zoom) / 2f
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(bx, by)
        pose.scale(zoom, zoom)
        ScoreboardHud.draw(d.g, lines, look)
        pose.popMatrix()

        if (host.clickable) {
            val hover = if (state.hovered) lineAt(d.pointerX, d.pointerY) else null
            val sel = host.selected
            val pad = look.padding.coerceIn(0, 20)
            val lx0 = (bx + pad * zoom).roundToInt() - 2
            val lx1 = (bx + (hw - pad) * zoom).roundToInt() + 2
            for ((i, l) in lines.withIndex()) {
                if (l.entry < 0 || l.entry != sel && l.entry != hover) continue
                val ry0 = (by + ScoreboardHud.rowTop(i, look) * zoom).roundToInt()
                val ry1 = (by + (ScoreboardHud.rowTop(i, look) + ScoreboardHud.rowHeight()) * zoom).roundToInt()
                if (l.entry == sel) d.panel(lx0, ry0, lx1, ry1, 3f, d.color(t.accent, 0.22f), t.accent)
                else d.panel(lx0, ry0, lx1, ry1, 3f, d.color(t.accent, 0.1f), d.color(t.accent, 0.7f))
            }
        }

        val top = y + 9f
        d.icon(host.placeIcon, x + 12f, top + 1f, 12f, Tokens.Text.DIM)
        d.text("Preview · ${r.label}", x + 30f, top, LABEL, Tokens.Text.DIM)
        val z = String.format(Locale.ROOT, "%d%%", (zoom * 100).roundToInt())
        d.text(z, x + w - 12f - d.textWidth(z, LABEL), top, LABEL, Tokens.Text.DIM)
        val hint = host.hint
        d.text(hint, x + (w - d.textWidth(hint, LABEL)) / 2f, y + h - 22f, LABEL, Tokens.Text.SECONDARY)
    }

    private companion object {
        val LABEL = Tokens.Type.DETAIL
        const val PREVIEW_LIGHT = 0xFF6E96D2.toInt()
    }
}
