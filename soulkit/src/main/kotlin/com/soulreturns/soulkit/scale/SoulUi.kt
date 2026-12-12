package com.soulreturns.soulkit.scale

import com.soulreturns.soulkit.settings.SoulKitSettings
import net.minecraft.client.Minecraft

/**
 * The global SoulKit UI scale. SoulKit screens and HUDs render at this scale REGARDLESS of Minecraft's GUI Scale
 * setting — MC's native scaling is fully bypassed.
 *
 * Mechanism: MC maps a widget's logical coords to physical pixels by multiplying by the GUI Scale.
 * To render at our own [scale] instead, we push a pose transform of [factor] = `scale / guiScale`
 * and lay out in "SoulKit-logical" coords ( = physicalPixels / scale ). After the pose multiplies by
 * `factor` and MC multiplies by `guiScale`, the net is `scale` — independent of the user's setting.
 *
 * [scale] is the stored [com.soulreturns.soulkit.settings.KitSettings.uiScale]. The first client start picks it
 * once for the player's monitor ([AutoUiScale]); until that happens it reads [AutoUiScale.FALLBACK].
 */
public object SoulUi {
    /** The smallest UI scale. */
    public const val MIN_SCALE: Float = 1f

    /** The largest UI scale. */
    public const val MAX_SCALE: Float = 6f

    /** Effective on-screen scale, driven by the settings slider (like a fixed "GUI Scale"). */
    public val scale: Float get() = (SoulKitSettings.current.uiScale ?: AutoUiScale.FALLBACK).coerceIn(MIN_SCALE, MAX_SCALE)

    /** Pose scale factor to apply so SoulKit content renders at [scale] regardless of MC's GUI Scale. */
    public fun factor(): Float {
        val guiScale = Minecraft.getInstance().window.guiScale.toFloat().coerceAtLeast(1f)
        return scale / guiScale
    }
}
