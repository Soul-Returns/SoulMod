package com.soulreturns.features.cosmetics.name

import com.soulreturns.mixin.NameCosmeticChatAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Mth
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Badges in chat are part of what vanilla wraps, so a line holding badges still fits the chat width.
 * [wrapInput] gives the wrap the message with a badge glyph in front of every known badge wearer's name, and each
 * displayed line ([ChatLineText]) remembers its message and the badges it was wrapped with. When a name's look
 * changes ([NameLooks.version]), a line compares its badges the next time it is drawn and reports its message
 * ([check]); [tick] re-wraps exactly those messages in place, keeping the scroll position on the same line. The cost
 * follows the lines on screen, never the chat history, which history mods raise to thousands of messages.
 */
object ChatBadges {
    /** The message vanilla is wrapping and its badge signature, for the lines it builds right after ([line]). */
    private var wrapping: GuiMessage? = null
    private var wrappingSignature = ""

    private var checkedVersion = Int.MIN_VALUE
    /** Current badge signature of the messages checked since [checkedVersion] (by identity: messages are records). */
    private val current = IdentityHashMap<GuiMessage, String>()
    private val stale: MutableSet<GuiMessage> = Collections.newSetFromMap(IdentityHashMap())

    /** [message]'s content with its badges, for vanilla's wrap; null when it names no badge wearer (vanilla path). */
    @JvmStatic
    fun wrapInput(message: GuiMessage): Component? {
        val (content, signature) = withBadges(message.content())
        wrapping = message
        wrappingSignature = signature
        return content
    }

    /** One displayed line of [message] (vanilla builds them right after wrapping it). */
    @JvmStatic
    fun line(message: GuiMessage, line: FormattedCharSequence): FormattedCharSequence =
        ChatLineText(line, message, if (message === wrapping) wrappingSignature else "")

    /** A drawn line of [message], wrapped with [wrapped], saw the name looks move: queue a re-wrap when its badges differ now. */
    fun check(message: GuiMessage, wrapped: String) {
        val version = NameLooks.version()
        if (version != checkedVersion) {
            checkedVersion = version
            current.clear()
        }
        val now = current.getOrPut(message) { signature(message.content()) }
        if (now != wrapped) stale.add(message)
    }

    @JvmStatic
    fun tick(chat: ChatComponent) {
        if (stale.isEmpty()) return
        rewrap(chat, stale)
        stale.clear()
    }

    private fun withBadges(content: Component): Pair<Component?, String> {
        if (!NameLooks.anyBadge()) return null to ""
        val looks = NameLooks.current()
        val chars = StyledChars.of(content.visualOrderText)
        val badges = NameMatcher.tokens(chars.cps) { looks[it]?.badge }
        if (badges.isEmpty()) return null to ""
        val spans = badges.map { NameSpan(it.start, it.length, glint = null, badge = it.value) }
        return DecoratedName(DecoratedText.build(chars, spans)) to signatureOf(badges)
    }

    private fun signature(content: Component): String {
        if (!NameLooks.anyBadge()) return ""
        val looks = NameLooks.current()
        return signatureOf(NameMatcher.tokens(StyledChars.of(content.visualOrderText).cps) { looks[it]?.badge })
    }

    private fun signatureOf(badges: List<NameMatcher.Match<BadgeFont>>): String =
        badges.joinToString(",") { "${it.start}:${it.value.sha256}" }

    /** Replaces the displayed lines of [messages] with a fresh wrap, where they are ([rewrapRuns]). */
    private fun rewrap(chat: ChatComponent, messages: Set<GuiMessage>) {
        val access = chat as NameCosmeticChatAccessor
        val font = Minecraft.getInstance().font
        val width = Mth.floor(access.`soul$width`() / access.`soul$scale`())
        val newSinceScroll = access.`soul$newMessageSinceScroll`()
        val pos = rewrapRuns(access.`soul$trimmedMessages`(), access.`soul$chatScrollbarPos`(), messages, { it.parent() }) {
            wrap(it, font, width)
        }
        access.`soul$setChatScrollbarPos`(pos)
        access.`soul$setNewMessageSinceScroll`(newSinceScroll && pos > 0)
        chat.scrollChat(0)
        com.soulreturns.features.chat.SoulChat.linesChanged()
    }

    /** [message]'s lines as vanilla's `addMessageToDisplayQueue` would add them: the last line first, it ends the entry. */
    private fun wrap(message: GuiMessage, font: Font, width: Int): List<GuiMessage.Line> {
        val (content, signature) = withBadges(message.content())
        val source = if (content == null) message else GuiMessage(message.addedTime(), content, message.signature(), message.source(), message.tag())
        val split = source.splitLines(font, width)
        return List(split.size) { k ->
            val index = split.size - 1 - k
            GuiMessage.Line(message, ChatLineText(split[index], message, signature), index == split.size - 1)
        }
    }
}

/**
 * Replaces, in place, the run of [lines] (newest first, a message's lines next to each other) of every message in
 * [stale] with [wrap]'s lines and returns where the scroll position [pos] lands: the same line of the same message,
 * clamped to its new line count, so a chat scrolled up does not move (vanilla's rebuild would wrap the whole history
 * and lose the position). [wrap] runs once per stale message and the walk stops after the last one, so the cost
 * follows the stale messages and their place in the history, not its size. Messages are compared by identity.
 */
internal fun <L, M : Any> rewrapRuns(lines: MutableList<L>, pos: Int, stale: Set<M>, parent: (L) -> M, wrap: (M) -> List<L>): Int {
    val anchor = if (pos > 0) lines.getOrNull(pos)?.let(parent) else null
    val offset = if (anchor == null) 0 else pos - firstLine(lines, anchor, parent)
    var left = stale.size
    var i = 0
    while (i < lines.size && left > 0) {
        val message = parent(lines[i])
        if (message !in stale) {
            i++
            continue
        }
        var end = i + 1
        while (end < lines.size && parent(lines[end]) === message) end++
        val fresh = wrap(message)
        val run = lines.subList(i, end)
        run.clear()
        run.addAll(fresh)
        i += fresh.size
        left--
    }
    if (anchor == null) return 0
    val first = firstLine(lines, anchor, parent)
    if (first < 0) return pos
    var count = 1
    while (first + count < lines.size && parent(lines[first + count]) === anchor) count++
    return first + offset.coerceIn(0, count - 1)
}

private fun <L, M : Any> firstLine(lines: List<L>, message: M, parent: (L) -> M): Int {
    for (i in lines.indices) if (parent(lines[i]) === message) return i
    return -1
}
