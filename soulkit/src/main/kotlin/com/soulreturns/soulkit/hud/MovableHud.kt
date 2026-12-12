package com.soulreturns.soulkit.hud

import com.soulreturns.soulkit.text.MsdfFonts
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen

/**
 * A [HudElement] the player can drag, scale and attach in the HUD editor.
 *
 * The subclass owns nothing but its content: it reports an intrinsic size ([contentSize]) and draws
 * at the origin ([drawContent]). Where it goes comes from [HudLayout], the one resolver the live HUD
 * ([extract]) and the editor share, so their boxes never drift. Its place is kept in [HudPlacements] under
 * [placementKey]; [SoulKitHud.add] also lists it in [HudRegistry].
 *
 * Everything is in SoulKit px (see [com.soulreturns.soulkit.scale.SoulUi]).
 */
public abstract class MovableHud(
    modId: String,
    id: String,
    /** Its name in the editor. */
    public val displayName: String,
    /** The editor tab it shows in ([HudGroups]). */
    public val group: String,
) : HudElement(modId, id) {
    /** The key its transform is stored under in [HudPlacements] (a HUD with several setups switches it). */
    public open fun placementKey(): String = id

    /** The current transform: the stored one, else [defaultTransform]. Read it every time, never cache it. */
    public open fun readTransform(): HudTransform = HudPlacements.get(modId, placementKey()) ?: defaultTransform()

    /** Stores a new transform. */
    public open fun writeTransform(transform: HudTransform) {
        HudPlacements.put(modId, placementKey(), transform)
    }

    /** The transform a new player sees and the editor's Reset restores. */
    public abstract fun defaultTransform(): HudTransform

    /**
     * Whether the HUD is on screen right now by any pass; what [HudLayouts.live] answers for a link
     * target. Differs from [isEnabled] (the in-game layer's gate) only for a HUD drawn by another pass,
     * like a tracker panel redrawn over the inventory.
     */
    public open fun isDrawn(): Boolean = isEnabled()

    /**
     * Intrinsic content size in SoulKit px at scale 1 (before [HudTransform.scale]). [preview] is
     * true when drawn in the editor (draw representative sample content even with no live data).
     */
    public abstract fun contentSize(preview: Boolean): Pair<Int, Int>

    /** Draw the content with its top-left at (0, 0); the base has already applied position + scale. */
    public abstract fun drawContent(g: GuiGraphicsExtractor, preview: Boolean)

    /**
     * Effective bold state for this HUD's text: the per-HUD [HudTransform.fontMode] override, or
     * [SoulKitHud.textDefaults] when the override is [HudFontMode.DEFAULT]. Read it in [drawContent].
     */
    public fun boldFont(): Boolean {
        val mode = readTransform().fontMode
        return if (mode == HudFontMode.NORMAL) false else if (mode == HudFontMode.BOLD) true else SoulKitHud.textDefaults.bold()
    }

    /**
     * Effective MSDF family index (0..3, per [com.soulreturns.soulkit.text.MsdfFonts]) for this
     * HUD: the per-HUD [HudTransform.fontChoice] override, or SoulKit's HUD font ([MsdfFonts.choice]) when the
     * override is [HudFontChoice.DEFAULT]. Pass it to `SoulText` as both the resolved font weight
     * ([MsdfFonts.regularFor]/`semiboldFor`) and the `fontChoice` arg.
     */
    public fun fontChoiceIndex(): Int {
        val c = readTransform().fontChoice
        return if (c <= HudFontChoice.DEFAULT) MsdfFonts.choice() else (c - 1).coerceIn(0, 3)
    }

    /**
     * Effective text-shadow state for this HUD: the per-HUD [HudTransform.textShadowMode] override, or
     * [SoulKitHud.textDefaults] when the override is [HudTextShadowMode.DEFAULT]. Pass it as
     * the `shadow` arg to `SoulText.draw` in [drawContent].
     */
    public fun textShadow(): Boolean {
        val mode = readTransform().textShadowMode
        return if (mode == HudTextShadowMode.ON) true else if (mode == HudTextShadowMode.OFF) false else SoulKitHud.textDefaults.shadow()
    }

    /**
     * Whether this HUD's feature is switched on, independent of live-data/location gating
     * ([isEnabled] may add "and there's something to show right now"). The editor lists only
     * HUDs whose feature is on, so an enabled overlay can be placed with no live data, but a
     * disabled one never appears.
     */
    public abstract fun configuredOn(): Boolean

    /** Extra ON/OFF display options shown in the editor's inspector (e.g. background, session timer). */
    public open fun menuToggles(): List<HudMenuToggle> = emptyList()

    /**
     * Whether the inspector shows the per-HUD Font (family) + Weight controls. HUDs that own
     * their font settings elsewhere return false.
     */
    public open fun supportsFontOverride(): Boolean = true

    /** Whether the inspector shows the per-HUD Text Shadow (Default/On/Off) control. */
    public open fun supportsTextShadow(): Boolean = true

    /** The HUD's own settings screen, opened from the inspector's "Settings…" button (null = none). */
    public open fun settingsScreen(parent: Screen?): Screen? = null

    /** Left edge of the last draw in SoulKit px (panels hit-test against it). */
    @Volatile
    protected var drawnX: Float = 0f
        private set

    /** Top edge of the last draw in SoulKit px. */
    @Volatile
    protected var drawnY: Float = 0f
        private set

    final override fun extract(g: GuiGraphicsExtractor) {
        val layout = HudLayouts.live()
        val box = layout.box(key) ?: return
        renderAt(g, liveBox(box, layout.screenH), preview = false)
    }

    /** The live HUD's box adjusted for what is on screen right now; the editor always shows [box] as laid out. */
    protected open fun liveBox(box: HudBox, screenH: Float): HudBox = box

    /** Draw the content at [box] (resolved by [HudLayout]) with the HUD's scale. Shared by the live HUD and the editor. */
    public fun renderAt(g: GuiGraphicsExtractor, box: HudBox, preview: Boolean) {
        val scale = readTransform().scale
        drawnX = box.x0
        drawnY = box.y0
        g.pose().pushMatrix()
        g.pose().translate(box.x0, box.y0)
        g.pose().scale(scale, scale)
        drawContent(g, preview)
        g.pose().popMatrix()
    }
}

/** A display-option switch in the editor's inspector (e.g. "Background"). */
public class HudMenuToggle(
    /** The row label. */
    public val label: String,
    /** Whether it is on. */
    public val get: () -> Boolean,
    /** Flips it. */
    public val toggle: () -> Unit,
)

/** Where a HUD's text weight and shadow come from when its transform says "Default" ([SoulKitHud.textDefaults]). */
public interface HudTextDefaults {
    /** Bold text by default. */
    public fun bold(): Boolean

    /** Text shadow by default. */
    public fun shadow(): Boolean

    /** SoulKit's own defaults: regular weight, shadow on. */
    public companion object {
        /** Regular weight, shadow on. */
        public val PLAIN: HudTextDefaults = object : HudTextDefaults {
            override fun bold(): Boolean = false

            override fun shadow(): Boolean = true
        }
    }
}
