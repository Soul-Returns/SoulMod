package com.soulreturns.soulkit.hud

/**
 * Every [MovableHud] the HUD editor can drag, scale and attach, in draw order. [SoulKitHud.add] puts a movable HUD
 * here; a HUD drawn by its own pass (not by [SoulKitHud]) registers with [register] alone.
 */
public object HudRegistry {
    private val huds = ArrayList<MovableHud>()
    private val keys = HashMap<String, MovableHud>()

    /** Lists [hud] (once per key). */
    public fun register(hud: MovableHud) {
        if (keys.containsKey(hud.key)) return
        huds.add(hud)
        keys[hud.key] = hud
    }

    /** Every registered HUD, in registration order. */
    public fun all(): List<MovableHud> = huds

    /** The HUD with [key] (`<modId>:<id>`), or null. */
    public fun byKey(key: String): MovableHud? = keys[key]
}
