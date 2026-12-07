package com.soulreturns.features.dungeons.boss

/**
 * F3/M3: when to cast the Fire Freeze Staff so its freeze lands one tick after the Professor's barrier falls.
 *
 * Measured on the server clock at netty arrival (three M3 runs, 2026-12-07): the barrier column around the Professor
 * turns to air 161, 161 and 157 ticks after `Oh? You found my Guardians' one weakness?` (both the line and the fall
 * sit on one 4-tick grid with the Professor's spawn; nothing the client sees predicts which), and a cast freezes
 * [FREEZE] ticks after its first charge sound (102 in all three), which arrives one round trip after the click. Every
 * arrival shares the same downlink, so the click goes at line + [BARRIER] + 1 − [FREEZE] − round trip. [BARRIER] is
 * the latest fall seen, so the freeze never lands before the barrier (at worst 4 ticks after it).
 */
class FireFreezeTiming {
    companion object {
        const val LINE = "[BOSS] The Professor: Oh? You found my Guardians' one weakness?"
        const val BARRIER = 161.0
        const val FREEZE = 102.0
        /** How long `NOW` stays after the cast tick. */
        const val NOW_TICKS = 10.0
        /** How long the landing result stays. */
        const val RESULT_TICKS = 60.0
        /** A freeze counts for this fight only when it lands at most this far from the barrier. */
        private const val LANDING_RANGE = 120.0
    }

    /** Ticks to the click (≤ 0: click now), or where the own freeze landed: ticks after the barrier fell. */
    class View(val left: Double?, val landed: Double?)

    var line: Double? = null
        private set
    private var landed: Double? = null
    private var landedAt: Double? = null

    fun onLine(tick: Double) {
        line = tick
        landed = null
        landedAt = null
    }

    /** The player's own freeze landed at [tick]. */
    fun onFreeze(tick: Double) {
        val l = line ?: return
        val after = tick - (l + BARRIER)
        if (after < -LANDING_RANGE || after > LANDING_RANGE) return
        landed = after
        landedAt = tick
    }

    fun reset() {
        line = null
        landed = null
        landedAt = null
    }

    /** The tick to click at for a round trip of [rttTicks]. */
    fun castAt(rttTicks: Double): Double? = line?.let { it + BARRIER + 1 - FREEZE - rttTicks }

    /** What to show at [now], or null. */
    fun view(now: Double, rttTicks: Double): View? {
        val at = landedAt
        if (at != null) return if (now - at <= RESULT_TICKS) View(null, landed) else null
        val left = (castAt(rttTicks) ?: return null) - now
        return if (left >= -NOW_TICKS) View(left, null) else null
    }
}
