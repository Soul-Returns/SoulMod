package com.soulreturns.soulkit.hud

import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Something a mod draws on the HUD. Drawn by [SoulKitHud] with the [com.soulreturns.soulkit.scale.SoulUi] scale pose
 * already pushed: implementations lay out in SoulKit px and read their state inside [extract] (never cache settings).
 * [key] (`<modId>:<id>`) names it everywhere (crash isolation, placements, link targets).
 */
public abstract class HudElement(
    /** The owning mod's id. */
    public val modId: String,
    /** The element's id within its mod. */
    public val id: String,
) {
    /** `<modId>:<id>`. */
    public val key: String = "$modId:$id"

    /** Above ordinary HUDs, still beneath chat and screens. */
    public open val foreground: Boolean get() = false

    /** Whether it draws this frame. */
    public abstract fun isEnabled(): Boolean

    /** Draws it. */
    public abstract fun extract(g: GuiGraphicsExtractor)
}
