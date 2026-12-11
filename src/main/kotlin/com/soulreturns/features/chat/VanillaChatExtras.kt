package com.soulreturns.features.chat

import com.soulreturns.config.cfg
import com.soulreturns.mixin.NameCosmeticChatAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.client.multiplayer.chat.GuiMessageTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import org.joml.Matrix3x2f
import java.util.function.Consumer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Soul's chat extras on Minecraft's own chat (Soul chat off; spec `mocks/chat/`, design "Minecraft chat"): a
 * vanilla-styled tab row above the open chat (All, Guild, Party, Messages while `general.chatTabs` is on, unread as a
 * yellow `(n)`) with the Chat settings cog at its right end, the `HH:mm` column (`general.chatTimestamps`), and the
 * right-click copy flash ([ChatCopy]). Tabs, unread counts and the channel tab's own scroll are [SoulChat]'s.
 *
 * Hooked into vanilla's one chat walk, `ChatComponent.extractRenderState(ChatGraphicsAccess, …)`, which draws the
 * closed and the open chat and finds the clicked text (`ChatComponentMixin`): in an open channel tab its reads of
 * `trimmedMessages` and `chatScrollbarPos` answer the tab's lines and scroll ([lines], [scroll]), and with stamps or a
 * flash its graphics access is wrapped ([Wrapped]): the whole chat moves right by the stamp column, the line
 * backgrounds grow left over it, and the stamp goes in front of each message's first line. Because the shift is in the
 * pose, hovers, clicks and other mods' captures of the text follow it. The chat thus grows to the right instead of
 * wrapping narrower. The tab row is drawn after the chat in `ChatScreen` ([drawOpen]) and clicked through
 * `ChatScreen.mouseClicked` ([clickTab]).
 */
object VanillaChatExtras {
    private const val TAB_H = 11
    private const val TAB_PAD = 4
    private const val TAB_GAP = 1
    private const val STAMP_GAP = 7
    /** Minecraft's font has no proper cog glyph (`⚙` reads as a sun), so the button says what it opens. */
    private const val COG = "Settings"
    private const val FLASH_RGB = 0x3B82F6
    private val STAMP_STYLE: Style = Style.EMPTY.withColor(0xAAAAAA)
    private val LABEL_STYLE: Style = Style.EMPTY.withColor(0x55FFFF)
    private val COG_TIP: Component = Component.literal("Chat settings")

    private fun chat(): ChatComponent = Minecraft.getInstance().gui.hud.chat

    private fun stampWidth(font: Font): Int = font.width("00:00") + STAMP_GAP

    /** Vanilla's line height and the distance from a line's bottom to its text top, for its line spacing option. */
    private fun entryHeight(spacing: Double): Int = (9.0 * (spacing + 1.0)).toInt()

    private fun bottomToText(spacing: Double): Int = (8.0 * (spacing + 1.0) - 4.0 * spacing).roundToInt()

    // ---------------------------------------------------------------- vanilla's chat walk

    /** The open channel tab's lines while vanilla walks them; null = vanilla's own. */
    private var filtered: List<GuiMessage.Line>? = null
    private var filteredScroll = 0

    /**
     * Start of vanilla's chat walk in [mode]: switches its lines to the open channel tab's, and answers the access to
     * walk with (wrapped when stamps or a copy flash show). Nothing changes while the Soul chat is on.
     */
    fun begin(chat: ChatComponent, access: ChatComponent.ChatGraphicsAccess, mode: ChatComponent.DisplayMode): ChatComponent.ChatGraphicsAccess {
        filtered = null
        if (SoulChat.enabled()) return access
        val acc = chat as NameCosmeticChatAccessor
        val focused = mode.foreground
        var lines: List<GuiMessage.Line> = acc.`soul$trimmedMessages`()
        var scroll = acc.`soul$chatScrollbarPos`()
        if (focused && SoulChat.activeTab() != ChatChannels.ALL) {
            lines = SoulChat.lines(chat)
            scroll = SoulChat.scroll(chat)
            filtered = lines
            filteredScroll = scroll
        }
        val stamps = SoulChat.stampsShown(focused)
        val flash = if (focused) ChatCopy.progress() else -1f
        if (!stamps && flash < 0f) return access
        val mc = Minecraft.getInstance()
        val spacing = mc.options.chatLineSpacing().get()
        Wrapped.reset(
            access, mc.font, lines, scroll, chat.linesPerPage,
            if (stamps) stampWidth(mc.font) else 0,
            ceil(acc.`soul$width`() / acc.`soul$scale`()).toInt(),
            entryHeight(spacing), bottomToText(spacing), flash,
        )
        return Wrapped
    }

    /** End of vanilla's chat walk. */
    fun end() {
        filtered = null
        Wrapped.release()
    }

    /** What vanilla's walk reads as `trimmedMessages`. */
    fun lines(vanilla: List<GuiMessage.Line>): List<GuiMessage.Line> = filtered ?: vanilla

    /** What vanilla's walk reads as `chatScrollbarPos`. */
    fun scroll(vanilla: Int): Int = if (filtered != null) filteredScroll else vanilla

    /** Vanilla's chat access with the stamp column and the copy flash; reused, one walk at a time. */
    private object Wrapped : ChatComponent.ChatGraphicsAccess {
        private var delegate: ChatComponent.ChatGraphicsAccess? = null
        private lateinit var font: Font
        private var lines: List<GuiMessage.Line> = emptyList()
        private var scroll = 0
        private var cursor = 0
        private var stampW = 0
        private var maxWidth = 0
        private var entryHeight = 9
        private var bottomToText = 8
        private var flash = -1f
        private var shifted = false
        private val saved = Matrix3x2f()

        fun reset(
            access: ChatComponent.ChatGraphicsAccess, font: Font, lines: List<GuiMessage.Line>, scroll: Int, perPage: Int,
            stampW: Int, maxWidth: Int, entryHeight: Int, bottomToText: Int, flash: Float,
        ) {
            delegate = access
            this.font = font
            this.lines = lines
            this.scroll = scroll
            this.stampW = stampW
            this.maxWidth = maxWidth
            this.entryHeight = entryHeight
            this.bottomToText = bottomToText
            this.flash = flash
            shifted = false
            // Vanilla hands the page's lines over oldest first: index scroll + count - 1 down to scroll.
            cursor = scroll + minOf(lines.size - scroll, perPage) - 1
        }

        fun release() {
            delegate = null
            lines = emptyList()
        }

        /** Index in [lines] of the line vanilla draws as [message]; -1 for its own extra lines (queue, restriction). */
        private fun find(message: FormattedCharSequence): Int {
            var j = cursor
            while (j >= scroll && j >= 0) {
                if (j < lines.size && lines[j].content() === message) {
                    cursor = j - 1
                    return j
                }
                j--
            }
            return -1
        }

        override fun updatePose(updater: Consumer<Matrix3x2f>) {
            val d = delegate ?: return
            if (shifted || stampW == 0) {
                d.updatePose(updater)
                return
            }
            // Vanilla's first pose step (chat scale, 4 px indent): everything after it moves right by the stamps.
            shifted = true
            val shift = stampW.toFloat()
            d.updatePose { m ->
                updater.accept(m)
                m.translate(shift, 0f)
            }
        }

        override fun fill(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
            // Backgrounds start left of the text (scrollbar and the rest do not): they take in the stamp column.
            delegate?.fill(if (x0 < 0) x0 - stampW else x0, y0, x1, y1, color)
        }

        override fun handleMessage(textTop: Int, opacity: Float, message: FormattedCharSequence): Boolean {
            val d = delegate ?: return false
            val index = find(message)
            val line = if (index >= 0) lines[index] else null
            if (line != null && flash >= 0f && ChatCopy.flashes(line)) {
                val bottom = textTop + bottomToText
                d.fill(-4 - stampW, bottom - entryHeight, maxWidth + 8, bottom, ARGB.color(ChatCopy.backgroundAlpha(flash), FLASH_RGB))
            }
            val hovered = d.handleMessage(textTop, opacity, message)
            if (line != null) {
                // The stamp goes on a message's first line; vanilla keeps a message's lines together, newest first.
                if (stampW > 0 && (index + 1 >= lines.size || lines[index + 1].parent() !== line.parent())) {
                    drawAt(d, -stampW, textTop, opacity, FormattedCharSequence.forward(SoulChat.stamp(line.parent()), STAMP_STYLE))
                }
                if (flash >= 0f && ChatCopy.labelled(line)) {
                    val label = ChatCopy.label
                    drawAt(d, maxWidth - font.width(label), textTop, opacity * ChatCopy.labelAlpha(flash), FormattedCharSequence.forward(label, LABEL_STYLE))
                }
            }
            return hovered
        }

        private fun drawAt(d: ChatComponent.ChatGraphicsAccess, x: Int, textTop: Int, opacity: Float, text: FormattedCharSequence) {
            d.updatePose { m ->
                saved.set(m)
                m.translate(x.toFloat(), 0f)
            }
            d.handleMessage(textTop, opacity, text)
            d.updatePose { m -> m.set(saved) }
        }

        override fun handleTag(x0: Int, y0: Int, x1: Int, y1: Int, opacity: Float, tag: GuiMessageTag) {
            // The tag bar stays on the chat's left edge.
            delegate?.handleTag(x0 - stampW, y0, x1 - stampW, y1, opacity, tag)
        }

        override fun handleTagIcon(left: Int, bottom: Int, forceVisible: Boolean, tag: GuiMessageTag, icon: GuiMessageTag.Icon) {
            delegate?.handleTagIcon(left, bottom, forceVisible, tag, icon)
        }
    }

    // ---------------------------------------------------------------- the open chat's layout

    // Vanilla's open chat this frame, in its own units (GUI px / chat scale; x from the screen's left edge).
    private var scale = 1f
    private var chatBottom = 0
    private var lineH = 9
    private var right = 0
    private var shown: List<GuiMessage.Line> = emptyList()
    private var shownScroll = 0
    private var count = 0

    private fun measure(chat: ChatComponent) {
        val mc = Minecraft.getInstance()
        val acc = chat as NameCosmeticChatAccessor
        scale = acc.`soul$scale`().toFloat()
        chatBottom = floor((mc.window.guiScaledHeight - 40) / scale).toInt()
        lineH = entryHeight(mc.options.chatLineSpacing().get())
        val stampW = if (SoulChat.stampsShown(true)) stampWidth(mc.font) else 0
        // Vanilla's line background runs from 0 to maxWidth + 12 (4 px indent, 8 px past the text), then the stamps.
        right = ceil(acc.`soul$width`() / scale).toInt() + 12 + stampW
        shown = SoulChat.lines(chat)
        shownScroll = SoulChat.scroll(chat)
        count = minOf(shown.size - shownScroll, chat.linesPerPage).coerceAtLeast(0)
    }

    /** The open chat's line at GUI ([guiX], [guiY]), or null. */
    fun lineAt(guiX: Double, guiY: Double): GuiMessage.Line? {
        measure(chat())
        val lx = guiX / scale
        val ly = guiY / scale
        if (ly >= chatBottom || lx < 0 || lx >= right) return null
        val i = floor((chatBottom - ly) / lineH).toInt()
        if (i < 0 || i >= count) return null
        return shown[shownScroll + i]
    }

    // ---------------------------------------------------------------- tab row

    /** Last frame's tab and cog boxes in GUI px (x0, y0, x1, y1); empty when not drawn. */
    private val tabs = Array(ChatChannels.LABELS.size) { FloatArray(4) }
    private val cog = FloatArray(4)

    /** A chat screen opened: no boxes until its first frame. */
    fun forget() {
        for (r in tabs) r.fill(0f)
        cog.fill(0f)
    }

    private fun box(r: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int) {
        r[0] = x0 * scale
        r[1] = y0 * scale
        r[2] = x1 * scale
        r[3] = y1 * scale
    }

    private fun within(r: FloatArray, x: Double, y: Double): Boolean = x >= r[0] && x < r[2] && y >= r[1] && y < r[3]

    /** The tab row above the open chat (Soul chat off): tabs while `general.chatTabs` is on, the cog always. */
    fun drawOpen(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (SoulChat.enabled()) return
        val mc = Minecraft.getInstance()
        val chat = chat()
        measure(chat)
        val font = mc.font
        val restricted = mc.player?.chatAbilities()?.hasAnyRestrictions() == true
        val top = chatBottom - (count + if (restricted) 1 else 0) * lineH
        val y1 = top - 1
        val y0 = y1 - TAB_H
        val textY = y0 + 2
        val bg = (mc.options.textBackgroundOpacity().get() / 0.5).toFloat().coerceIn(0f, 2f)
        val opacity = (mc.options.chatOpacity().get() * 0.9 + 0.1).toFloat()
        val lmx = mouseX / scale
        val lmy = mouseY / scale
        fun over(x0: Int, x1: Int) = lmx >= x0 && lmx < x1 && lmy >= y0 && lmy < y1

        g.pose().pushMatrix()
        g.pose().scale(scale, scale)
        forget()
        if (cfg.general.chatTabs) {
            var x = 0
            for (channel in ChatChannels.LABELS.indices) {
                val label = ChatChannels.LABELS[channel]
                val on = channel == SoulChat.tab
                val n = SoulChat.unread(channel)
                val unread = if (n > 0 && !on) " ($n)" else ""
                val w = font.width(label) + font.width(unread) + 2 * TAB_PAD
                val hover = over(x, x + w)
                g.fill(x, y0, x + w, y1, ARGB.black((if (on) 0.5f else if (hover) 0.6f else 0.35f) * bg))
                if (on) g.fill(x, y0, x + w, y0 + 1, ARGB.color(opacity, 0xFFFFFF))
                g.text(font, label, x + TAB_PAD, textY, ARGB.color(opacity, if (on || hover) 0xFFFFFF else 0xAAAAAA), true)
                if (unread.isNotEmpty()) g.text(font, unread, x + TAB_PAD + font.width(label), textY, ARGB.color(opacity, 0xFFFF55), true)
                box(tabs[channel], x, y0, x + w, y1)
                x += w + TAB_GAP
            }
        }
        val cw = font.width(COG) + 2 * TAB_PAD
        val cx0 = right - cw
        val hover = over(cx0, right)
        g.fill(cx0, y0, right, y1, ARGB.black((if (hover) 0.6f else 0.35f) * bg))
        g.text(font, COG, cx0 + TAB_PAD, textY, ARGB.color(opacity, if (hover) 0xFFFFFF else 0xAAAAAA), true)
        box(cog, cx0, y0, right, y1)
        g.pose().popMatrix()
        if (hover) g.setTooltipForNextFrame(font, COG_TIP, mouseX, mouseY)
    }

    /** A left click on a tab selects it, on the cog opens Chat settings; true = handled. GUI px. */
    fun clickTab(guiX: Double, guiY: Double): Boolean {
        for (channel in tabs.indices) {
            if (within(tabs[channel], guiX, guiY)) {
                SoulChat.select(chat(), channel)
                return true
            }
        }
        if (within(cog, guiX, guiY)) {
            ChatSettingsScreen.open()
            return true
        }
        return false
    }
}
