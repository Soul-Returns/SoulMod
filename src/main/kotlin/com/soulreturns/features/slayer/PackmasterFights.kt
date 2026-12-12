package com.soulreturns.features.slayer

/**
 * Finds a Packmaster Soul fight by entity ids, never by where the wolves stand (they pile up on spawn, under a
 * Gyrokinetic Wand and while the boss possesses a chief). Hypixel spawns each wolf right before its name stand
 * (id + 1: "Packmaster Soul" or "<kind> Wolf"), and the boss's "<owner>'s SLAYER BOSS" stand (the fight's head)
 * right before the four Alpha Chiefs: head + 1, + 3, + 5, + 7. The boss itself spawns a few ids before the head.
 * Checked on 40 fights in two recordings of 2026-12-12, two of them spawned together from one miniboss (their ids
 * interleave: there the boss is the one under the head stand, once the two have moved apart).
 */
internal object PackmasterFights {
    /** What the finder reads of the entity with an id; nothing for an id the client does not have. */
    interface Entities {
        fun isWolf(id: Int): Boolean
        /** The armor stand's name without color codes. */
        fun name(id: Int): String?
        /** x and z of the entity. */
        fun xz(id: Int): DoubleArray?
    }

    /** [boss] is null while two bosses stand on one spot; [chiefs] holds the loaded ones. */
    class Fight(val owner: String, val boss: Int?, val chiefs: List<Int>)

    /** How many ids before its head the boss may be (seen: 3-15). */
    private const val BOSS_WINDOW = 24

    /** Two boss candidates count as apart once the nearer is this much nearer the head stand (blocks). */
    private const val APART = 1.0

    /** The fight [head] is the boss stand of, or null when it is no such stand. */
    fun fight(head: Int, e: Entities): Fight? {
        val owner = e.name(head)?.let(::labelOwner) ?: return null
        val chiefs = (0 until 4).map { head + 1 + 2 * it }.filter { isChief(it, e) }
        if (chiefs.isEmpty()) return null
        return Fight(owner, boss(head, e), chiefs)
    }

    private fun isChief(id: Int, e: Entities) =
        e.isWolf(id) && e.name(id + 1)?.let { "Wolf" in it && "Packmaster" !in it } == true

    private fun boss(head: Int, e: Entities): Int? {
        val candidates = (head - BOSS_WINDOW until head).filter { e.isWolf(it) && e.name(it + 1)?.contains("Packmaster Soul") == true }
        if (candidates.size <= 1) return candidates.firstOrNull()
        val at = e.xz(head) ?: return null
        val near = candidates.mapNotNull { id -> e.xz(id)?.let { id to Math.hypot(it[0] - at[0], it[1] - at[1]) } }.sortedBy { it.second }
        return near.takeIf { it.size >= 2 && it[1].second - it[0].second >= APART }?.first()?.first
    }

    /** "Steve's SLAYER BOSS" -> Steve; names ending in s get a bare apostrophe ("SoulReturns' SLAYER BOSS"). */
    fun labelOwner(label: String): String? = OWNER_LABEL.matchEntire(label)?.groupValues?.get(1)

    private val OWNER_LABEL = Regex("""(\w+)(?:'s|') SLAYER BOSS""")

    /** Another player's fight is taken only this close (blocks, head stand to player). */
    const val CARRY_RANGE = 24.0

    /**
     * Whose fight to follow, from the owners with a fight in view and its distance: the player's own always; else the
     * one followed so far while it is there; else the nearest within [CARRY_RANGE] (carrying another player).
     */
    fun pickOwner(me: String, current: String?, distance: Map<String, Double>): String? = when {
        me in distance -> me
        current != null && current in distance -> current
        else -> distance.filterValues { it <= CARRY_RANGE }.minByOrNull { it.value }?.key
    }
}
