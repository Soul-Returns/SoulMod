package com.soulreturns.soulkit

import com.soulreturns.soulkit.scale.AutoUiScale
import com.soulreturns.soulkit.gallery.Gallery
import com.soulreturns.soulkit.text.MsdfFonts
import net.fabricmc.api.ClientModInitializer

/**
 * SoulKit's client entrypoint (`fabric.mod.json`): loads the font atlases' metrics and registers the one-time UI-scale
 * pick for the first client start. Mods never call it. Settings ([com.soulreturns.soulkit.settings.SoulKitSettings])
 * load on first use, so it does not matter whether this runs before or after a depending mod's entrypoint; render
 * pipelines compile on first draw.
 */
public object SoulKit : ClientModInitializer {
    /** The mod id, also the namespace of SoulKit's assets (`soulkit:core/panel`, `soulkit:textures/font/…`). */
    public const val MOD_ID: String = "soulkit"

    override fun onInitializeClient() {
        MsdfFonts.init()
        AutoUiScale.register()
        Gallery.register()
    }
}
