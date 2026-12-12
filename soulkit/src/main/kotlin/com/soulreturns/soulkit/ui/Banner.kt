package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle

/**
 * A banner strip (the mock's update banner `.upd`): a row on a gradient from [tint] to [tint2] with a tinted ring and a
 * soft light sweeping across it every few seconds (still when motion is reduced). Fill it with [banner]: icon, text,
 * action buttons, dismiss.
 */
public class Banner(
    /** The left color of the gradient and the ring, or 0 for the accent. */
    public val tint: Int,
    /** The right color of the gradient, or 0 for the theme's violet. */
    public val tint2: Int,
) : Flex(true, 12) {
    override val radius: Float get() = Tokens.Radius.TILE

    override fun dynamic(now: Long): Boolean = !Motion.reduced

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val a = if (tint == 0) t.accent else tint
        val b = if (tint2 == 0) t.tintViolet else tint2
        val x1 = x + w
        val y1 = y + h
        val r = radius
        // linear-gradient(90deg, rgba(a, .24), rgba(b, .16)) in vertical bands of the banner's own shape.
        val from = withAlpha(a, 0.24f)
        val to = withAlpha(b, 0.16f)
        for (i in 0 until BANDS) {
            val sx0 = x + w * i / BANDS
            val sx1 = x + w * (i + 1) / BANDS
            SoulPanel.slice(d.g, x, y, x1, y1, r, sx0, y, sx1, y1, d.color(Lerp.color(from, to, (i + 0.5f) / BANDS)), d.scissor)
        }
        d.panel(x, y, x1, y1, r, 0, withAlpha(a, 0.42f))
    }

    override fun drawOver(d: KitDraw) {
        if (Motion.reduced) return
        // The sweep: a 130 px light band from left of the strip to past its right edge in the first 55 % of 3.6 s.
        val p = Motion.loop(SWEEP_MS, d.now) / 0.55f
        if (p >= 1f) return
        val left = Lerp.float(-160f, w * 1.1f, Easings.EASE_IN_OUT.ease(p))
        val x1 = x + w
        val y1 = y + h
        val step = SWEEP_W / SWEEP_SLICES
        for (i in 0 until SWEEP_SLICES) {
            val s0 = x + (left + i * step).toInt()
            val s1 = x + (left + (i + 1) * step).toInt()
            if (s1 <= x || s0 >= x1) continue
            val mid = (i + 0.5f) / SWEEP_SLICES
            val strength = 1f - kotlin.math.abs(mid * 2f - 1f)
            SoulPanel.slice(d.g, x, y, x1, y1, radius, maxOf(s0, x), y, minOf(s1, x1), y1, d.color(WHITE, 0.13f * strength), d.scissor)
        }
    }

    private fun withAlpha(c: Int, a: Float): Int = ((a * 255f + 0.5f).toInt() shl 24) or (c and 0xFFFFFF)

    private companion object {
        const val BANDS = 10
        const val SWEEP_MS = 3600L
        const val SWEEP_W = 130f
        const val SWEEP_SLICES = 10
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}

private val BANNER_TITLE = TypeStyle(12.5f, 600, 0f, false, 15.5f)
private val BANNER_TEXT = TypeStyle(10.5f, 400, 0f, false, 13f)

/**
 * A banner (the mock's "update ready" strip): [icon], [title] and [text], then the [actions] block's buttons and, with
 * [onDismiss], a close button. [tint] and [tint2] color the gradient (0: accent and violet). 46 px high.
 */
public fun KitBuilder.banner(
    title: String,
    text: String? = null,
    icon: KitIcon? = null,
    tint: Int = 0,
    tint2: Int = 0,
    onDismiss: (() -> Unit)? = null,
    actions: KitBuilder.() -> Unit = {},
): Banner {
    val b = Banner(tint, tint2)
    b.label = title
    KitBuilder(b.kids).apply {
        if (icon != null) add(BannerIcon(icon, tint))
        column(gap = 1) {
            text(title, BANNER_TITLE, BANNER_STRONG)
            if (text != null) text(text, BANNER_TEXT, BANNER_DIM)
        }.grow().shrinks()
        row(gap = 8) { actions() }
        if (onDismiss != null) iconButton(icon("close"), "Dismiss", spin = true, onClick = onDismiss).sized(28, 28)
    }
    b.height = 46
    b.padding = Insets(14, 0, 9, 0)
    return add(b)
}

private const val BANNER_STRONG = Tokens.Text.STRONG
private const val BANNER_DIM = Tokens.Text.SECONDARY

/** The banner's icon in the light form of its tint. */
private class BannerIcon(private val ic: KitIcon, private val tint: Int) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(18, 18)

    override fun drawSelf(d: KitDraw) {
        val c = if (tint == 0) d.theme.accentLight else Lerp.color(tint, 0xFFFFFFFF.toInt(), 0.45f)
        d.icon(ic, x.toFloat(), y.toFloat(), 18f, c)
    }
}
