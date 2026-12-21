package com.soulreturns.features.dashboard

import com.soulreturns.api.HypixelNetwork
import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Cosmetics
import com.soulreturns.features.cosmetics.CosmeticsSync
import com.soulreturns.features.cosmetics.wardrobe.WardrobeRender
import com.soulreturns.features.cosmetics.wardrobe.WardrobeScreen
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Flex
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import net.minecraft.client.Minecraft
import kotlin.math.roundToInt

internal enum class WardrobeAvailability { LOADING, READY, OFFLINE, DISABLED, ALPHA }

internal data class WardrobeEntry(val slot: String, val name: String)

internal data class WardrobeLook(
    val cape: Cosmetic? = null,
    val first: WardrobeEntry? = null,
    val second: WardrobeEntry? = null,
    val availability: WardrobeAvailability = WardrobeAvailability.LOADING,
)

private val slotsByPriority = arrayOf(CosmeticSlots.CAPE, CosmeticSlots.BADGE, CosmeticSlots.NAME_EFFECT, CosmeticSlots.COMPANION)
private const val FIGURE_W = 126
private const val FIGURE_H = 144
private const val ACTION_COLOR = 0xFFCDBAFF.toInt()

internal fun wardrobeLook(): WardrobeLook {
    if (!Cosmetics.enabled()) {
        return WardrobeLook(availability = if (HypixelNetwork.isAlpha) WardrobeAvailability.ALPHA else WardrobeAvailability.DISABLED)
    }
    val uuid = CosmeticsSync.selfUuid() ?: return WardrobeLook()
    val store = Cosmetics.store
    val cape = store.equipped(uuid, CosmeticSlots.CAPE)
    var first: WardrobeEntry? = null
    var second: WardrobeEntry? = null
    for (slot in slotsByPriority) {
        val cosmetic = (if (slot == CosmeticSlots.CAPE) cape else store.equipped(uuid, slot)) ?: continue
        val entry = WardrobeEntry(slot, cosmetic.name)
        if (first == null) {
            first = entry
        } else {
            second = entry
            break
        }
    }
    val me = CosmeticsSync.meState
    val availability = when {
        me == "unknown" -> WardrobeAvailability.LOADING
        me != "ok" || !CosmeticsSync.active -> WardrobeAvailability.OFFLINE
        first == null && CosmeticsSync.catalogLastSuccess == 0L && store.loadout(uuid).isNotEmpty() -> WardrobeAvailability.LOADING
        else -> WardrobeAvailability.READY
    }
    return WardrobeLook(cape, first, second, availability)
}

internal fun KitBuilder.wardrobeTile(parent: DashboardScreen, look: WardrobeLook, link: Int) {
    val hasLook = look.first != null
    val offline = link == Link.STALE || link == Link.OFFLINE || look.availability == WardrobeAvailability.OFFLINE
    val hint = when {
        hasLook -> if (offline) "Last known look" else null
        look.availability == WardrobeAvailability.DISABLED -> "Cosmetics are turned off."
        look.availability == WardrobeAvailability.ALPHA -> "Cosmetics are unavailable on Alpha."
        offline -> "Your look will sync when Soul reconnects."
        look.availability == WardrobeAvailability.LOADING -> "Loading your look…"
        else -> "Try on capes, badges and name effects."
    }
    val action = if (hasLook) "Customize" else "Explore"
    val narration = buildString {
        append(action).append(" Wardrobe")
        if (hint != null) append(". ").append(hint)
        look.first?.let { append(". ").append(it.name) }
        look.second?.let { append(". ").append(it.name) }
    }

    add(WardrobeCard()) {
        column(gap = 10) {
            text("Wardrobe", Tokens.Type.HEADING, Tokens.Text.STRONG)
            column(gap = 4) {
                if (hint != null) {
                    if (hasLook) text(hint, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                    else text(hint, Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true, maxLines = 3)
                }
                look.first?.let { equippedLine(it) }
                look.second?.let { equippedLine(it) }
            }
            row(gap = 4) {
                text(action, Tokens.Type.LABEL, ACTION_COLOR)
                icon(KitIcons["right"], 12, ACTION_COLOR)
            }
        }.grow()
        wardrobeFigure(look.cape)
    }.pad(18, 12, 12, 12).grow().key("wardrobe-card").label(narration).onClick { WardrobeScreen.open(parent) }
}

private fun KitBuilder.equippedLine(entry: WardrobeEntry) {
    val iconName = when (entry.slot) {
        CosmeticSlots.CAPE -> "cape"
        CosmeticSlots.COMPANION -> "paw"
        else -> "spark"
    }
    val color = if (entry.slot == CosmeticSlots.BADGE) Tokens.Tint.AMBER else Tokens.Tint.VIOLET
    row(gap = 6) {
        icon(KitIcons[iconName], 14, color)
        text(entry.name).grow()
    }
}

private class WardrobeCard : Flex(horizontal = true, gap = 8, align = Align.CENTER, justify = Justify.START) {
    override val radius: Float get() = Tokens.Radius.TILE

    override fun narration(): String = named(label, "button")

    override fun drawSelf(d: KitDraw) {
        val tint = d.theme.tintViolet
        val hover = state.hover.value(d.now)
        val press = state.press.value(d.now)
        val ring = (tint and 0xFFFFFF) or (((56 + 44 * hover + 45 * press).roundToInt()) shl 24)
        d.surface(
            x, y, x + w, y + h, radius, Lerp.color(d.theme.surfaceTile, d.theme.surfaceTileHover, hover), ring,
            tint = tint, light = 0.72f + 0.16f * hover, lightX = w * 0.79f, lightY = h * 0.58f,
        )
    }
}

private fun KitBuilder.wardrobeFigure(cape: Cosmetic?) {
    val portrait = WardrobeRender.Portrait(cape)
    custom(FIGURE_W, FIGURE_H, Redraw.EVERY_FRAME) { d, n ->
        // Vanilla's entity pass does not inherit opacity. Wait until the entrance has nearly settled.
        if (d.alpha < 0.94f) return@custom
        val player = Minecraft.getInstance().player ?: return@custom
        // The entity pass also ignores the pose: carry the fitted scale and entrance offset into its GUI coordinates.
        val g = d.g
        val pose = g.pose()
        val sx = pose.m00()
        val sy = pose.m11()
        val left = (n.x * sx + pose.m20()).roundToInt()
        val top = (n.y * sy + pose.m21()).roundToInt()
        val right = ((n.x + n.w) * sx + pose.m20()).roundToInt()
        val bottom = ((n.y + n.h) * sy + pose.m21()).roundToInt()
        val clip = d.scissor
        val clipLeft = if (clip == null) left else maxOf(left, clip.left())
        val clipTop = if (clip == null) top else maxOf(top, clip.top())
        val clipRight = if (clip == null) right else minOf(right, clip.right())
        val clipBottom = if (clip == null) bottom else minOf(bottom, clip.bottom())
        if (clipLeft >= clipRight || clipTop >= clipBottom) return@custom

        pose.pushMatrix()
        pose.identity()
        g.enableScissor(clipLeft, clipTop, clipRight, clipBottom)
        try {
            val height = bottom - top
            portrait.draw(g, player, left, top, right, bottom, height * 0.44f, height * 0.90f)
        } finally {
            g.disableScissor()
            pose.popMatrix()
        }
    }
}
