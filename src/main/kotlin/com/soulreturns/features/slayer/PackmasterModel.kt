package com.soulreturns.features.slayer

/**
 * Which wolf of a Tier V Sven (Packmaster Soul) fight to hit, from what the client sees of the boss and its four
 * Alpha Chiefs (research: recording `2026-12-12_12-29-31_sven-t5`, 10 kills, every possession):
 *
 * - Possessing, the boss wolf turns invisible and its (still tracked) entity sits on the possessed chief, 0.0-0.4
 *   blocks, moving with it. The pick is made when the boss turns invisible and kept: with a Gyrokinetic Wand all
 *   chiefs pile up within 0.3 blocks of each other, where "nearest now" would flip between them.
 * - Flying between chiefs (no gravity, visible) the boss hovers while the chiefs reshuffle: nothing to hit.
 * - Otherwise the visible boss is the target (before the first possession, while vulnerable, below 33%).
 */
class PackmasterModel {
    class Wolf(val id: Int, val x: Double, val y: Double, val z: Double, val stunned: Boolean)

    var possessed: Int? = null
        private set

    /** The id to mark, or null; [boss] is the Packmaster Soul, [chiefs] its Alpha Chiefs. */
    fun update(boss: Wolf, invisible: Boolean, noGravity: Boolean, chiefs: List<Wolf>): Int? {
        if (!invisible) {
            possessed = null
            return if (noGravity) null else boss.id
        }
        val current = chiefs.firstOrNull { it.id == possessed && !it.stunned }
        val nearest = chiefs.filter { !it.stunned }.minByOrNull { dist(boss, it) }
        possessed = when {
            nearest == null -> null
            current == null -> nearest.id.takeIf { dist(boss, nearest) <= SNAP }
            // The boss left the locked chief and sits on another one: it moved on.
            dist(boss, current) > LEFT && dist(boss, nearest) <= SNAP -> nearest.id
            else -> current.id
        }
        return possessed
    }

    fun reset() {
        possessed = null
    }

    private fun dist(a: Wolf, b: Wolf): Double {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return Math.sqrt(dx * dx + dy * dy + dz * dz)
    }

    companion object {
        /** Within this the invisible boss is on a chief (measured 0.0-0.4, a hop up to 0.9). */
        const val SNAP = 1.0
        const val LEFT = 2.0
    }
}
