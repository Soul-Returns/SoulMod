package com.soulreturns.soulkit.motion

/** Delays for a row of items that animate one after another: item `i` starts `baseDelayMs + i * stepMs` after the trigger. */
public class Stagger(
    /** The gap between neighbouring items, in milliseconds. */
    public val stepMs: Int,
    /** The delay of item 0. */
    public val baseDelayMs: Int = 0,
) {
    /** The delay of the item at [index] (negative indices count as 0). */
    public fun delay(index: Int): Int = baseDelayMs + stepMs * maxOf(index, 0)
}
