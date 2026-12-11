package com.soulreturns.features.chat

import com.mojang.blaze3d.platform.cursor.CursorTypes
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.Theme
import com.soulreturns.config.gui.render.MsdfFonts
import com.soulreturns.config.gui.render.SoulPanel
import com.soulreturns.config.gui.render.Shapes
import com.soulreturns.config.gui.render.SoulRichText
import com.soulreturns.config.gui.render.SoulText
import com.soulreturns.mixin.EditBoxAccessor
import com.soulreturns.mixin.NameCosmeticChatAccessor
import com.soulreturns.ui.SoulUi
import com.soulreturns.ui.hud.movable.HudLayouts
import com.soulreturns.ui.hud.movable.HudTransform
import com.soulreturns.ui.hud.movable.MovableHud
import com.soulreturns.ui.hud.SoulHud
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.StringSplitter
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.TextCursorUtils
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Util
import org.joml.Matrix3x2f
import java.util.Optional
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The chat drawn with Soul UI instead of vanilla's (`general.soulChat`, S-92; spec `mocks/chat/`, design "Soul chat",
 * scenes Playing and Chat open).
 *
 * - **Closed**: vanilla's newest lines (its unfocused chat height) on a rounded card that shrinks to the lines still
 *   showing; each line fades like vanilla's (10 s, out over the last second), no card once none shows.
 * - **Open** (`ChatScreen`): vanilla's focused page of the shown tab ([SoulChat]) in the card, scrollable. Folder
 *   tabs sit on the card's top edge (All, Guild, Party, Messages while `general.chatTabs` is on; unread as an accent
 *   badge), the selected one joined to the card, and the Chat settings cog at the right end, shown with tabs off too.
 *   The chat input sits 3 px under the card at its width, drawn as a Soul text field; vanilla's `EditBox` stays the
 *   model, so history, command suggestions and other mods' input hooks keep working (`ChatInputMixin` maps its clicks
 *   and screen positions to this layout, `ChatSuggestionsMixin` puts the suggestions above it).
 * - **Timestamps** (`general.chatTimestamps`: while open, always or off) get their own column in front of each
 *   message. Lines wrap at the same width open and closed, so the column and the open card's wider padding make the
 *   card grow away from its anchor ([ChatLayout.left]) instead of wrapping narrower.
 * - **Copy**: right click a line ([ChatCopy]); the copied lines flash.
 *
 * What is drawn is vanilla's own message list (`ChatComponent.trimmedMessages`, wrapped at this card's line width),
 * so other mods' edits to lines, the visibility filter and the cosmetics in chat show as they do in vanilla. Clicks
 * and hovers on the lines go through vanilla's handling with the style under the cursor here (`ChatScreenMixin`).
 *
 * The box the Move GUI places is the closed card at its tallest; the card grows up from its bottom, and with the chat
 * open the input takes the bottom and the card stands above it.
 */
object ChatHud : MovableHud("chat", "Chat", "general") {
    // Text matches the other Soul HUDs (scoreboard: 10 px on 13 px lines), not the mock's 14 px.
    private const val SIZE = 10f
    private const val LINE_H = 13
    private const val LINE_PAD = 4
    private const val STAMP_SIZE = 9f
    private const val STAMP_GAP = 6

    private const val CLOSED_PAD_X = 4
    private const val CLOSED_PAD_Y = 4
    private const val CLOSED_RADIUS = 8f
    private const val CLOSED_CHROME = 2 * (1 + CLOSED_PAD_Y)

    private const val OPEN_PAD = 8
    private const val OPEN_RADIUS = 10f
    private const val CARD_CHROME = 2 * (1 + OPEN_PAD)

    /** Folder tabs: 1 px border and an 18 px row above the card, plus 1 px over the card's top border. */
    private const val TAB_H = 20
    private const val TAB_PAD = 10
    private const val TAB_SIZE = 10f
    private const val TAB_RADIUS = 6f
    private const val TAB_ACCENT_H = 2
    private const val COG_W = 24
    private const val COG_SIZE = 10f
    private const val BADGE_SIZE = 9f
    private const val BADGE_H = 11
    private const val BADGE_PAD = 4
    private const val BADGE_GAP = 5

    /** Corner bits of the open card and the tabs ([SoulPanel.draw]): square where they meet. */
    private const val TOP_CORNERS = 0b0011

    private const val INPUT_GAP = 3
    private const val INPUT_H = 15
    private const val INPUT_INSET = 6
    private const val INPUT_SIZE = 10f

    private const val FLASH_LABEL_SIZE = 9f

    /** Right of the text: line padding, card padding and border; the scrollbar runs inside the card padding. */
    private const val RIGHT_CHROME = LINE_PAD + OPEN_PAD + 1

    /** The open card stays this far (Soul px) below the top of the screen. */
    private const val TOP_MARGIN = 4f

    const val MIN_WIDTH = 200
    const val MAX_WIDTH = 1000

    private val CLOSED_FILL = 0xB80E1016.toInt()
    private val CLOSED_RING = 0x14FFFFFF
    private val OPEN_FILL = 0xD10E1016.toInt()
    private val OPEN_RING = 0x1AFFFFFF
    private val TAB_FILL = 0x8C0E1016.toInt()
    private val TAB_FILL_HOVER = 0xB30E1016.toInt()
    private val TAB_RING = 0x0FFFFFFF
    private val TAB_HOVER_TEXT = 0xFFDDDDDD.toInt()
    private val STAMP_COLOR = 0xFF777777.toInt()
    private val SCROLL_THUMB = 0x55FFFFFF
    private const val HOVER_FILL = 0x0DFFFFFF
    private val SUGGESTION_COLOR = 0xFF808080.toInt()
    private const val PLACEHOLDER = "Message (/ for commands)"
    private const val EMPTY_TAB = "No messages yet"
    private val COG_TIP: Component = Component.literal("Chat settings")

    /** Vanilla's prompt above the lines while chat is restricted (visibility option, server or account rules). */
    private val RESTRICTED: Component by lazy {
        Component.translatable("chat_screen.restricted").withStyle(
            Style.EMPTY.withColor(ChatFormatting.RED).withUnderlined(true)
                .withClickEvent(ClickEvent.Custom(ChatComponent.GO_TO_RESTRICTIONS_SCREEN, Optional.empty())),
        )
    }

    /** The mock's lines, for the Move GUI. */
    private val SAMPLE: List<List<SoulRichText.Span>> by lazy {
        listOf(
            "§aYour §6Pigman Sword §aability was used §7(-150 Mana)",
            "§9Party §8> §b[MVP§c+§b] Kaeso§f: GG, warping out",
            "§6§lRARE DROP! §5Shard of the Shredded §b(+312% Magic Find)",
            "§2Guild > §6[MVP§c++§6] Soul §e[GM]§f: meow",
            "§dFrom §b[MVP§d+§b] Kaeso§7: you around? need a mage",
            "§aYou sold §fEnchanted Mithril §8x64 §afor §6312,640 coins§a!",
            "§9Party §8> §a[VIP] Lumi§f: ready",
            "§e[NPC] Kat§f: Your §5Golden Dragon §fis now ready!",
        ).map { SoulRichText.spans(Component.literal(it)) }
    }

    fun register() {
        SoulHud.showVanillaWhen(VanillaHudElements.CHAT) { !SoulChat.enabled() }
        SoulChat.register()
    }

    // ---------------------------------------------------------------- MovableHud

    override val foreground: Boolean get() = true

    override fun isEnabled(): Boolean = SoulChat.enabled() && !SoulChat.chatOpen() && closedLines() > 0

    /** Placed whenever it is on, also with no line showing: the open chat and anything linked to it use the box. */
    override fun isDrawn(): Boolean = SoulChat.enabled()

    override fun configuredOn(): Boolean = SoulChat.enabled()

    override fun settingsScreen(parent: Screen?): Screen = ChatSettingsScreen.create(parent)

    override fun readTransform(): HudTransform = cfg.general.chatTransform

    override fun writeTransform(transform: HudTransform) {
        ConfigManager.update { copy(general = general.copy(chatTransform = transform)) }
    }

    override fun defaultTransform(): HudTransform = SoulConfig().general.chatTransform

    private fun width(): Int = cfg.general.chatWidth.coerceIn(MIN_WIDTH, MAX_WIDTH)

    /** The closed card at its tallest: vanilla's unfocused chat height in lines. */
    private fun boxHeight(): Int = CLOSED_CHROME + LINE_H * vanillaLines(focused = false)

    /** Width a line wraps at, open and closed alike: the closed card at [width] less its padding and border. */
    private fun lineWidth(): Int = width() - 2 * (1 + CLOSED_PAD_X + LINE_PAD)

    /** The timestamp column, open or closed; 0 while stamps do not show there. */
    private fun stampColumn(open: Boolean, fc: Int): Int = if (SoulChat.stampsShown(open)) stampWidth(fc) else 0

    /** The closed card: the lines, its padding and, with stamps always on, their column. */
    private fun closedWidth(fc: Int): Int = width() + stampColumn(false, fc)

    /** The open card and input: the same line width with the open card's padding and the stamp column. */
    private fun openWidth(fc: Int): Int = lineWidth() + (1 + OPEN_PAD + LINE_PAD) + RIGHT_CHROME + stampColumn(true, fc)

    override fun contentSize(preview: Boolean): Pair<Int, Int> = closedWidth(fontChoiceIndex()) to boxHeight()

    override fun drawContent(g: GuiGraphicsExtractor, preview: Boolean) {
        if (preview) drawPreview(g) else drawClosed(g)
    }

    // ---------------------------------------------------------------- vanilla's chat settings

    private fun vanillaLines(focused: Boolean): Int {
        val o = Minecraft.getInstance().options
        val pct = if (focused) o.chatHeightFocused().get() else o.chatHeightUnfocused().get()
        val lineH = (9.0 * (o.chatLineSpacing().get() + 1.0)).toInt().coerceAtLeast(1)
        return (ChatComponent.getHeight(pct) / lineH).coerceAtLeast(1)
    }

    /** Vanilla's chat text opacity (0.1..1). */
    private fun textOpacity(): Float = (Minecraft.getInstance().options.chatOpacity().get() * 0.9 + 0.1).toFloat()

    /** Vanilla's text background opacity, relative to its default 0.5 (0 = no card fill). */
    private fun backgroundFactor(): Float = (Minecraft.getInstance().options.textBackgroundOpacity().get() / 0.5).toFloat().coerceIn(0f, 2f)

    /** Vanilla's fade: full for 9 s, out over the 10th (ticks since the line was added). */
    private fun lineAlpha(ticks: Int, line: GuiMessage.Line): Float {
        val t = ((1.0 - (ticks - line.addedTime()) / 200.0) * 10.0).coerceIn(0.0, 1.0)
        return (t * t).toFloat()
    }

    private fun alpha(color: Int, mul: Float): Int =
        (((color ushr 24) * mul).roundToInt().coerceIn(0, 255) shl 24) or (color and 0xFFFFFF)

    private fun chat(): ChatComponent = Minecraft.getInstance().gui.hud.chat

    // ---------------------------------------------------------------- fonts and wrap width

    private fun plain(text: String) = SoulRichText.Span(text, null, false, false, false)

    private fun textWidth(text: String, size: Float, fc: Int, bold: Boolean = false): Float =
        if (text.isEmpty()) 0f else SoulRichText.width(listOf(plain(text)), size, fc, bold).toFloat()

    /** Top of a text line at [size] whose capitals are centered on [cy]. */
    private fun textTop(cy: Float, size: Float, fc: Int): Int {
        val off = if (fc == MsdfFonts.MINECRAFT) size / 8f * 4f else MsdfFonts.regularFor(fc).centerOffsetPx(size)
        return (cy - off).roundToInt()
    }

    private fun stampWidth(fc: Int): Int = ceil(textWidth("00:00", STAMP_SIZE, fc)).toInt() + STAMP_GAP

    /**
     * What `ChatComponent.getWidth` answers while the chat is on: the card's line width in Soul px ([lineWidth], the
     * same open and closed, timestamps never taken off it), times vanilla's chat scale (vanilla divides it out again).
     * Vanilla wraps its lines to it with [splitter], so they fit this card in this card's font.
     */
    fun wrapWidth(chatScale: Double): Int = floor(lineWidth().coerceAtLeast(40) * chatScale).toInt()

    /** Set by `ChatWrapMixin` while vanilla wraps a chat message with the Soul chat on: [splitter] measures it. */
    @JvmField
    var wrapping = false

    /** Vanilla's line splitter with this card's text widths (Soul px at [SIZE]; what the MSDF fonts lack, vanilla's). */
    val splitter = StringSplitter { cp, style -> advance(cp, style) }

    private fun advance(cp: Int, style: Style): Float {
        val fc = fontChoiceIndex()
        val regular = MsdfFonts.regularFor(fc)
        if (fc == MsdfFonts.MINECRAFT || !regular.loaded || style.font != FontDescription.DEFAULT || !regular.covers(cp)) {
            return Minecraft.getInstance().font.width(FormattedCharSequence.codepoint(cp, style)) * SIZE / 8f
        }
        val font = if (style.isBold || boldFont()) MsdfFonts.semiboldFor(fc) else regular
        return font.advancePx(cp, SIZE)
    }

    /** What [splitter]'s widths depend on besides the width: a change re-wraps the chat ([SoulChat]). */
    fun wrapFontKey(): Int = fontChoiceIndex() * 2 + if (boldFont()) 1 else 0

    // ---------------------------------------------------------------- closed

    /** Lines showing in the closed chat: the newest of vanilla's unfocused page not faded out. */
    private fun closedLines(): Int {
        val lines = (chat() as NameCosmeticChatAccessor).`soul$trimmedMessages`()
        val ticks = Minecraft.getInstance().gui.hud.guiTicks
        val max = minOf(lines.size, vanillaLines(focused = false))
        var k = 0
        while (k < max && lineAlpha(ticks, lines[k]) > 1e-5f) k++
        return k
    }

    /**
     * Draws one displayed line between [textX] and [textRight]: a Hypixel divider as a rule across that width, a line of
     * a message Hypixel centered with spaces (its padding fits Minecraft's chat, not this card) centered, any other
     * line as is. Returns where its text starts and the spans drawn there, for hovers and clicks.
     */
    private fun drawLine(
        g: GuiGraphicsExtractor, line: GuiMessage.Line, spans: List<SoulRichText.Span>, textX: Int, textRight: Int, y: Int, midY: Float,
        alpha: Int, fc: Int, shadow: Boolean, bold: Boolean, scissor: ScreenRectangle,
    ): Pair<Int, List<SoulRichText.Span>> {
        val plain = if (spans.size == 1) spans[0].text else spans.joinToString("") { it.text }
        val shape = cfg.general.chatCenter
        if (shape && ChatLayout.isDivider(plain)) {
            val rgb = spans.firstOrNull { it.text.isNotBlank() }?.color ?: 0xFFFFFF
            val ry = floor(midY).toInt()
            g.fill(textX, ry, textRight, ry + 1, (alpha.coerceIn(0, 255) shl 24) or (rgb and 0xFFFFFF))
            return textX to emptyList()
        }
        if (!shape || !SoulChat.centered(line.parent())) {
            SoulRichText.draw(g, spans, textX, y, SIZE, -1, alpha, fc, shadow, bold, scissor)
            return textX to spans
        }
        val trimmed = trimStart(spans)
        val w = SoulRichText.width(trimmed, SIZE, fc, bold)
        val x = textX + ((textRight - textX - w) / 2).coerceAtLeast(0)
        SoulRichText.draw(g, trimmed, x, y, SIZE, -1, alpha, fc, shadow, bold, scissor)
        return x to trimmed
    }

    private fun trimStart(spans: List<SoulRichText.Span>): List<SoulRichText.Span> {
        for (i in spans.indices) {
            val s = spans[i]
            val text = s.text.trimStart()
            if (text.isEmpty()) continue
            if (text.length == s.text.length) return spans.subList(i, spans.size)
            return listOf(SoulRichText.Span(text, s.color, s.bold, s.underline, s.strikethrough, s.style)) + spans.subList(i + 1, spans.size)
        }
        return emptyList()
    }

    private fun drawClosed(g: GuiGraphicsExtractor) {
        val k = closedLines()
        if (k == 0) return
        val lines = (chat() as NameCosmeticChatAccessor).`soul$trimmedMessages`()
        val ticks = Minecraft.getInstance().gui.hud.guiTicks
        val (w, h) = contentSize(false)
        // The card follows the oldest line out as it fades, and itself fades with the newest one.
        val cardAlpha = lineAlpha(ticks, lines[0])
        val oldest = lineAlpha(ticks, lines[k - 1])
        val top = h - CLOSED_CHROME - LINE_H * (k - 1) - ceil(LINE_H * oldest).toInt()
        val bg = backgroundFactor()
        SoulPanel.draw(g, 0, top, w, h, CLOSED_RADIUS, alpha(CLOSED_FILL, cardAlpha * bg), alpha(CLOSED_RING, cardAlpha * bg.coerceAtMost(1f)))
        val fc = fontChoiceIndex()
        val bold = boldFont()
        val shadow = textShadow()
        val opacity = textOpacity()
        val stampX = 1 + CLOSED_PAD_X + LINE_PAD
        val textX = stampX + stampColumn(false, fc)
        val scissor = clip(g, 1, top + 1, w - 1, h - 1)
        for (i in 0 until k) {
            val rowY1 = h - 1 - CLOSED_PAD_Y - i * LINE_H
            val y = textTop(rowY1 - LINE_H / 2f, SIZE, fc)
            val a = (255f * lineAlpha(ticks, lines[i]) * opacity).roundToInt()
            drawLine(g, lines[i], SoulRichText.spans(lines[i].content()), textX, w - 1 - CLOSED_PAD_X - LINE_PAD, y, rowY1 - LINE_H / 2f, a, fc, shadow, bold, scissor)
            if (textX > stampX && (i + 1 >= lines.size || lines[i + 1].parent() !== lines[i].parent())) {
                drawStamp(g, lines[i].parent(), stampX, y, alpha(STAMP_COLOR, a / 255f), fc, scissor)
            }
        }
        g.disableScissor()
    }

    private fun drawPreview(g: GuiGraphicsExtractor) {
        val (w, h) = contentSize(true)
        SoulPanel.draw(g, 0, 0, w, h, CLOSED_RADIUS, alpha(CLOSED_FILL, backgroundFactor()), CLOSED_RING)
        val fc = fontChoiceIndex()
        val scissor = clip(g, 1, 1, w - 1, h - 1)
        val rows = minOf(SAMPLE.size, (h - CLOSED_CHROME) / LINE_H)
        for (i in 0 until rows) {
            val rowY1 = h - 1 - CLOSED_PAD_Y - i * LINE_H
            SoulRichText.draw(g, SAMPLE[i], 1 + CLOSED_PAD_X + LINE_PAD, textTop(rowY1 - LINE_H / 2f, SIZE, fc), SIZE, -1, 255, fc, textShadow(), boldFont(), scissor)
        }
        g.disableScissor()
    }

    /** GL scissor for vanilla text plus the same rect for MSDF text (which ignores it), both under the current pose. */
    private fun clip(g: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int): ScreenRectangle {
        g.enableScissor(x0, y0, x1, y1)
        return ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(Matrix3x2f(g.pose()))
    }

    // ---------------------------------------------------------------- open

    /** Where the HUD box is this frame: Soul px position, HUD scale and `SoulUi.factor()` (GUI px per Soul px). */
    private class Frame(val x0: Float, val y0: Float, val scale: Float, val factor: Float) {
        fun localX(guiX: Double): Float = ((guiX / factor - x0) / scale).toFloat()

        fun localY(guiY: Double): Float = ((guiY / factor - y0) / scale).toFloat()

        fun guiX(localX: Float): Float = (x0 + localX * scale) * factor

        fun guiY(localY: Float): Float = (y0 + localY * scale) * factor
    }

    private class Row(val y0: Int, val x: Int, val spans: List<SoulRichText.Span>, val line: GuiMessage.Line?)

    /** Last open frame's layout: clicks and the input's positions between frames use it. */
    private var frame: Frame? = null

    /** Tab and cog boxes in box-local Soul px (x0, y0, x1, y1); empty when not drawn. */
    private val tabs = Array(ChatChannels.LABELS.size) { FloatArray(4) }
    private val cog = FloatArray(4)
    private val rows = ArrayList<Row>()

    /** The open card's (and input's) left and right edge in box-local Soul px ([placeCard]). */
    private var cardX0 = 0
    private var cardX1 = 0

    /** The input's horizontal scroll in Soul px (the caret stays in view). */
    private var inputScroll = 0f

    private fun frameNow(): Frame? {
        val box = HudLayouts.live().box(id) ?: return null
        return Frame(box.x0, box.y0, readTransform().scale, SoulUi.factor())
    }

    private fun currentFrame(): Frame? = frame ?: frameNow()

    /**
     * A chat screen opened (or resized), either chat: the open tab is read. With the Soul chat, the input's place in
     * GUI px for vanilla's hit tests and a fresh layout for the positions asked before its first frame (command
     * suggestions). Called at `ChatScreen.init`.
     */
    fun onChatInit(screen: ChatScreen) {
        SoulChat.opened()
        VanillaChatExtras.forget()
        if (!SoulChat.enabled()) return
        val fr = frameNow() ?: return
        frame = fr
        rows.clear()
        for (r in tabs) r.fill(0f)
        cog.fill(0f)
        placeInput(screen.input, fr)
    }

    /** The open card is wider than the box (padding, stamps): it grows away from the box's anchor, kept on screen. */
    private fun placeCard(fr: Frame, fc: Int) {
        val width = openWidth(fc)
        val screenW = Minecraft.getInstance().window.guiScaledWidth / fr.factor
        cardX0 = ChatLayout.left(readTransform().hAnchor, closedWidth(fc), width, -fr.x0 / fr.scale, (screenW - fr.x0) / fr.scale)
        cardX1 = cardX0 + width
    }

    private fun placeInput(input: EditBox, fr: Frame) {
        placeCard(fr, fontChoiceIndex())
        val h = boxHeight().toFloat()
        val x = floor(fr.guiX(cardX0.toFloat())).toInt()
        val y = floor(fr.guiY(h - INPUT_H)).toInt()
        input.x = x
        input.y = y
        input.setWidth((ceil(fr.guiX(cardX1.toFloat())).toInt() - x).coerceAtLeast(1))
        input.setHeight((ceil(fr.guiY(h)).toInt() - y).coerceAtLeast(1))
    }

    fun drawOpen(g: GuiGraphicsExtractor, screen: ChatScreen, mouseX: Int, mouseY: Int) {
        val fr = frameNow() ?: return
        frame = fr
        placeInput(screen.input, fr)
        val mc = Minecraft.getInstance()
        val chat = chat()
        val x0 = cardX0
        val x1 = cardX1
        val h = boxHeight()
        val lx = fr.localX(mouseX.toDouble())
        val ly = fr.localY(mouseY.toDouble())
        val fc = fontChoiceIndex()
        val bold = boldFont()
        val shadow = textShadow()

        g.pose().pushMatrix()
        g.pose().scale(fr.factor, fr.factor)
        g.pose().translate(fr.x0, fr.y0)
        g.pose().scale(fr.scale, fr.scale)

        val inputY0 = h - INPUT_H
        val cardY1 = inputY0 - INPUT_GAP
        val restricted = mc.player?.chatAbilities()?.hasAnyRestrictions() == true
        val lines = SoulChat.lines(chat)
        val scroll = SoulChat.scroll(chat).coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        val minTop = (TOP_MARGIN - fr.y0) / fr.scale
        val fit = floor((cardY1 - CARD_CHROME - (TAB_H - 1) - minTop) / LINE_H).toInt().coerceAtLeast(1)
        val extra = if (restricted) 1 else 0
        val shownLines = minOf(chat.linesPerPage, fit - extra, lines.size - scroll).coerceAtLeast(0)
        val rowCount = (shownLines + extra).coerceAtLeast(1)
        val cardY0 = cardY1 - CARD_CHROME - rowCount * LINE_H
        val bg = backgroundFactor()

        // The tabs behind the card, the card (top corners square: the tab row sits on it), then the selected tab
        // over the card's top border, joined to it.
        val cogOver = drawTabRow(g, fr, x0, x1, cardY0, lx, ly, fc, bg)
        SoulPanel.draw(g, x0, cardY0, x1, cardY1, OPEN_RADIUS, alpha(OPEN_FILL, bg), alpha(OPEN_RING, bg.coerceAtMost(1f)), corners = SoulPanel.BOTTOM)
        if (cfg.general.chatTabs) {
            val r = tabs[SoulChat.tab]
            drawTab(g, r[0].toInt(), r[2].toInt(), cardY0, SoulChat.tab, true, false, fc, bg)
        }

        // Lines, newest at the bottom.
        rows.clear()
        var hovered: Style? = null
        val stampX = x0 + 1 + OPEN_PAD + LINE_PAD
        val textX = stampX + stampColumn(true, fc)
        val listY1 = cardY1 - 1 - OPEN_PAD
        val listY0 = listY1 - rowCount * LINE_H
        val rowX0 = x0 + 1 + OPEN_PAD
        val rowX1 = x1 - 1 - OPEN_PAD
        // Down to the card's border: the bottom line's underline runs past its row.
        val scissor = clip(g, x0 + 1, listY0, x1 - 1, cardY1 - 1)
        val opacity = (255f * textOpacity()).roundToInt()
        // The hovered message and a copied one are marked behind their lines (a message's lines are adjacent).
        val overRow = if (lx >= x0 && lx < x1 && ly < listY1) floor((listY1 - ly) / LINE_H).toInt() else -1
        if (overRow in 0 until shownLines) {
            val message = lines[scroll + overRow].parent()
            markRows(g, lines, scroll, shownLines, listY1, rowX0, rowX1, HOVER_FILL, scissor) { it.parent() === message }
        }
        val flash = ChatCopy.progress()
        if (flash >= 0f) {
            markRows(g, lines, scroll, shownLines, listY1, rowX0, rowX1, alpha(Theme.ACCENT, ChatCopy.backgroundAlpha(flash)), scissor) { ChatCopy.flashes(it) }
        }
        for (i in 0 until shownLines) {
            val index = scroll + i
            val line = lines[index]
            val rowY0 = listY1 - (i + 1) * LINE_H
            val y = textTop(rowY0 + LINE_H / 2f, SIZE, fc)
            val raw = SoulRichText.spans(line.content())
            val (lineX, spans) = drawLine(g, line, raw, textX, rowX1 - LINE_PAD, y, rowY0 + LINE_H / 2f, opacity, fc, shadow, bold, scissor)
            // The stamp goes on a message's first line; vanilla keeps a message's lines together, newest first.
            if (textX > stampX && (index + 1 >= lines.size || lines[index + 1].parent() !== line.parent())) {
                drawStamp(g, line.parent(), stampX, y, STAMP_COLOR, fc, scissor)
            }
            if (flash >= 0f && ChatCopy.labelled(line)) {
                val label = ChatCopy.label
                val lw = ceil(textWidth(label, FLASH_LABEL_SIZE, fc)).toInt()
                SoulText.draw(g, label, rowX1 - 2 - lw, y + ((SIZE - FLASH_LABEL_SIZE) * 7f / 8f).roundToInt(), FLASH_LABEL_SIZE,
                    alpha(Theme.ACCENT, ChatCopy.labelAlpha(flash)), MsdfFonts.regularFor(fc), shadow = false, scissor = scissor, fontChoice = fc)
            }
            rows += Row(rowY0, lineX, spans, line)
            if (ly >= rowY0 && ly < rowY0 + LINE_H) hovered = SoulRichText.spanAt(spans, lx - lineX, SIZE, fc, bold)?.style
        }
        if (restricted) {
            val rowY0 = listY1 - (shownLines + 1) * LINE_H
            val spans = SoulRichText.spans(RESTRICTED)
            SoulRichText.draw(g, spans, stampX, textTop(rowY0 + LINE_H / 2f, SIZE, fc), SIZE, -1, opacity, fc, shadow, bold, scissor)
            rows += Row(rowY0, stampX, spans, null)
            if (ly >= rowY0 && ly < rowY0 + LINE_H) hovered = SoulRichText.spanAt(spans, lx - stampX, SIZE, fc, bold)?.style
        }
        if (shownLines == 0 && !restricted) {
            SoulText.draw(g, EMPTY_TAB, stampX, textTop(listY1 - LINE_H / 2f, SIZE, fc), SIZE, alpha(Theme.TEXT_DIM, textOpacity()),
                MsdfFonts.regularFor(fc), shadow = false, scissor = scissor, fontChoice = fc)
        }
        g.disableScissor()

        // Scrollbar in the right padding when the tab has more lines than fit.
        if (lines.size > shownLines && shownLines > 0) {
            val track = (shownLines * LINE_H).toFloat()
            val thumb = maxOf(12f, track * shownLines / lines.size)
            val travel = (lines.size - shownLines).coerceAtLeast(1)
            val bottom = listY1 - (track - thumb) * scroll / travel
            SoulPanel.draw(g, x1 - 1 - 6, (bottom - thumb).roundToInt(), x1 - 1 - 3, bottom.roundToInt(), SoulPanel.PILL, SCROLL_THUMB)
        }

        drawInput(g, screen.input, x0, inputY0, x1, h, lx, ly, fc, bold, shadow)
        g.pose().popMatrix()

        if (cogOver) g.setTooltipForNextFrame(mc.font, COG_TIP, mouseX, mouseY)
        if (hovered != null) {
            // Vanilla's own hover handling: the tooltip (hover event) and the hand cursor (click event).
            if (hovered.hoverEvent != null) g.hoveredTextStyle = hovered
            if (hovered.clickEvent != null) g.clickableTextStyle = hovered
            if (mc.hasShiftDown() && hovered.insertion != null) g.requestCursor(CursorTypes.POINTING_HAND)
        }
    }

    /** One rounded mark behind the adjacent shown lines that match [marked] (rows 0 = newest, bottom up). */
    private inline fun markRows(
        g: GuiGraphicsExtractor, lines: List<GuiMessage.Line>, scroll: Int, shown: Int, listY1: Int, x0: Int, x1: Int, color: Int,
        scissor: ScreenRectangle, marked: (GuiMessage.Line) -> Boolean,
    ) {
        var first = -1
        var last = -1
        for (i in 0 until shown) {
            if (!marked(lines[scroll + i])) continue
            if (first < 0) first = i
            last = i
        }
        if (first < 0) return
        SoulPanel.draw(g, x0, listY1 - (last + 1) * LINE_H, x1, listY1 - first * LINE_H, 3f, color, scissor = scissor)
    }

    private fun drawStamp(g: GuiGraphicsExtractor, message: GuiMessage, x: Int, lineTop: Int, color: Int, fc: Int, scissor: ScreenRectangle) {
        SoulText.draw(g, SoulChat.stamp(message), x, lineTop + ((SIZE - STAMP_SIZE) * 7f / 8f).roundToInt(), STAMP_SIZE, color,
            MsdfFonts.regularFor(fc), shadow = false, scissor = scissor, fontChoice = fc)
    }

    // ---------------------------------------------------------------- folder tabs

    private fun badgeWidth(n: Int, fc: Int): Int = maxOf(BADGE_H, ceil(textWidth(n.toString(), BADGE_SIZE, fc)).toInt() + 2 * BADGE_PAD)

    /**
     * The tab row on the card's top edge ([x0]..[x1], card top [cardY0]): with tabs on, All, Guild, Party and
     * Messages from the card's left edge, touching, every tab but the selected one (drawn after the card); the cog
     * flush with the card's right edge. Lays out [tabs] and [cog]; true = the cog is hovered.
     */
    private fun drawTabRow(g: GuiGraphicsExtractor, fr: Frame, x0: Int, x1: Int, cardY0: Int, lx: Float, ly: Float, fc: Int, bg: Float): Boolean {
        val y0 = cardY0 + 1 - TAB_H
        for (r in tabs) r.fill(0f)
        if (cfg.general.chatTabs) {
            var x = x0
            for (channel in ChatChannels.LABELS.indices) {
                val n = SoulChat.unread(channel)
                val on = channel == SoulChat.tab
                var tw = ceil(textWidth(ChatChannels.LABELS[channel], TAB_SIZE, fc)).toInt() + 2 * TAB_PAD
                if (n > 0 && !on) tw += BADGE_GAP + badgeWidth(n, fc)
                val r = tabs[channel]
                r[0] = x.toFloat()
                r[1] = y0.toFloat()
                r[2] = (x + tw).toFloat()
                r[3] = cardY0.toFloat()
                if (!on) drawTab(g, x, x + tw, cardY0, channel, false, lx >= r[0] && lx < r[2] && ly >= r[1] && ly < r[3], fc, bg)
                // Touching: neighbors share their 1 px border.
                x += tw - 1
            }
        }
        val cx0 = x1 - COG_W
        cog[0] = cx0.toFloat()
        cog[1] = y0.toFloat()
        cog[2] = x1.toFloat()
        cog[3] = cardY0.toFloat()
        val over = lx >= cog[0] && lx < cog[2] && ly >= cog[1] && ly < cog[3]
        drawTabShape(g, cx0, x1, cardY0, false, over, bg)
        drawCogIcon(g, fr, cx0 + COG_W / 2f, y0 + 1 + (TAB_H - 2) / 2f, COG_SIZE, if (over) TAB_HOVER_TEXT else Theme.TEXT_DIM)
        return over
    }

    /**
     * A folder tab's shape from [tx0] to [tx1]: rounded top corners, a border on three sides. The panel runs on below
     * and is cut 1 px into the card (over its top border), so it has no bottom edge and no gap to the card: a tab
     * behind the card is drawn before it, the selected tab after it with the 2 px accent along its top.
     */
    private fun drawTabShape(g: GuiGraphicsExtractor, tx0: Int, tx1: Int, cardY0: Int, on: Boolean, over: Boolean, bg: Float) {
        val y0 = cardY0 + 1 - TAB_H
        val cut = cardY0 + 1
        val y1 = cut + TAB_RADIUS.toInt()
        val scissor = ScreenRectangle(tx0, y0, tx1 - tx0, cut - y0).transformMaxBounds(Matrix3x2f(g.pose()))
        val fill = if (on) OPEN_FILL else if (over) TAB_FILL_HOVER else TAB_FILL
        val ring = if (on) OPEN_RING else TAB_RING
        SoulPanel.draw(g, tx0, y0, tx1, y1, TAB_RADIUS, alpha(fill, bg), alpha(ring, bg.coerceAtMost(1f)), scissor = scissor, corners = TOP_CORNERS)
        if (on) SoulPanel.slice(g, tx0, y0, tx1, y1, TAB_RADIUS, tx0, y0, tx1, y0 + TAB_ACCENT_H, Theme.ACCENT, scissor, TOP_CORNERS)
    }

    private fun drawTab(g: GuiGraphicsExtractor, tx0: Int, tx1: Int, cardY0: Int, channel: Int, on: Boolean, over: Boolean, fc: Int, bg: Float) {
        drawTabShape(g, tx0, tx1, cardY0, on, over, bg)
        val cy = cardY0 + 1 - TAB_H + 1 + (TAB_H - 2) / 2
        val label = ChatChannels.LABELS[channel]
        val font = MsdfFonts.regularFor(fc)
        val color = if (on) -1 else if (over) TAB_HOVER_TEXT else Theme.TEXT_DIM
        SoulText.drawVCentered(g, label, tx0 + TAB_PAD, cy, TAB_SIZE, color, font, shadow = false, fontChoice = fc)
        val n = SoulChat.unread(channel)
        if (n > 0 && !on) {
            val bx = tx0 + TAB_PAD + ceil(textWidth(label, TAB_SIZE, fc)).toInt() + BADGE_GAP
            val bw = badgeWidth(n, fc)
            val by = cy - BADGE_H / 2
            SoulPanel.draw(g, bx, by, bx + bw, by + BADGE_H, SoulPanel.PILL, Theme.ACCENT)
            val text = n.toString()
            val nx = bx + ((bw - textWidth(text, BADGE_SIZE, fc)) / 2f).roundToInt()
            SoulText.drawVCentered(g, text, nx, cy, BADGE_SIZE, -1, font, shadow = false, fontChoice = fc)
        }
    }

    /** A cog [size] wide around ([cx], [cy]): eight teeth on a ring (no cog glyph in the MSDF fonts). */
    private fun drawCogIcon(g: GuiGraphicsExtractor, fr: Frame, cx: Float, cy: Float, size: Float, color: Int) {
        val shapes = Shapes(1f / (SoulUi.scale * fr.scale))
        val u = size / 10f
        val px = FloatArray(4)
        val py = FloatArray(4)
        for (i in 0 until 8) {
            val a = i * PI / 4
            val cs = cos(a).toFloat()
            val sn = sin(a).toFloat()
            for (k in 0 until 4) {
                val x = COG_TOOTH[k * 2] * u
                val y = COG_TOOTH[k * 2 + 1] * u
                px[k] = cx + x * cs - y * sn
                py[k] = cy + x * sn + y * cs
            }
            shapes.polygon(px, py, color)
        }
        shapes.arc(cx, cy, 2.9f * u, 1.9f * u, 0.0, 2 * PI, color)
        shapes.submit(g)
    }

    /** One cog tooth pointing right, in tenths of the icon size (as the Move GUI's cog). */
    private val COG_TOOTH = floatArrayOf(3f, -1.1f, 5f, -1.1f, 5f, 1.1f, 3f, 1.1f)

    /** A left click on a tab selects it, on the cog opens Chat settings; true = handled. GUI px. */
    fun clickTab(guiX: Double, guiY: Double): Boolean {
        val fr = frame ?: return false
        val lx = fr.localX(guiX)
        val ly = fr.localY(guiY)
        for (channel in tabs.indices) {
            val r = tabs[channel]
            if (lx >= r[0] && lx < r[2] && ly >= r[1] && ly < r[3]) {
                SoulChat.select(chat(), channel)
                return true
            }
        }
        if (lx >= cog[0] && lx < cog[2] && ly >= cog[1] && ly < cog[3]) {
            ChatSettingsScreen.open()
            return true
        }
        return false
    }

    /** The open chat's line at GUI ([guiX], [guiY]) (not the restriction prompt), or null. */
    fun lineAt(guiX: Double, guiY: Double): GuiMessage.Line? {
        val fr = frame ?: return null
        val lx = fr.localX(guiX)
        val ly = fr.localY(guiY)
        if (lx < cardX0 || lx >= cardX1) return null
        return rows.firstOrNull { ly >= it.y0 && ly < it.y0 + LINE_H }?.line
    }

    /** The clickable style under the cursor (GUI px), as vanilla's `ClickableStyleFinder` picks it; null for none. */
    fun styleAt(guiX: Double, guiY: Double, insertions: Boolean): Style? {
        val fr = frame ?: return null
        val lx = fr.localX(guiX)
        val ly = fr.localY(guiY)
        val row = rows.firstOrNull { ly >= it.y0 && ly < it.y0 + LINE_H } ?: return null
        val style = SoulRichText.spanAt(row.spans, lx - row.x, SIZE, fontChoiceIndex(), boldFont())?.style ?: return null
        return if (style.clickEvent != null || (insertions && style.insertion != null)) style else null
    }

    // ---------------------------------------------------------------- input

    /** Whether [box] is the open chat's input, which this HUD draws and lays out. */
    fun owns(box: EditBox): Boolean = SoulChat.enabled() && (Minecraft.getInstance().gui.screen() as? ChatScreen)?.input === box

    private fun prefixWidth(value: String, index: Int, fc: Int, bold: Boolean): Float =
        textWidth(value.substring(0, index.coerceIn(0, value.length)), INPUT_SIZE, fc, bold)

    private fun drawInput(g: GuiGraphicsExtractor, box: EditBox, x0: Int, y0: Int, x1: Int, y1: Int, lx: Float, ly: Float, fc: Int, bold: Boolean, shadow: Boolean) {
        val access = box as EditBoxAccessor
        // The Soul text field, focused (the chat input always is).
        SoulPanel.draw(g, x0, y0, x1, y1, SoulPanel.SMALL, Theme.FIELD_BG, Theme.ACCENT)
        val value = box.value
        val cursor = box.cursorPosition.coerceIn(0, value.length)
        val innerX0 = x0 + INPUT_INSET
        val avail = (x1 - x0 - INPUT_INSET * 2).toFloat()
        val caret = prefixWidth(value, cursor, fc, bold)
        val total = prefixWidth(value, value.length, fc, bold)
        if (caret - inputScroll > avail - 1) inputScroll = caret - avail + 1
        if (caret < inputScroll) inputScroll = caret
        inputScroll = inputScroll.coerceIn(0f, (total - avail + 1).coerceAtLeast(0f))
        val originX = innerX0 - inputScroll
        val top = textTop((y0 + y1) / 2f, INPUT_SIZE, fc)
        val scissor = clip(g, innerX0 - 1, y0 + 1, x1 - INPUT_INSET + 1, y1 - 1)
        val highlight = access.`soul$highlightPos`().coerceIn(0, value.length)
        if (highlight != cursor) {
            val a = originX + prefixWidth(value, minOf(cursor, highlight), fc, bold)
            val b = originX + prefixWidth(value, maxOf(cursor, highlight), fc, bold)
            g.fill(a.roundToInt(), y0 + 3, b.roundToInt(), y1 - 3, Theme.ACCENT_DIM)
        }
        if (value.isEmpty()) {
            SoulText.draw(g, PLACEHOLDER, innerX0, top, INPUT_SIZE, Theme.TEXT_FAINT, MsdfFonts.regularFor(fc), shadow = false, scissor = scissor, fontChoice = fc)
        } else {
            // Vanilla's formatters (command syntax colors, the gray draft) through the box's own applyFormat.
            val spans = SoulRichText.spans(access.`soul$applyFormat`(value, 0))
            SoulRichText.draw(g, spans, originX.roundToInt(), top, INPUT_SIZE, Theme.TEXT, 255, fc, shadow, bold, scissor)
        }
        val suggestion = access.`soul$suggestion`()
        if (suggestion != null && cursor == value.length) {
            SoulText.draw(g, suggestion, (originX + caret).roundToInt(), top, INPUT_SIZE, SUGGESTION_COLOR, MsdfFonts.regularFor(fc),
                shadow = false, scissor = scissor, fontChoice = fc)
        }
        if (TextCursorUtils.isCursorVisible(Util.getMillis() - access.`soul$focusedTime`())) {
            val cx = (originX + caret).roundToInt()
            g.fill(cx, y0 + 4, cx + 1, y1 - 4, Theme.TEXT)
        }
        g.disableScissor()
        if (lx >= x0 && lx < x1 && ly >= y0 && ly < y1) g.requestCursor(CursorTypes.IBEAM)
    }

    /** Where a click at [guiX] puts the caret in [box] (`EditBox.findClickedPositionInText`). */
    fun inputIndexAt(box: EditBox, guiX: Double): Int {
        val fr = currentFrame() ?: return box.cursorPosition
        val value = box.value
        val fc = fontChoiceIndex()
        val bold = boldFont()
        val target = fr.localX(guiX) - cardX0 - INPUT_INSET + inputScroll
        var index = 0
        var before = 0f
        while (index < value.length) {
            val next = value.offsetByCodePoints(index, 1)
            val after = prefixWidth(value, next, fc, bold)
            if (target < (before + after) / 2f) break
            index = next
            before = after
        }
        return index
    }

    /** GUI x of character [index] in [box] (`EditBox.getScreenX`): where command suggestions line up. */
    fun inputScreenX(box: EditBox, index: Int): Int {
        val fr = currentFrame() ?: return box.x
        val value = box.value
        if (index > value.length) return box.x
        val lx = cardX0 + INPUT_INSET + prefixWidth(value, index, fontChoiceIndex(), boldFont()) - inputScroll
        return fr.guiX(lx).roundToInt()
    }

    /**
     * Vanilla anchors command suggestions and usage to `screen.height` (its input sits on the bottom edge): for the
     * Soul input, the GUI y they take as that edge, so they open just above the field.
     */
    fun suggestionsBottom(input: EditBox, height: Int): Int {
        if (!owns(input)) return height
        val fr = currentFrame() ?: return height
        return floor(fr.guiY((boxHeight() - INPUT_H).toFloat())).toInt() + 12
    }

    /** Vanilla keeps suggestions and usage hints within the input's width; for the Soul input, up to the screen's right edge. */
    fun suggestionsRoom(input: EditBox, width: Int): Int {
        if (!owns(input)) return width
        return maxOf(width, Minecraft.getInstance().window.guiScaledWidth - input.x - 2)
    }
}
