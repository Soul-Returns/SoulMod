package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easing
import com.soulreturns.soulkit.motion.Easings

/** Space inside a node's edge, in logical px. */
public class Insets(
    /** Space on the left. */
    public val left: Int,
    /** Space at the top. */
    public val top: Int,
    /** Space on the right. */
    public val right: Int,
    /** Space at the bottom. */
    public val bottom: Int,
) {
    /** Left plus right. */
    public val horizontal: Int get() = left + right

    /** Top plus bottom. */
    public val vertical: Int get() = top + bottom

    /** Shared instances. */
    public companion object {
        /** No space. */
        public val NONE: Insets = Insets(0, 0, 0, 0)

        /** [all] px on every side. */
        public fun all(all: Int): Insets = Insets(all, all, all, all)

        /** [horizontal] px left and right, [vertical] px top and bottom. */
        public fun of(horizontal: Int, vertical: Int): Insets = Insets(horizontal, vertical, horizontal, vertical)
    }
}

/** Where a child sits across a row or column (or along both axes in a stack). */
public enum class Align { START, CENTER, END, STRETCH }

/** How a row or column spreads leftover space along its own axis. */
public enum class Justify { START, CENTER, END, SPACE_BETWEEN }

/**
 * One grid track (column or row): a fixed size in px, a share of the free space ([fr]), or the size of its tallest/widest
 * child ([auto]).
 */
public class Track private constructor(internal val px: Int, internal val fr: Float) {
    /** Kinds of tracks. */
    public companion object {
        /** A track of exactly [px] logical px. */
        public fun px(px: Int): Track = Track(px, 0f)

        /** A track taking [weight] shares of the space the fixed and auto tracks leave. */
        public fun fr(weight: Float = 1f): Track = Track(-1, weight)

        /** A track as large as its largest single-span child. */
        public val auto: Track = Track(-1, 0f)

        /** [count] tracks of one [fr] share each (CSS `repeat(n, 1fr)`). */
        public fun repeat(count: Int, track: Track = fr()): List<Track> = List(count) { track }
    }
}

/**
 * How a node enters when its screen opens (or the entrance is replayed): the mock's `rise`, `slide`, `fade` and `win-in`
 * keyframes. Nodes with [stagger] get increasing delays in build order (CSS `--i`).
 */
public class Enter(
    /** Start offset along x in px (slide: -10). */
    public val dx: Float = 0f,
    /** Start offset along y in px (rise: 14). */
    public val dy: Float = 0f,
    /** Start scale (rise: .98, window: .965). */
    public val scale: Float = 1f,
    /** Duration in ms. */
    public val durationMs: Int,
    /** Delay before the first staggered node (or of this node alone) in ms. */
    public val delayMs: Int = 0,
    /** Whether this node takes the next stagger index (adds `index * Tokens.Motion.STAGGER` to the delay). */
    public val stagger: Boolean = false,
    /** The easing of the progress (scale and offsets follow it; opacity is clamped to 1). */
    public val easing: Easing = Easings.STANDARD,
    /** Whether the node fades in with the progress; a node that animates something else by it (a bar growing) sets false. */
    public val fade: Boolean = true,
) {
    /** The mock's entrances. */
    public companion object {
        /** Tiles: rise 14 px from scale .98, 500 ms, 140 ms + 40 ms per index. */
        public val RISE: Enter = Enter(dy = 14f, scale = 0.98f, durationMs = 500, delayMs = 140, stagger = true)

        /** The greeting: slide in from 10 px left, 500 ms after 80 ms. */
        public val SLIDE: Enter = Enter(dx = -10f, durationMs = 500, delayMs = 80)

        /** The footer: fade in for 600 ms after 600 ms. */
        public val FADE: Enter = Enter(durationMs = 600, delayMs = 600)

        /** A window: fade, 2.5 % lower and scale .965, 450 ms. */
        public val WINDOW: Enter = Enter(dy = 14f, scale = 0.965f, durationMs = 450)

        /** A badge: pops from nothing past 1.25 back to 1, 500 ms after 700 ms. */
        public val POP: Enter = Enter(scale = 0f, durationMs = 500, delayMs = 700, easing = Easings.POP)
    }
}

/**
 * An interaction state a node shows without input ([Node.forced], set with [force]): what a gallery's states row, a
 * screenshot or a test needs to hold still. A forced node takes no hover, presses or focus of its own.
 */
public class Forced(
    /** Shows hovered. */
    public val hover: Boolean = false,
    /** Shows pressed. */
    public val press: Boolean = false,
    /** Shows keyboard focus with its ring. */
    public val focus: Boolean = false,
    /** Where the pointer is taken to be, as a fraction of the node's width, for parts lit by the pointer. */
    public val pointerX: Float = 0.72f,
    /** Where the pointer is taken to be, as a fraction of the node's height. */
    public val pointerY: Float = 0.3f,
)

/** Two non-negative ints packed in a long (width high, height low): measuring returns sizes without allocating. */
internal object Size {
    fun of(w: Int, h: Int): Long = (w.toLong() shl 32) or (h.toLong() and 0xFFFFFFFFL)

    fun w(size: Long): Int = (size ushr 32).toInt()

    fun h(size: Long): Int = size.toInt()
}

/** "As large as its content" for [Node.width] and [Node.height]. */
public const val AUTO: Int = -1

/** No upper limit for [Node.maxWidth] and [Node.maxHeight]. */
public const val UNBOUNDED: Int = Int.MAX_VALUE / 4
