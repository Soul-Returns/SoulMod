package com.soulreturns.soulkit

import net.fabricmc.api.ClientModInitializer

/**
 * SoulKit's client entrypoint (`fabric.mod.json`): sets the library up once when the game starts, before any
 * mod that depends on SoulKit draws. Mods never call it.
 */
public object SoulKit : ClientModInitializer {
    /** The mod id, also the namespace of SoulKit's assets (`soulkit:core/panel`, `soulkit:textures/font/…`). */
    public const val MOD_ID: String = "soulkit"

    override fun onInitializeClient() {
    }
}
