package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens

/** A tinted strip for persistent status and recovery actions. Fill it with [banner]. */
public class Banner(
    /** The left color of the gradient and the ring, or 0 for the accent. */
    public val tint: Int,
    /** The right color of the gradient, or 0 to fade the same tint. */
    public val tint2: Int,
) : Flex(false) {
    override val radius: Float get() = Tokens.Radius.TILE

    override fun drawSelf(d: KitDraw) {
        val a = if (tint == 0) d.theme.accent else tint
        val b = if (tint2 == 0) a else tint2
        val from = d.color(a, 0.14f)
        val to = d.color(b, 0.04f)
        val x1 = x + w
        val y1 = y + h
        for (i in 0 until BANDS) {
            val sx0 = x + w * i / BANDS
            val sx1 = x + w * (i + 1) / BANDS
            SoulPanel.slice(d.g, x, y, x1, y1, radius, sx0, y, sx1, y1, Lerp.color(from, to, (i + 0.5f) / BANDS), d.scissor)
        }
        d.panel(x, y, x1, y1, radius, 0, wash(a, 0.32f))
    }

    private companion object {
        const val BANDS = 10
    }
}

/** A wrapping status message. [actions] and optional dismissal flow below the copy in a narrow banner. */
public fun KitBuilder.banner(
    title: String,
    text: String? = null,
    icon: KitIcon? = null,
    tint: Int = 0,
    tint2: Int = 0,
    onDismiss: (() -> Unit)? = null,
    actions: KitBuilder.() -> Unit = {},
): Banner = add(Banner(tint, tint2)) {
    add(BannerContent(title, text, icon, tint, onDismiss, actions))
}.pad(12, 10, 12, 10).label(if (text == null) title else "$title. $text")

private class BannerContent(
    title: String,
    detail: String?,
    icon: KitIcon?,
    tint: Int,
    onDismiss: (() -> Unit)?,
    actions: KitBuilder.() -> Unit,
) : Container() {
    private val mark = icon?.let { StatusMark(it, tint, 30) }
    private val copy: Flex
    private val controls: FlowRow
    private var below = false
    private var indent = 0

    init {
        val b = KitBuilder(kids)
        if (mark != null) b.add(mark)
        copy = b.column(gap = 2) {
            text(title, Tokens.Type.TOOL_TITLE, wrap = true).breakAnywhere = true
            if (detail != null) text(detail, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true).breakAnywhere = true
        }
        controls = b.flow(gap = 4) {
            actions()
            if (onDismiss != null) iconButton(icon("close"), "Dismiss $title", onClick = onDismiss).sized(28, 28)
        }
        for (child in controls.children) if (child is Button) child.wrap = true
    }

    private val lead: Int get() = if (mark == null) 0 else mark.mw + GAP
    private val hasControls: Boolean get() = controls.children.isNotEmpty()
    private val trailing: Int get() = if (below || !hasControls) 0 else controls.mw + GAP

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        mark?.measure(maxW, maxH, ctx)
        val room = (maxW - lead).coerceAtLeast(0)
        controls.measure(UNBOUNDED, maxH, ctx)
        below = hasControls && (maxW <= 380 - 24 || room - controls.mw - GAP < 150)
        if (below) {
            indent = if (controls.children.any { it.mw > room }) 0 else lead
            controls.measure(maxW - indent, maxH, ctx)
        }
        copy.measure((room - trailing).coerceAtLeast(0), maxH, ctx)
        val rowH = maxOf(mark?.mh ?: 0, copy.mh)
        val height = if (below) rowH + 6 + controls.mh else maxOf(rowH, controls.mh)
        val natural = maxOf(lead + copy.mw + trailing, if (below) indent + controls.mw else 0)
        return size(if (maxW == UNBOUNDED) natural else maxW, height)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = maxOf(lead + copy.minContent, controls.minContent)

    override fun layoutContent(ctx: LayoutContext) {
        val rowH = if (below) maxOf(mark?.mh ?: 0, copy.mh) else contentH
        if (mark != null) mark.place(contentX, contentY + if (below) 0 else (rowH - mark.mh) / 2, mark.mw, mark.mh, ctx)
        copy.place(contentX + lead, contentY + if (below) 0 else (rowH - copy.mh) / 2, (contentW - lead - trailing).coerceAtLeast(0), copy.mh, ctx)
        val ax = if (below) indent else contentW - controls.mw
        val ay = if (below) rowH + 6 else (contentH - controls.mh) / 2
        controls.place(contentX + ax, contentY + ay, controls.mw, controls.mh, ctx)
    }

    private companion object {
        const val GAP = 10
    }
}

internal class StatusMark(private val icon: KitIcon, private val tint: Int, private val side: Int) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(side, side)

    override fun drawSelf(d: KitDraw) {
        drawStatusMark(d, x, y, side, icon, tint)
    }
}

internal fun drawStatusMark(d: KitDraw, x: Int, y: Int, side: Int, icon: KitIcon, tint: Int) {
    val color = if (tint == 0) d.theme.accentLight else tint
    d.panel(x, y, x + side, y + side, Tokens.Radius.CONTROL, wash(color, 0.13f), wash(color, 0.26f))
    d.icon(icon, x + side * 0.25f, y + side * 0.25f, side * 0.5f, color)
}

private fun wash(color: Int, amount: Float): Int = ((amount * 255f + 0.5f).toInt() shl 24) or (color and 0xFFFFFF)
