package com.soulreturns.features.slayer

/**
 * Which wolf of a Tier V Sven (Packmaster Soul) fight to hit, from what the client sees of the boss and its four
 * Alpha Chiefs (research: recording `2026-12-12_12-29-31_sven-t5`, 10 kills, every possession):
 *
 * - Possessing, the boss wolf turns invisible and its (still tracked) entity sits on the possessed chief, 0.0-0.4
 *   blocks, moving with it. The pick is made when the boss turns invisible and kept: with a Gyrokinetic Wand all
 *   chiefs pile up within 0.3 blocks of each other, where "nearest now" would flip between them.
 * - Flying to a chief (no gravity, visible) the boss first hovers while the chiefs are hidden and reshuffled, then
 *   glides straight at the chief it will possess (~0.75 s before the possession in 10/10 first-phase possessions).
 *   That chief is marked as soon as the glide points at it: of the chiefs within [AIM] of the boss's heading, the
 *   nearest (two can lie on one line). From 66% the boss moves invisibly instead, and the possession pick is instant.
 * - Otherwise the visible boss is the target (before the first possession, while vulnerable, below 33%).
 */
class PackmasterModel {
    class Wolf(val id: Int, val x: Double, val y: Double, val z: Double, val stunned: Boolean, val hidden: Boolean = false)

    var possessed: Int? = null
        private set

    /** The boss's last positions while flying, one per tick (x, z), oldest first. */
    private val flight = ArrayDeque<DoubleArray>()

    /** The id to mark, or null; [boss] is the Packmaster Soul, [chiefs] its Alpha Chiefs. Call once per tick. */
    fun update(boss: Wolf, invisible: Boolean, noGravity: Boolean, chiefs: List<Wolf>): Int? {
        if (!invisible) {
            possessed = null
            if (!noGravity) {
                flight.clear()
                return boss.id
            }
            return heading(boss, chiefs)
        }
        flight.clear()
        val current = chiefs.firstOrNull { it.id == possessed && !it.stunned }
        val nearest = chiefs.filter { !it.stunned }.minByOrNull { distance(boss, it) }
        possessed = when {
            nearest == null -> null
            current == null -> nearest.id.takeIf { distance(boss, nearest) <= SNAP }
            // The boss left the locked chief and sits on another one: it moved on.
            distance(boss, current) > LEFT && distance(boss, nearest) <= SNAP -> nearest.id
            else -> current.id
        }
        return possessed
    }

    fun reset() {
        possessed = null
        flight.clear()
    }

    /** The chief the flying boss glides at, or null while it hovers or the chiefs are hidden. */
    private fun heading(boss: Wolf, chiefs: List<Wolf>): Int? {
        flight.addLast(doubleArrayOf(boss.x, boss.z))
        while (flight.size > HEADING_TICKS) flight.removeFirst()
        if (flight.size < 2 || chiefs.any { it.hidden }) return null
        val from = flight.first()
        val vx = boss.x - from[0]
        val vz = boss.z - from[1]
        val speed = Math.hypot(vx, vz)
        if (speed < MIN_GLIDE) return null
        return chiefs.filter { !it.stunned }
            .mapNotNull { c ->
                val dx = c.x - boss.x
                val dz = c.z - boss.z
                val d = Math.hypot(dx, dz)
                if (d < 0.01 || (vx * dx + vz * dz) / (speed * d) < AIM) null else c to d
            }
            .minByOrNull { it.second }?.first?.id
    }

    companion object {
        /**
         * Whether the boss has split from the chief it possessed: it sits 0.2-1.3 blocks from it for 0.3-1.3 s after
         * the possession (recording `2026-12-14_03-17-42_sven-t5-predict`, 14/14), then is hit or walks away.
         */
        fun split(boss: Wolf, chief: Wolf): Boolean = distance(boss, chief) > SPLIT

        private fun distance(a: Wolf, b: Wolf): Double {
            val dx = a.x - b.x
            val dy = a.y - b.y
            val dz = a.z - b.z
            return Math.sqrt(dx * dx + dy * dy + dz * dz)
        }

        /** Farther apart than this the boss has left its chief (it hovered up to 1.39 before moving off). */
        const val SPLIT = 2.0

        /** Within this the invisible boss is on a chief (measured 0.0-0.4, a hop up to 0.9). */
        const val SNAP = 1.0
        const val LEFT = 2.0

        /** The glide heading is the boss's movement over this many ticks (300 ms)... */
        const val HEADING_TICKS = 6

        /** ...and counts as a glide from this many blocks; hovering it barely moves. */
        const val MIN_GLIDE = 0.3

        /** Cosine between heading and the direction to a chief to count as aimed at it. */
        const val AIM = 0.9
    }
}
