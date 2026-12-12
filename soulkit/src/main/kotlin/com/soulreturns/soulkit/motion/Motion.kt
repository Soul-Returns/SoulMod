package com.soulreturns.soulkit.motion

import com.soulreturns.soulkit.settings.SoulKitSettings

/**
 * The clock and the global switches of SoulKit's animations.
 *
 * Every animation in this package is a pure function of its stored start state and a timestamp in [now]'s milliseconds, so the
 * frame rate never changes a curve. When [reduced] is on, animations jump to their end value (`to` snaps, [loop] and
 * [pingPong] stay at 0, [CountUp] shows its target).
 */
public object Motion {
    private const val NANOS_PER_MS = 1_000_000L

    private val system: () -> Long = { scaled(System.nanoTime() / NANOS_PER_MS) }
    private var override: (() -> Long)? = null

    /** Replaces the clock in tests; [resetClock] restores the system one. */
    internal var clock: () -> Long
        get() = override ?: system
        set(value) {
            override = value
        }

    internal fun resetClock() {
        override = null
    }

    private var scale = 1f
    private var anchorSystem = 0L
    private var anchorNow = 0L

    /**
     * Slows every SoulKit animation down by this factor (1 = real time, 10 = ten times slower), for looking at motion
     * frame by frame or taking stills of an entrance (`/soulkit slowmo <factor>`). The clock stays continuous when it
     * changes, so nothing jumps. Not saved; a restart is back at 1.
     */
    public var timeScale: Float
        get() = scale
        set(value) {
            val v = value.coerceIn(1f, 100f)
            val sys = System.nanoTime() / NANOS_PER_MS
            anchorNow = scaled(sys)
            anchorSystem = sys
            scale = v
        }

    private fun scaled(sys: Long): Long = if (scale == 1f && anchorSystem == 0L) sys else anchorNow + ((sys - anchorSystem) / scale).toLong()

    /** A monotonic timestamp in milliseconds (no relation to the wall clock). */
    public fun now(): Long {
        val c = override
        return if (c == null) scaled(System.nanoTime() / NANOS_PER_MS) else c()
    }

    /** The player's reduce-motion setting. Read on every call, never cached: the player can flip it at any moment. */
    public val reduced: Boolean
        get() = SoulKitSettings.current.reduceMotion

    /** A repeating phase: 0 up to (never quite) 1 every [periodMs] (a sawtooth, like a CSS `linear infinite` animation). 0 when [reduced]. */
    public fun loop(periodMs: Long, now: Long = now()): Float {
        if (periodMs <= 0L || reduced) return 0f
        return (Math.floorMod(now, periodMs).toDouble() / periodMs).toFloat()
    }

    /**
     * A phase that goes 0 to 1 and back to 0, eased with CSS `ease-in-out` each way (a CSS `ease-in-out infinite alternate`
     * animation). [periodMs] is one way, the CSS `animation-duration`: the whole there-and-back takes twice as long. 0 when [reduced].
     */
    public fun pingPong(periodMs: Long, now: Long = now()): Float {
        val p = loop(periodMs, now)
        return Easings.EASE_IN_OUT.ease(if (p < 0.5f) p * 2f else (1f - p) * 2f)
    }
}
