package com.soulreturns.features.cosmetics.name

import com.mojang.blaze3d.systems.RenderSystem
import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Cosmetics

/** The name cosmetics one player name shows: its glint and its badge (null until the badge image is loaded). */
data class NameLook(val glint: GlintParams?, val badge: BadgeFont?)

/**
 * The name cosmetics of every name the client knows, for the surfaces that find names in text (chat, tab widgets).
 * Rebuilt from the store when [Cosmetics.revision] moved, which costs one lookup per known name and never depends on
 * the chat history. [version] moves only when a name's look changed, so the crowd coming and going, capes, companions
 * and catalog refreshes leave chat lines and tab entries alone. Render thread (badge images load there); other
 * threads see the last state.
 */
object NameLooks {
    private var revision = Int.MIN_VALUE
    private var looks: Map<String, NameLook> = emptyMap()
    private var version = 0
    private var anyBadge = false

    /** Moves whenever some name's look changed. */
    fun version(): Int {
        refresh()
        return version
    }

    /** Known name to its look, only names that show something. */
    fun current(): Map<String, NameLook> {
        refresh()
        return looks
    }

    /** Whether any known name shows a badge right now (chat needs no badge pass otherwise). */
    fun anyBadge(): Boolean {
        refresh()
        return anyBadge
    }

    private fun refresh() {
        val rev = Cosmetics.revision
        if (rev == revision || !RenderSystem.isOnRenderThread()) return
        revision = rev
        val next = HashMap<String, NameLook>()
        if (Cosmetics.enabled()) {
            for ((name, uuid) in Cosmetics.store.knownNames()) {
                val glint = GlintParams.of(Cosmetics.equipped(uuid, CosmeticSlots.NAME_EFFECT))
                val badge = BadgeGlyphs.font(Cosmetics.equipped(uuid, CosmeticSlots.BADGE))
                if (glint != null || badge != null) next[name] = NameLook(glint, badge)
            }
        }
        if (next == looks) return
        looks = next
        anyBadge = next.values.any { it.badge != null }
        version++
    }
}
