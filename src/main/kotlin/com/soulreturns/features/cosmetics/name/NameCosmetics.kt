package com.soulreturns.features.cosmetics.name

import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Cosmetics
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.client.gui.GlyphSource
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.Avatar
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.GameType
import java.util.WeakHashMap

/**
 * Name cosmetics (`name_glint`, `badge`; rule://cosmetics, "Name cosmetics") on every surface that shows a
 * player's name: the nametag (by uuid, `NameCosmeticAvatarRendererMixin`), the tab list and chat (by exact,
 * word-bounded name, `NameCosmeticTabListMixin`, `NameCosmeticChatMixin`). A name without cosmetics keeps
 * the original object untouched.
 */
object NameCosmetics {
    fun register() {
        // Hooks are mixins; nothing to subscribe. Kept for the feature pattern and Soul.kt's registration list.
    }

    /** The nametag above [entity]'s head with its owner's cosmetics, or [tag] itself. */
    @JvmStatic
    fun nameTag(entity: Avatar, tag: Component): Component {
        if (entity !is Player) return tag
        val uuid = entity.uuid
        val glint = GlintParams.of(Cosmetics.equipped(uuid, CosmeticSlots.NAME_EFFECT))
        val badgeCosmetic = Cosmetics.equipped(uuid, CosmeticSlots.BADGE)
        if (glint == null && badgeCosmetic == null) return tag
        val badge = BadgeGlyphs.font(badgeCosmetic)
        if (glint == null && badge == null) return tag
        return decorateKnown(tag, entity.gameProfile.name(), glint, badge) ?: tag
    }

    private class TabEntry(val source: Component, val revision: Int, val spectator: Boolean, val result: Component?)

    private val tabCache = WeakHashMap<PlayerInfo, TabEntry>()

    /**
     * The tab list name of [info]. With a server-set display name (Hypixel's tab widgets: the entry is not
     * the player whose name it shows) names are found in the text; the result is cached per entry until the
     * display name object or the cosmetics revision changes, so an unchanged entry costs one map lookup.
     * Without one the entry is the player itself: uuid lookup, name from the profile.
     */
    @JvmStatic
    fun tabName(info: PlayerInfo, name: Component): Component {
        if (!Cosmetics.enabled()) return name
        val display = info.tabListDisplayName
        if (display == null) {
            val uuid = info.profile.id()
            val glint = GlintParams.of(Cosmetics.equipped(uuid, CosmeticSlots.NAME_EFFECT))
            val badgeCosmetic = Cosmetics.equipped(uuid, CosmeticSlots.BADGE)
            if (glint == null && badgeCosmetic == null) return name
            val badge = BadgeGlyphs.font(badgeCosmetic)
            if (glint == null && badge == null) return name
            return decorateKnown(name, info.profile.name(), glint, badge) ?: name
        }
        val revision = Cosmetics.revision
        val spectator = info.gameMode == GameType.SPECTATOR
        val cached = tabCache[info]
        if (cached != null && cached.source === display && cached.revision == revision && cached.spectator == spectator) {
            return cached.result ?: name
        }
        val result = decorateByText(name.visualOrderText, badges = true)?.let(::DecoratedName)
        tabCache[info] = TabEntry(display, revision, spectator, result)
        return result ?: name
    }

    /** A displayed chat line, wrapped so its names get their glint at draw time (badges are already in it: [ChatBadges]). */
    @JvmStatic
    fun chatLine(line: FormattedCharSequence): FormattedCharSequence = ChatLineText(line)

    /** The glyph source for a badge font, null for any other font description. */
    @JvmStatic
    fun glyphSource(description: FontDescription): GlyphSource? =
        (description as? BadgeFont)?.let(BadgeGlyphs::source)

    private fun decorateKnown(text: Component, name: String, glint: GlintParams?, badge: BadgeFont?): Component? {
        val chars = StyledChars.of(text.visualOrderText)
        val at = NameMatcher.find(chars.cps, name)
        if (at < 0) return null
        return DecoratedName(DecoratedText.build(chars, listOf(NameSpan(at, name.length, glint, badge))))
    }

    /** [seq] with cosmetics on every known name in it (badges only when [badges]), or null when it holds none. */
    fun decorateByText(seq: FormattedCharSequence, badges: Boolean): DecoratedText? {
        val chars = StyledChars.of(seq)
        val spans = NameMatcher.tokens(chars.cps) { token ->
            val glint = GlintParams.of(Cosmetics.equippedByName(token, CosmeticSlots.NAME_EFFECT))
            val badge = if (badges) BadgeGlyphs.font(Cosmetics.equippedByName(token, CosmeticSlots.BADGE)) else null
            if (glint == null && badge == null) null else glint to badge
        }
        if (spans.isEmpty()) return null
        return DecoratedText.build(chars, spans.map { NameSpan(it.start, it.length, it.value.first, it.value.second) })
    }
}
