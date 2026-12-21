package com.soulreturns.features.scoreboard.gui

import com.soulreturns.config.cfg
import com.soulreturns.features.scoreboard.BuiltLine
import com.soulreturns.features.scoreboard.LegacyText
import com.soulreturns.features.scoreboard.ScoreboardHud
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Wrap
import kotlin.math.ceil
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

internal class GripNode(private val color: Int) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(10, 12)

    override fun drawSelf(d: KitDraw) {
        for (gy in 0..2) for (gx in 0..1) {
            val dx = x + 2 + gx * 4
            val dy = y + 1 + gy * 4
            d.panel(dx, dy, dx + 2, dy + 2, 1f, color)
        }
    }
}

/** A preset is read-only. Only the live, editable HUD maps a clicked line back to its entry. */
internal class PreviewNode(
    private val screen: ScoreboardSetupScreen,
    private val preset: ScoreboardPreview.Result? = null,
) : Node() {
    private val clickable: Boolean get() = preset == null && screen.editable(cfg.scoreboard) && !cfg.scoreboard.look.hypixelLinesOnly
    private var lines: List<BuiltLine> = emptyList()
    private var place: String? = null
    private var title = ""
    private var titleWidth = 0
    private var bx = 0f
    private var by = 0f
    private var zoom = 1f
    private var boxW = 0
    private var pressX = 0f
    private var pressY = 0f

    init {
        onClick = {
            lineAt(pressX, pressY)?.let {
                screen.select(it)
                screen.tree.requestFocus("line:$it", visible = false)
            }
        }
        label = "Scoreboard preview"
    }

    override val radius: Float get() = Tokens.Radius.TILE

    override val focusable: Boolean get() = false

    override val pressable: Boolean get() = clickable && enabled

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
        if (!clickable) return null
        val look = cfg.scoreboard.look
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
        val r = preset ?: screen.preview()
        val look = cfg.scoreboard.look
        lines = r.lines
        if (h <= 56 || w <= 42) return
        if (place != r.label || titleWidth != w) {
            place = r.label
            titleWidth = w
            title = Wrap.ellipsize("Preview · ${r.label}", w - 42, LABEL, d.tree.metrics)
        }
        d.icon(ScoreboardSetupScreen.activityIcon(screen.tab.peek()), x + 12f, y + 10f, 12f, t.textDim)
        d.text(title, x + 30f, y + 9f, LABEL, t.textSecondary)
        if (lines.isEmpty()) {
            val empty = "No visible lines here"
            d.text(empty, x + (w - d.textWidth(empty, LABEL)) / 2f, y + h / 2f, LABEL, t.textSecondary)
            return
        }
        val (hw, hh) = ScoreboardHud.measure(lines, look)
        boxW = hw
        zoom = minOf((h - 56f) / hh, (w - 24f) / hw, 1.4f)
        bx = x + (w - hw * zoom) / 2f
        by = y + (h - hh * zoom) / 2f
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(bx, by)
        pose.scale(zoom, zoom)
        ScoreboardHud.draw(d.g, lines, look)
        pose.popMatrix()

        if (clickable) {
            val hint = "Click a line to edit it"
            d.text(hint, x + (w - d.textWidth(hint, LABEL)) / 2f, y + h - 22f, LABEL, t.textSecondary)
            val hover = if (state.hovered) lineAt(d.pointerX, d.pointerY) else null
            val sel = screen.sel.peek()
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
    }

    private companion object {
        val LABEL = Tokens.Type.DETAIL
        const val PREVIEW_LIGHT = 0xFF6E96D2.toInt()
    }
}
