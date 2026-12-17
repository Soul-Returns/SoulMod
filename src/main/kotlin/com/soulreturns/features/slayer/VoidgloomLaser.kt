package com.soulreturns.features.slayer

import net.minecraft.world.phys.Vec3

/** Projectiles can take arbitrary ids between the boss's name and the owner line just above it. */
internal class VoidgloomOwner(val id: Int, val player: String, val position: Vec3) {
    companion object {
        fun find(nameId: Int, name: Vec3, owners: List<VoidgloomOwner>): String? {
            // Allow for interpolation between the two stands. Wait for overlapping stacks to separate.
            return owners.singleOrNull {
                it.id > nameId && it.position.distanceToSqr(name.x, name.y + 0.3, name.z) <= 0.5 * 0.5
            }?.player
        }
    }
}

/**
 * The Voidgloom Seraph's laser ("spinny") phase. Hypixel seats the boss on a fresh armor stand for it and removes
 * that stand 163-164 server ticks after spawning it (6 phases in 2 Tier IV fights, recording
 * `2026-12-14_17-27-13_voidgloom-beacon-phase`). Damage in its first seconds, a hit shield coming up or the boss
 * briefly leaving the stand (it does, then mounts it again) never shortened it: the phase ends with the stand.
 */
internal class VoidgloomLaser {
    /** Entity id of the phase's stand, 0 outside the phase. */
    var stand = 0
        private set

    private var endTick = 0.0

    /**
     * One client tick: the armor stand the boss rides (0 for none) and its age in client ticks, whether the phase's
     * [stand] is still loaded, and the server tick now. Returns the server tick the phase ends at, null outside it.
     */
    fun update(riding: Int, ridingAge: Int, standLoaded: Boolean, now: Double): Double? {
        if (riding != 0 && riding != stand) {
            stand = riding
            endTick = now - ridingAge + DURATION
        } else if (stand != 0 && riding == 0 && !standLoaded) {
            stand = 0
        }
        return if (stand == 0) null else endTick
    }

    fun reset() {
        stand = 0
    }

    companion object {
        /** Server ticks from the stand's spawn to its removal (seen 163 and 164). */
        const val DURATION = 163.5
    }
}
