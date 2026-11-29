package com.soulreturns.features.cosmetics.name

import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Cosmetics
import com.soulreturns.mixin.NameCosmeticChatAccessor
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import java.util.IdentityHashMap

/**
 * Badges in chat are part of what vanilla wraps, so a line holding badges still fits the chat width.
 * [wrapInput] gives the wrap the message with a badge glyph in front of every known badge wearer's name
 * and remembers which badges went in ([signatures], per message object). When the cosmetics revision moves
 * (a loadout or badge image arrived, an unequip), [tick] compares every message's badges with what it was
 * wrapped with and re-wraps the history once if any differ, keeping the scroll position on the same
 * message. The glint is not part of this: [ChatLineText] colors the wrapped lines at draw time.
 */
object ChatBadges {
    private val signatures = IdentityHashMap<GuiMessage, String>()
    private var checkedRevision = Int.MIN_VALUE

    /** [message]'s content with its badges, for vanilla's wrap; null when no badge is known (vanilla path). */
    @JvmStatic
    fun wrapInput(chat: ChatComponent, message: GuiMessage): Component? {
        val (content, signature) = withBadges(message.content())
        // Prune first: the message being wrapped is not in the history yet, so a prune after would drop it.
        if (signatures.size >= MAX_REMEMBERED) prune(chat)
        if (signature.isEmpty()) signatures.remove(message) else signatures[message] = signature
        return content
    }

    @JvmStatic
    fun tick(chat: ChatComponent) {
        val revision = Cosmetics.revision
        if (revision == checkedRevision) return
        checkedRevision = revision
        val messages = (chat as NameCosmeticChatAccessor).`soul$allMessages`()
        if (messages.any { withBadges(it.content()).second != (signatures[it] ?: "") }) rewrap(chat)
        prune(chat)
    }

    private fun withBadges(content: Component): Pair<Component?, String> {
        if (!Cosmetics.enabled()) return null to ""
        val chars = StyledChars.of(content.visualOrderText)
        val badges = NameMatcher.tokens(chars.cps) { BadgeGlyphs.font(Cosmetics.equippedByName(it, CosmeticSlots.BADGE)) }
        if (badges.isEmpty()) return null to ""
        val signature = badges.joinToString(",") { "${it.start}:${it.value.sha256}" }
        val spans = badges.map { NameSpan(it.start, it.length, glint = null, badge = it.value) }
        return DecoratedName(DecoratedText.build(chars, spans)) to signature
    }

    /**
     * Rebuilds the displayed lines from the history. Vanilla's rebuild scrolls one line per line added while
     * the chat is scrolled up, so the scroll state is saved first and put back on the same line of the same
     * message (counted from the message's last line), then clamped.
     */
    private fun rewrap(chat: ChatComponent) {
        val access = chat as NameCosmeticChatAccessor
        val lines = access.`soul$trimmedMessages`()
        val pos = access.`soul$chatScrollbarPos`()
        val newSinceScroll = access.`soul$newMessageSinceScroll`()
        val anchor = lines.getOrNull(pos)?.parent()
        val offset = if (anchor == null) 0 else pos - lines.indexOfFirst { it.parent() === anchor }

        access.`soul$refreshTrimmedMessages`()

        var restored = 0
        if (pos > 0 && anchor != null) {
            val first = lines.indexOfFirst { it.parent() === anchor }
            if (first >= 0) {
                val count = lines.count { it.parent() === anchor }
                restored = first + offset.coerceIn(0, count - 1)
            } else {
                restored = pos
            }
        }
        access.`soul$setChatScrollbarPos`(restored)
        access.`soul$setNewMessageSinceScroll`(newSinceScroll && restored > 0)
        chat.scrollChat(0)
    }

    private fun prune(chat: ChatComponent) {
        val live = (chat as NameCosmeticChatAccessor).`soul$allMessages`()
        if (signatures.isEmpty()) return
        val keep = IdentityHashMap<GuiMessage, Boolean>(live.size * 2)
        for (m in live) keep[m] = true
        signatures.keys.retainAll { keep.containsKey(it) }
    }

    private const val MAX_REMEMBERED = 200
}
