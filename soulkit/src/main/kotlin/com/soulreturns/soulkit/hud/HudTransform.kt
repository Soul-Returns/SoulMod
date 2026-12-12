package com.soulreturns.soulkit.hud

import kotlinx.serialization.Serializable

/**
 * Position + size of a movable HUD, resolved by [HudLayout].
 *
 * **Screen anchor**: the HUD keeps a pixel distance ([offsetX]/[offsetY]) from one screen region per
 * axis: left / center / right ([hAnchor]) and top / middle / bottom ([vAnchor]), so its margin stays
 * the same at any window size. With [autoAnchor] every drop re-picks the region nearest to the HUD.
 * The resolved box is always clamped on screen; the stored values are kept for when there is room.
 *
 * **Link** (optional): the HUD follows another HUD or a vanilla element instead ([HudLink]); the
 * screen anchor is then only its fallback (target hidden, link cycle) and the base of a fixed axis.
 *
 * [scale] multiplies the global [com.soulreturns.soulkit.scale.SoulUi] scale. Anchors and sides are ints, not
 * enums: `when (enumValue)` makes a synthetic `$WhenMappings` class that fails under Fabric's classloader, and ints
 * keep the JSON stable.
 *
 * Everything is in SoulKit px (the UI scale's logical px), the space HUDs and the HUD editor lay out in.
 */
@Serializable
public data class HudTransform(
    /** Screen region on x: 0 = left, 1 = center, 2 = right. See [HudAnchor]. */
    public val hAnchor: Int = HudAnchor.START,
    /** Screen region on y: 0 = top, 1 = middle, 2 = bottom. */
    public val vAnchor: Int = HudAnchor.START,
    /** Distance from the region on x: box left − region's placement of the box (negative from the right). */
    public val offsetX: Float = 0f,
    /** Distance from the region on y: box top − region's placement of the box (negative from the bottom). */
    public val offsetY: Float = 0f,
    /** Re-pick the nearest region on every drop (off once the player picks one in the anchor grid). */
    public val autoAnchor: Boolean = true,
    /** Size multiplier on top of the UI scale. */
    public val scale: Float = 1f,
    /**
     * Per-HUD font-weight override: 0 = Default (follow [SoulKitHud.textDefaults]), 1 = Normal, 2 = Bold.
     * See [HudFontMode]; resolved by [MovableHud.boldFont].
     */
    public val fontMode: Int = HudFontMode.DEFAULT,
    /**
     * Per-HUD font-family override: 0 = Default (follow SoulKit's HUD font), else 1 = Baloo 2,
     * 2 = Nunito, 3 = Inter, 4 = Minecraft. See [HudFontChoice].
     */
    public val fontChoice: Int = HudFontChoice.DEFAULT,
    /** Per-HUD text-shadow override: 0 = Default (follow [SoulKitHud.textDefaults]), 1 = On, 2 = Off. */
    public val textShadowMode: Int = HudTextShadowMode.DEFAULT,
    /** The element this HUD is attached to, or null for the screen anchor alone. */
    public val link: HudLink? = null,
)

/**
 * "Attached to [target]": the HUD sits on side [h]/[v] of the target's rect (see [HudPlace]: one of
 * them outside = left/right of it or above/below it; both inside = on top of it) plus the link
 * offsets. Its **side's axis** follows the target's position and size. The other axis:
 * - [follow] (glued to an edge or the center, set by the auto rule when lined up on drop): placed
 *   against that edge too, so it follows the target's position and size;
 * - otherwise it keeps its distance to the target's anchor point (the point that stays put when the
 *   target grows), following its moves but not its growth;
 * - [fixed]: that axis ignores the target and uses the HUD's own screen anchor.
 *
 * A linked HUD never overlaps its target: with no room on its side it shows on the opposite side
 * (same gap) until there is room again. A cycle is broken at the HUD that closes it.
 */
@Serializable
public data class HudLink(
    /** `hud:<modId>:<id>` or `vanilla:<id>` (see [HudTargets]). */
    public val target: String,
    /** Side on x, a [HudPlace] value. */
    public val h: Int = HudPlace.OUT_END,
    /** Side on y, a [HudPlace] value. */
    public val v: Int = HudPlace.START,
    /** Offset on x from the placed point. */
    public val offsetX: Float = 0f,
    /** Offset on y from the placed point. */
    public val offsetY: Float = 0f,
    /** The cross axis is glued to the target's edge or center (follows its size too). */
    public val follow: Boolean = false,
    /** The glue rule decides [follow] on each drop ("Auto" in the inspector). */
    public val auto: Boolean = true,
    /** The cross axis ignores the target and uses the HUD's own screen anchor. */
    public val fixed: Boolean = false,
    /** What happens while the target is hidden; see [HudLinkHidden]. */
    public val whenHidden: Int = HudLinkHidden.SCREEN,
) {
    /** The axis the side sits on: [HudAxis.X] left/right of the target, [HudAxis.Y] above/below, [HudAxis.NONE] on top. */
    public val mainAxis: Int get() = if (HudPlace.isOut(h)) HudAxis.X else if (HudPlace.isOut(v)) HudAxis.Y else HudAxis.NONE

    /** Whether axis [ax] is placed against the target's edges (follows its position AND size). */
    public fun follows(ax: Int): Boolean {
        val m = mainAxis
        return if (ax == HudAxis.X) m != HudAxis.Y || follow else m != HudAxis.X || follow
    }

    /** Distance to the target on the side's axis; null on top of it. */
    public val gap: Float?
        get() =
            if (mainAxis == HudAxis.X) kotlin.math.abs(offsetX) else if (mainAxis == HudAxis.Y) kotlin.math.abs(offsetY) else null

    /** This link with its side's distance set to [g] (never negative). */
    public fun withGap(g: Float): HudLink {
        val gap = g.coerceAtLeast(0f)
        return if (mainAxis == HudAxis.X) copy(offsetX = if (h == HudPlace.OUT_START) -gap else gap)
        else if (mainAxis == HudAxis.Y) copy(offsetY = if (v == HudPlace.OUT_START) -gap else gap)
        else this
    }

    /** The offset on the side's axis only points away from the target, so it never overlaps it. */
    public fun sanitized(): HudLink =
        if (mainAxis == HudAxis.X) copy(offsetX = if (h == HudPlace.OUT_START) minOf(0f, offsetX) else maxOf(0f, offsetX))
        else if (mainAxis == HudAxis.Y) copy(offsetY = if (v == HudPlace.OUT_START) minOf(0f, offsetY) else maxOf(0f, offsetY))
        else this
}

/** Axis indices. */
public object HudAxis {
    /** No axis (on top of the target). */
    public const val NONE: Int = -1

    /** Horizontal. */
    public const val X: Int = 0

    /** Vertical. */
    public const val Y: Int = 1
}

/**
 * Placement of a span on a target span [t0, t1]: outside before it, its start, center, end, outside
 * after it. 0/1/2 double as the screen regions of [HudTransform.hAnchor]/[HudTransform.vAnchor].
 */
public object HudPlace {
    /** Outside, before the target's start. */
    public const val OUT_START: Int = -1

    /** On the target's start edge. */
    public const val START: Int = 0

    /** Centered on the target. */
    public const val CENTER: Int = 1

    /** On the target's end edge. */
    public const val END: Int = 2

    /** Outside, after the target's end. */
    public const val OUT_END: Int = 3

    /** Whether [k] is one of the outside places. */
    public fun isOut(k: Int): Boolean = k == OUT_START || k == OUT_END

    /** Where a span of [len] starts when placed at [k] of the target span [t0, t1]. */
    public fun place(k: Int, t0: Float, t1: Float, len: Float): Float =
        when (k) {
            OUT_START -> t0 - len
            START -> t0
            CENTER -> (t0 + t1) / 2f - len / 2f
            END -> t1 - len
            else -> t1
        }
}

/** Values of [HudLink.whenHidden]. */
public object HudLinkHidden {
    /** Use the HUD's own screen anchor. */
    public const val SCREEN: Int = 0

    /** Take the target's place: its anchor (a hidden vanilla element collapses to where it would be). */
    public const val TAKE_PLACE: Int = 1

    /** Labels by value, for a picker. */
    public val LABELS: List<String> = listOf("Use its screen anchor", "Take the target's place")
}

/** Link target ids: `hud:<modId>:<id>` (a [MovableHud.key]) or `vanilla:<id>` ([VanillaIds]). */
public object HudTargets {
    /** Prefix of a HUD target. */
    public const val HUD: String = "hud:"

    /** Prefix of a vanilla element target. */
    public const val VANILLA: String = "vanilla:"

    /** The target id of the HUD with [key] (`<modId>:<id>`). */
    public fun hud(key: String): String = HUD + key

    /** The target id of HUD [id] of mod [modId]. */
    public fun hud(modId: String, id: String): String = "$HUD$modId:$id"

    /** The target id of vanilla element [id]. */
    public fun vanilla(id: String): String = VANILLA + id

    /** The HUD key (`<modId>:<id>`) of a `hud:` target, else null. */
    public fun hudId(target: String): String? = if (target.startsWith(HUD)) target.substring(HUD.length) else null

    /** The vanilla element id of a `vanilla:` target, else null. */
    public fun vanillaId(target: String): String? = if (target.startsWith(VANILLA)) target.substring(VANILLA.length) else null
}

/** Named values for [HudTransform.textShadowMode]. */
public object HudTextShadowMode {
    /** Follow [SoulKitHud.textDefaults]. */
    public const val DEFAULT: Int = 0

    /** Shadow on. */
    public const val ON: Int = 1

    /** Shadow off. */
    public const val OFF: Int = 2

    /** Labels by value, for a picker. */
    public val LABELS: List<String> = listOf("Default", "On", "Off")
}

/** Named values for [HudTransform.fontMode]. */
public object HudFontMode {
    /** Follow [SoulKitHud.textDefaults]. */
    public const val DEFAULT: Int = 0

    /** Regular weight. */
    public const val NORMAL: Int = 1

    /** Bold weight. */
    public const val BOLD: Int = 2

    /** Labels by value, for a picker. */
    public val LABELS: List<String> = listOf("Default", "Normal", "Bold")
}

/**
 * Named values for [HudTransform.fontChoice]. 0 = Default (follow SoulKit's HUD font); 1..4 map to
 * the MSDF families offset by one (see [com.soulreturns.soulkit.text.MsdfFonts]).
 */
public object HudFontChoice {
    /** Follow SoulKit's HUD font. */
    public const val DEFAULT: Int = 0

    /** Labels by value, for a picker. */
    public val LABELS: List<String> = listOf("Default", "Baloo 2", "Nunito", "Inter", "Minecraft")
}

/** Screen regions for [HudTransform.hAnchor]/[HudTransform.vAnchor]. */
public object HudAnchor {
    /** Left / top. */
    public const val START: Int = 0

    /** Center / middle. */
    public const val CENTER: Int = 1

    /** Right / bottom. */
    public const val END: Int = 2
}
