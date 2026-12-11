package com.soulreturns.features.chat

import com.soulreturns.config.cfg
import com.soulreturns.mixin.NameCosmeticChatAccessor
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.RingList
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Style
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Chat state next to vanilla's own message list, which stays the only copy of the messages, for both the Soul chat
 * ([ChatHud], S-92) and Minecraft's chat with Soul's extras ([VanillaChatExtras]): the receive time and channel of
 * each message (by identity, so other mods' edits and the cosmetics re-wrap keep it), the selected tab with its own
 * scroll, the unread counts on the tabs, and when timestamps show.
 *
 * Tabs (`general.chatTabs`) and timestamps (`general.chatTimestamps`) apply to whichever chat draws; with tabs off
 * the chat shows All, unfiltered, and nothing counts as unread.
 *
 * Vanilla's list is wrapped at the Soul card's line width while the Soul chat is on ([ChatHud.wrapWidth] through
 * `ChatComponent.getWidth`); a change of that width re-wraps it once, as vanilla does when its chat width changes.
 * Timestamps never change the wrap: both chats grow by the stamp column instead. Client thread only.
 */
object SoulChat {
    fun enabled(): Boolean = cfg.general.soulChat

    fun chatOpen(): Boolean = Minecraft.getInstance().gui.screen() is ChatScreen

    /** Whether `HH:mm` shows in front of messages: `open` only while the chat is open, `always`, or `off`. */
    fun stampsShown(open: Boolean): Boolean =
        when (cfg.general.chatTimestamps) {
            "always" -> true
            "open" -> open
            else -> false
        }

    // ---------------------------------------------------------------- per-message receive time and channel

    private class Meta(val receivedAt: Long, val channel: Int) {
        var stamp: String? = null

        /** 0 unknown, 1 centered by Hypixel, 2 not. */
        var centered: Byte = 0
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

    /**
     * Whether Hypixel centered [message] with leading spaces: one of its `\n` lines has padding that centers it in
     * Minecraft's chat ([ChatLayout.isCentered], measured in Minecraft's font with the message's styles, so bold
     * titles count). Worked out once per message.
     */
    fun centered(message: GuiMessage): Boolean {
        val m = meta(message)
        if (m.centered == 0.toByte()) m.centered = if (hypixelCentered(message)) 1 else 2
        return m.centered == 1.toByte()
    }

    private fun hypixelCentered(message: GuiMessage): Boolean {
        val font = Minecraft.getInstance().font
        // Each `\n` line of the message: its leading spaces and the width of the rest in Minecraft's font and styles.
        var lead = 0
        var leading = true
        var width = 0
        val text = StringBuilder()
        fun lineDone(): Boolean {
            val plain = text.toString()
            val done = !leading && !ChatLayout.isDivider(plain) && ChatLayout.isCentered(lead, width)
            lead = 0
            leading = true
            width = 0
            text.setLength(0)
            return done
        }
        for (span in com.soulreturns.config.gui.render.SoulRichText.spans(message.content())) {
            val style = span.style.withBold(span.bold)
            val parts = span.text.split('\n')
            for ((i, raw) in parts.withIndex()) {
                if (i > 0 && lineDone()) return true
                var s = raw
                if (leading) {
                    val n = s.length - s.trimStart(' ').length
                    lead += n
                    s = s.substring(n)
                    if (s.isNotEmpty()) leading = false
                }
                if (s.isNotEmpty()) {
                    text.append(s)
                    width += font.width(net.minecraft.network.chat.Component.literal(s).withStyle(style))
                }
            }
        }
        return lineDone()
    }

    // ---------------------------------------------------------------- tabs, unread, scroll

    /** The tab last picked; kept for the session, so the chat opens on the tab it was closed on. */
    var tab: Int = ChatChannels.ALL
        private set

    /** The tab the chat shows: [tab] while tabs are on, else All. */
    fun activeTab(): Int = if (cfg.general.chatTabs) tab else ChatChannels.ALL

    private val unread = IntArray(ChatChannels.LABELS.size)

    fun unread(channel: Int): Int = unread[channel]

    fun select(chat: ChatComponent, channel: Int) {
        tab = channel
        unread[channel] = 0
        chat.resetChatScroll()
    }

    /** The chat opened on [activeTab]: its lines are on screen, so they are read. */
    fun opened() {
        unread[activeTab()] = 0
    }

    /**
     * Bumped whenever vanilla's displayed lines change other than by a new message; the filtered tab view is rebuilt
     * from it lazily. A new message only adds its own lines to an up-to-date view ([onMessage]).
     */
    private var version = 0
    private val filtered = RingList<GuiMessage.Line>()
    private var filteredVersion = -1
    private var filteredTab = -1

    /** Lines scrolled up in a channel tab ([ChatChannels.ALL] uses vanilla's own scroll). */
    private var filteredScroll = 0

    fun linesChanged() {
        version++
    }

    /** The shown tab's lines, newest first: vanilla's wrapped lines, filtered by channel outside All. */
    fun lines(chat: ChatComponent): List<GuiMessage.Line> {
        val all = (chat as NameCosmeticChatAccessor).`soul$trimmedMessages`()
        val channel = activeTab()
        if (channel == ChatChannels.ALL) return all
        if (filteredVersion != version || filteredTab != channel) {
            filtered.clear()
            for (line in all) if (channel(line.parent()) == channel) filtered.add(line)
            filteredVersion = version
            filteredTab = channel
        }
        return filtered
    }

    fun scroll(chat: ChatComponent): Int =
        if (activeTab() == ChatChannels.ALL) (chat as NameCosmeticChatAccessor).`soul$chatScrollbarPos`() else filteredScroll

    /** `ChatComponent.scrollChat` while a channel tab is open scrolls that tab; true = handled. */
    fun scrollTab(chat: ChatComponent, dir: Int): Boolean {
        if (dir == 0 || activeTab() == ChatChannels.ALL || !chatOpen()) return false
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

    /** A message entered vanilla's history (its lines are already displayed, newest first at index 0). */
    fun onMessage(chat: ChatComponent, message: GuiMessage) {
        val access = chat as NameCosmeticChatAccessor
        kept = maxOf(MIN_KEPT, access.`soul$allMessages`().size * 2)
        val channel = ChatChannels.of(message.content().string)
        meta[Key(message)] = Meta(System.currentTimeMillis(), channel)
        val lines = access.`soul$trimmedMessages`()
        var n = 0
        while (n < lines.size && lines[n].parent() === message) n++
        if (filteredVersion == version) {
            // Keep the filtered view current without a rebuild: add this message's lines, drop what vanilla dropped
            // off its oldest end (lines go in arrival order, so those are older than its oldest line).
            if (channel == filteredTab) for (i in n - 1 downTo 0) filtered.add(0, lines[i])
            val oldest = if (lines.isEmpty()) Int.MAX_VALUE else lines[lines.size - 1].addedTime()
            while (filtered.isNotEmpty() && filtered[filtered.size - 1].addedTime() < oldest) filtered.removeAt(filtered.size - 1)
        }
        if (!cfg.general.chatTabs || channel == ChatChannels.ALL) return
        val viewing = chatOpen() && tab == channel
        if (!viewing) {
            unread[channel]++
        } else if (filteredScroll > 0) {
            // Keep a scrolled-up tab on the same lines, as vanilla does for All.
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
