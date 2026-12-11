package com.soulreturns.features.chat

import com.soulreturns.config.cfg
import com.soulreturns.mixin.NameCosmeticChatAccessor
import com.soulreturns.util.MessageDetector
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component

/**
 * Compact chat: a message repeated within `general.compactChatSeconds` of its last showing takes the place of its
 * earlier copy and reads "MESSAGE (3)". Display only: chat readers ([com.soulreturns.util.MessageHandler], other
 * mods) saw the message before `ChatComponent.addMessage`, where `ChatComponentMixin` calls [onAdd].
 * Client thread only.
 */
object CompactChat {
    private val stacker = ChatStacker<Component, GuiMessage> { removeShown(it) }
    private var chat: ChatComponent? = null

    /** A message is about to be added to [chat]: the content to show, with its counter when it repeats. */
    @JvmStatic
    fun onAdd(chat: ChatComponent, content: Component): Component {
        if (!cfg.general.compactChat) {
            stacker.skip()
            return content
        }
        val text = MessageDetector.stripColorCodes(content.string).trim()
        if (text.isEmpty()) {
            // Blank spacer lines frame messages like dividers do; stacking them would close the gaps.
            stacker.skip()
            return content
        }
        this.chat = chat
        val seen = stacker.arrive(content, ChatStacker.isDivider(text), System.currentTimeMillis(), cfg.general.compactChatSeconds * 1000L)
        if (seen < 2) return content
        return content.copy().append(Component.literal(" ($seen)").withStyle(ChatFormatting.GRAY))
    }

    /** The message [onAdd] saw entered the chat history. */
    @JvmStatic
    fun onQueued(message: GuiMessage) {
        stacker.shown(message)
    }

    @JvmStatic
    fun onCleared() {
        stacker.clear()
    }

    /** Takes [message] and its displayed lines out of the chat, keeping a scrolled-up view on the same lines. */
    private fun removeShown(message: GuiMessage) {
        val access = (chat ?: return) as NameCosmeticChatAccessor
        val all = access.`soul$allMessages`()
        for (i in all.indices) {
            if (all[i] === message) {
                all.removeAt(i)
                break
            }
        }
        val lines = access.`soul$trimmedMessages`()
        var start = 0
        while (start < lines.size && lines[start].parent() !== message) start++
        if (start == lines.size) return
        var end = start + 1
        while (end < lines.size && lines[end].parent() === message) end++
        lines.subList(start, end).clear()
        val pos = access.`soul$chatScrollbarPos`()
        if (start < pos) access.`soul$setChatScrollbarPos`(pos - (minOf(end, pos) - start))
        SoulChat.linesChanged()
    }
}

/**
 * Which earlier chat message a new one stacks onto, independent of Minecraft's types. Divider pairing ported from
 * Compacting (zlib, celeste): a divider line (`-----`) is never stacked; the lines between two dividers are a block,
 * whose first line takes the opening divider and whose last line the closing one, so a block that repeats removes
 * its earlier frame together with its earlier lines instead of leaving empty divider pairs behind.
 */
internal class ChatStacker<K : Any, M : Any>(private val remove: (M) -> Unit) {
    private class Entry<M : Any>(val divider: Boolean) {
        var shown: M? = null
        var seen = 0
        var lastSeen = 0L
        val dividers = ArrayList<Entry<M>>(2)
    }

    private val entries = HashMap<K, Entry<M>>()
    private var block: ArrayList<Entry<M>>? = null
    private var blockStarted = 0L
    private var pending: Entry<M>? = null
    private var lastPrune = 0L

    /** A message with [key] arrives at [now]: removes its earlier copy when it repeats; returns its count (1 = new). */
    fun arrive(key: K, divider: Boolean, now: Long, windowMs: Long): Int {
        if (now - lastPrune >= PRUNE_MS) {
            lastPrune = now
            entries.values.removeIf { now - it.lastSeen >= windowMs }
        }
        val entry =
            if (divider) {
                Entry(true)
            } else {
                entries[key]?.takeIf { now - it.lastSeen < windowMs } ?: Entry<M>(false).also { entries[key] = it }
            }
        frame(entry, now)
        entry.seen++
        entry.lastSeen = now
        if (entry.seen > 1) {
            entry.shown?.let(remove)
            entry.shown = null
            for (d in entry.dividers) {
                d.shown?.let(remove)
                d.shown = null
            }
            entry.dividers.clear()
        }
        pending = entry
        return entry.seen
    }

    /** The message that last [arrive]d is now in the chat as [message]. */
    fun shown(message: M) {
        pending?.shown = message
        pending = null
    }

    /** A message passes unstacked (feature off, blank line): [shown] must not attach it to the last arrival. */
    fun skip() {
        pending = null
    }

    fun clear() {
        entries.clear()
        block = null
        pending = null
    }

    private fun frame(entry: Entry<M>, now: Long) {
        // A block whose closing divider never came (a lone divider line) stops collecting.
        if (block != null && now - blockStarted > BLOCK_MS) block = null
        val open = block
        if (!entry.divider) {
            open?.add(entry)
            return
        }
        if (open == null) {
            block = arrayListOf(entry)
            blockStarted = now
            return
        }
        if (open.size >= 2) {
            open[1].dividers += open[0]
            open.last().dividers += entry
        }
        block = null
    }

    companion object {
        private const val PRUNE_MS = 10_000L
        private const val BLOCK_MS = 5_000L

        /** Only `-`, `=` or `▬`, more than five of them (Hypixel's frames). */
        fun isDivider(text: String): Boolean = text.length > 5 && text.all { it == '-' || it == '=' || it == '▬' }
    }
}
