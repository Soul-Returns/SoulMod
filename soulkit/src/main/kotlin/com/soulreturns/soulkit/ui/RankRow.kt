package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.world.item.component.ResolvableProfile

/**
 * One leaderboard row (the dashboard mock's `.br`): rank, an optional face, the name and a counting total, with a bar of
 * [fraction] of the row's width growing in behind them as the row's entrance runs.
 */
internal class RankRow(
    index: Int,
    rank: Int,
    profile: ResolvableProfile?,
    name: String,
    total: Long,
    private val fraction: Float,
    private val highlight: Boolean,
    private val tint: Int,
    format: (Long) -> String,
) : Flex(true, 7) {
    init {
        height = HEIGHT
        padding = Insets.of(6, 0)
        enter = Enter(durationMs = GROW_MS, delayMs = delayOf(index), fade = false)
        label = "$rank, $name, ${format(total)}"
        KitBuilder(kids).apply {
            text(rank.toString(), TEXT, RANK).limits(minW = 9)
            if (profile != null) face(profile, 16)
            text(name, TEXT, if (highlight) Tokens.Text.STRONG else Tokens.Text.SECONDARY).grow().shrinks()
            countNumber(total, BOLD, VALUE, format = format)
        }
    }

    override fun drawSelf(d: KitDraw) {
        val bw = barWidth(w, fraction, state.enter.value(d.now))
        if (bw <= 0) return
        if (highlight) {
            d.panel(x, y + 2, x + bw, y + h - 2, BAR_RADIUS, d.color(tint, 0.2f), d.color(tint, 0.35f))
        } else {
            d.panel(x, y + 2, x + bw, y + h - 2, BAR_RADIUS, d.color(tint, 0.09f))
        }
    }

    internal companion object {
        const val HEIGHT = 24
        const val GROW_MS = 800
        const val DELAY_MS = 520
        const val STEP_MS = 90
        const val BAR_RADIUS = 6f
        val RANK = 0xFF8A8D95.toInt()
        val VALUE = 0xFFDDDDDD.toInt()
        val TEXT = TypeStyle(11f, 400, 0f, false, 14f)
        val BOLD = TypeStyle(11f, 600, 0f, false, 14f)

        /** When the row at [index] starts growing its bar, ms after the screen opened. */
        fun delayOf(index: Int): Int = DELAY_MS + index.coerceAtLeast(0) * STEP_MS

        /** The bar's width in px in a row [w] px wide: [fraction] of it, times the entrance [progress]; both clamp to 0..1. */
        fun barWidth(w: Int, fraction: Float, progress: Float): Int =
            (w * fraction.coerceIn(0f, 1f) * progress.coerceIn(0f, 1f)).toInt()
    }
}

/**
 * A leaderboard row 24 px tall: [rank], [profile]'s face (none when null), [name] (ellipsized) and [total] counting up in
 * [format]. Behind them a bar [fraction] (0..1) of the row's width in [tint] grows in as an entrance, 800 ms after
 * 520 ms + [index] × 90 ms (index = the row's place in its list, for the stagger; it is not shown). [highlight] (the
 * player's own row) draws a brighter bar with a ring and the name in strong text. Not clickable; wrap it for that. Reduce
 * motion shows the bar at full width at once. Narrated as "rank, name, total".
 */
public fun KitBuilder.rankRow(
    index: Int,
    rank: Int,
    profile: ResolvableProfile?,
    name: String,
    total: Long,
    fraction: Float,
    highlight: Boolean = false,
    tint: Int = Tokens.Tint.AMBER,
    format: (Long) -> String = KitNumbers::compact,
): Node = add(RankRow(index, rank, profile, name, total, fraction, highlight, tint, format))
