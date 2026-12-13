package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.motion.ColorTween
import com.soulreturns.soulkit.motion.CountUp
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Spring
import com.soulreturns.soulkit.motion.Stagger
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.NodeState
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.pad
import java.util.Locale

// region enter
fun KitBuilder.dashboard(cards: List<String>) {
    column(gap = 12) {
        text("Welcome back", Tokens.Type.PAGE_TITLE).enter(Enter.SLIDE)
        row(gap = 10) {
            // RISE staggers: each card starts 40 ms (Tokens.Motion.STAGGER) after the one before it.
            for (c in cards) surface(SurfaceStyle.TILE) { text(c) }.pad(12).key(c).enter(Enter.RISE)
        }
        text("Updated just now", Tokens.Type.SMALL).enter(Enter.FADE)
    }
}

/** An entrance of your own: 6 px up, 300 ms, after 100 ms, not staggered. */
val NUDGE: Enter = Enter(dy = 6f, durationMs = 300, delayMs = 100)
// endregion

// region tween
/** A bar that eases to its value: the tween lives in the retained state, so a rebuild with a new value slides. */
class BarState : NodeState() {
    val fill: Tween = Tween(0f)

    // While this is true the node draws every frame instead of replaying its last frame.
    override fun running(now: Long): Boolean = super.running(now) || fill.running(now)
}

class EasedBar(private val fraction: Float) : Node() {
    override fun newState(): NodeState = BarState()

    override fun accepts(state: NodeState): Boolean = state is BarState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(160, 6)

    override fun drawSelf(d: KitDraw) {
        val st = state as BarState
        if (st.fill.target != fraction) st.fill.to(fraction, Tokens.Motion.BAR, now = d.now)
        val f = st.fill.value(d.now)
        d.panel(x, y, x + w, y + h, Tokens.Radius.PILL, d.theme.surfaceControl)
        d.panel(x, y, x + Math.round(w * f), y + h, Tokens.Radius.PILL, d.theme.accent)
    }
}
// endregion

// region spring
class Follower {
    private val x = Spring(0f) // stiffness 170, damping 26: no visible overshoot

    /** Retargeting keeps the current speed, so a target that moves every frame still moves smoothly. */
    fun aim(target: Float, now: Long = Motion.now()) = x.to(target, now)

    fun position(now: Long = Motion.now()): Float = x.value(now)
}
// endregion

// region color
class Status {
    private val color = ColorTween(Tokens.State.OK)

    fun warn() = color.to(Tokens.State.WARN, Tokens.Motion.QUICK)

    fun now(): Int = color.value()
}
// endregion

// region countup
class CoinsCounter(coins: Long) {
    private val count = CountUp(coins, durationMs = Tokens.Motion.COUNT, delayMs = Tokens.Motion.COUNT_DELAY)

    fun shown(now: Long): String {
        return String.format(Locale.ROOT, "%,d", count.value(now))
    }

    fun opened(now: Long = Motion.now()) = count.start(now)
}
// endregion

// region stagger
val ROWS: Stagger = Stagger(stepMs = Tokens.Motion.STAGGER, baseDelayMs = Tokens.Motion.ENTER_DELAY)

fun startRow(t: Tween, index: Int, now: Long) {
    t.to(1f, Tokens.Motion.ENTER, Easings.STANDARD, delayMs = ROWS.delay(index), now = now)
}
// endregion

// region loops
fun pulseAlpha(now: Long): Float {
    // 0 at all times while the player reduces motion.
    return 0.4f + 0.6f * Motion.pingPong(Tokens.Motion.PULSE.toLong(), now)
}

fun spinnerAngle(now: Long): Float = 360f * Motion.loop(1000L, now)
// endregion

// region reduced
fun decorate(now: Long): Float {
    // Read it each time: the player can switch it at any moment.
    return if (Motion.reduced) 0f else Motion.loop(4000L, now)
}

fun reduceMotion(on: Boolean) {
    SoulKitSettings.update { it.copy(reduceMotion = on) }
}
// endregion
