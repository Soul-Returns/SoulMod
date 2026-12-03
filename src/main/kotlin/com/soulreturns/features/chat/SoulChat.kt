package com.soulreturns.features.chat

import com.soulreturns.config.cfg
import com.soulreturns.mixin.NameCosmeticChatAccessor
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.chat.GuiMessage
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * State of the Soul chat ([ChatHud], S-92) next to vanilla's own message list, which stays the only copy of the
 * messages: the receive time and channel of each message (by identity, so other mods' edits and the cosmetics
 * re-wrap keep it), the selected tab with its scroll, and the unread counts in the tab labels.
 *
 * Vanilla's list is wrapped at the Soul card's width while the chat is on ([ChatHud.wrapWidth] through
 * `ChatComponent.getWidth`); a change of that width re-wraps it once, as vanilla does when its chat width changes.
 * Client thread only.
 */
object SoulChat {
    fun enabled(): Boolean = cfg.general.soulChat

    fun chatOpen(): Boolean = Minecraft.getInstance().gui.screen() is ChatScreen

    // ---------------------------------------------------------------- per-message receive time and channel

    private class Meta(val receivedAt: Long, val channel: Int) {
        var stamp: String? = null
    }

    /** Identity key: [GuiMessage] is a record, and hashing its component on every lookup is not free. */
    private class Key(var message: GuiMessage?) {
        override fun hashCode(): Int = System.identityHashCode(message)

        override fun equals(other: Any?): Boolean = other is Key && other.message === message
    }

    private const val MIN_KEPT = 4096

    /** Twice the history (history mods raise it into the thousands), so a message in the chat is never evicted. */
    private var kept = MIN_KEPT

    private val meta =
        object : LinkedHashMap<Key, Meta>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Meta>?): Boolean = size > kept
        }
    private val probe = Key(null)
    private val stampFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    private fun meta(message: GuiMessage): Meta {
        probe.message = message
        val known = meta[probe]
        probe.message = null
        if (known != null) return known
        // Not seen arriving (a restored chat state, a deleted-message marker): its time from its gui tick.
        val ago = (Minecraft.getInstance().gui.hud.guiTicks - message.addedTime()).coerceAtLeast(0) * 50L
        return Meta(System.currentTimeMillis() - ago, ChatChannels.of(message.content().string)).also { meta[Key(message)] = it }
    }

    fun channel(message: GuiMessage): Int = meta(message).channel

    /** `HH:mm` of when [message] arrived. */
    fun stamp(message: GuiMessage): String {
        val m = meta(message)
        return m.stamp ?: LocalTime.ofInstant(Instant.ofEpochMilli(m.receivedAt), ZoneId.systemDefault()).format(stampFormat).also { m.stamp = it }
    }

    // ---------------------------------------------------------------- tabs, unread, scroll

    /** The selected tab; kept for the session, so the chat opens on the tab it was closed on. */
    var tab: Int = ChatChannels.ALL
        private set

    private val unread = IntArray(ChatChannels.LABELS.size)

    fun unread(channel: Int): Int = unread[channel]

    fun select(chat: ChatComponent, channel: Int) {
        tab = channel
        unread[channel] = 0
        chat.resetChatScroll()
    }

    /** The chat opened on [tab]: its lines are on screen, so they are read. */
    fun opened() {
        unread[tab] = 0
    }

    /** Bumped whenever vanilla's displayed lines change; the filtered tab view is rebuilt from it lazily. */
    private var version = 0
    private var filtered: List<GuiMessage.Line> = emptyList()
    private var filteredVersion = -1
    private var filteredTab = -1

    /** Lines scrolled up in a channel tab ([ChatChannels.ALL] uses vanilla's own scroll). */
    private var filteredScroll = 0

    fun linesChanged() {
        version++
    }

    /** The selected tab's lines, newest first: vanilla's wrapped lines, filtered by channel outside All. */
    fun lines(chat: ChatComponent): List<GuiMessage.Line> {
        val all = (chat as NameCosmeticChatAccessor).`soul$trimmedMessages`()
        if (tab == ChatChannels.ALL) return all
        if (filteredVersion != version || filteredTab != tab) {
            val channel = tab
            filtered = all.filter { channel(it.parent()) == channel }
            filteredVersion = version
            filteredTab = tab
        }
        return filtered
    }

    fun scroll(chat: ChatComponent): Int =
        if (tab == ChatChannels.ALL) (chat as NameCosmeticChatAccessor).`soul$chatScrollbarPos`() else filteredScroll

    /** `ChatComponent.scrollChat` while a channel tab is open scrolls that tab; true = handled. */
    fun scrollTab(chat: ChatComponent, dir: Int): Boolean {
        if (dir == 0 || tab == ChatChannels.ALL || !enabled() || !chatOpen()) return false
        val max = (lines(chat).size - chat.linesPerPage).coerceAtLeast(0)
        filteredScroll = (filteredScroll + dir).coerceIn(0, max)
        return true
    }

    fun onScrollReset() {
        filteredScroll = 0
    }

    fun onCleared() {
        unread.fill(0)
        filteredScroll = 0
        version++
    }

    /** A message entered vanilla's history (its lines are already displayed). */
    fun onMessage(chat: ChatComponent, message: GuiMessage) {
        val access = chat as NameCosmeticChatAccessor
        kept = maxOf(MIN_KEPT, access.`soul$allMessages`().size * 2)
        val channel = ChatChannels.of(message.content().string)
        meta[Key(message)] = Meta(System.currentTimeMillis(), channel)
        version++
        if (!enabled() || channel == ChatChannels.ALL) return
        val viewing = chatOpen() && tab == channel
        if (!viewing) {
            unread[channel]++
        } else if (filteredScroll > 0) {
            // Keep a scrolled-up tab on the same lines, as vanilla does for All.
            val lines = access.`soul$trimmedMessages`()
            var n = 0
            while (n < lines.size && lines[n].parent() === message) n++
            filteredScroll += n
        }
    }

    // ---------------------------------------------------------------- wrap

    private var lastWrap = Long.MIN_VALUE

    fun register() {
        // Vanilla's lines are wrapped once when added: re-wrap them when what they are wrapped to changes (the chat
        // switched on or off, its width, its font, vanilla's chat width option).
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            val chat = mc.gui.hud.chat
            val width = (chat as NameCosmeticChatAccessor).`soul$width`().toLong()
            val wrap = if (enabled()) (width shl 8) or (1L shl 7) or ChatHud.wrapFontKey().toLong() else width shl 8
            if (lastWrap != Long.MIN_VALUE && wrap != lastWrap) chat.rescaleChat()
            lastWrap = wrap
        }
    }
}
