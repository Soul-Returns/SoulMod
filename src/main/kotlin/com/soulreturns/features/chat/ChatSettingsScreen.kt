package com.soulreturns.features.chat

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.config.ChatHider
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.config.gui.ConfigScreenBase
import com.soulreturns.config.gui.Theme
import com.soulreturns.config.gui.model.ActionOption
import com.soulreturns.config.gui.model.ConfigOption
import com.soulreturns.config.gui.model.CycleOption
import com.soulreturns.config.gui.model.SliderOption
import com.soulreturns.config.gui.model.ToggleOption
import com.soulreturns.config.gui.render.MsdfFont
import com.soulreturns.config.gui.render.MsdfFonts
import com.soulreturns.config.gui.render.SoulPanel
import com.soulreturns.config.gui.render.SoulRenderPipelines
import com.soulreturns.features.messages.SoulMessages
import com.soulreturns.ui.SoulUi
import com.soulreturns.ui.hud.movable.HudMoveScreen
import net.minecraft.client.Minecraft
import net.minecraft.client.OptionInstance
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Chat settings (spec `mocks/chat/`, scene Chat settings): everything about the chat in one window, opened by the
 * cog on the open chat and the "Chat settings" rows of the config menu, drawn over the screen it was opened from
 * (closing returns to it). Tabs Chat window, Chat, Messages, From features and Message hiders. The options write
 * the same fields as their config menu rows; the two heights are Minecraft's own chat height options, shown in lines.
 */
class ChatSettingsScreen private constructor(
    private val parent: Screen?,
) : ConfigScreenBase(Component.literal("Chat settings")) {
    companion object {
        /** The window over [parent], which it returns to (the Move GUI's Settings… for the chat). */
        fun create(parent: Screen?): Screen = ChatSettingsScreen(parent)

        /** Opens the window over the current screen (the open chat, the config menu), which it returns to. */
        @JvmStatic
        fun open() {
            val mc = Minecraft.getInstance()
            mc.setScreenAndShow(create(mc.gui.screen()))
        }

        private const val WIN_W = 620
        private const val WIN_H = 400
        private const val HEAD_H = 34
        private const val SIDE_W = 140
        private const val TAB_H = 24
        private const val MAIN_PAD_X = 14
        private const val MAIN_PAD_Y = 8
        private const val ROW_H = 32
        private const val SEC_PAD_X = 10
        private const val SEC_PAD_Y = 7
        private const val SEC_HEAD_H = 18
        private const val SEC_GAP = 6
        private const val MENU_W = 260
        private const val SCROLL_STEP = 24
        private const val WIN_BG = 0xF00E1016.toInt()
        private const val LINE = 0x14FFFFFF
        private const val WIN_RING = 0x1AFFFFFF
        private const val SIDE_BG = 0x38000000
        private const val TAB_HOVER = 0x0DFFFFFF
        private const val CARD_BG = 0x0DFFFFFF
        private const val CARD_RING = 0x0FFFFFFF
        private const val MENU_BG = 0xFF171A22.toInt()
        private const val MENU_RING = 0x24FFFFFF
        private const val DELETE_HOVER = 0xFFFF6B6B.toInt()
        private const val SUMMARY = "also on its feature page"

        private val TABS = listOf("window" to "Chat window", "chat" to "Chat", "dms" to "Messages", "features" to "From features", "hiders" to "Message hiders")
    }

    override val rowDescriptions: Boolean = true

    private val d = SoulConfig()
    private val options = Minecraft.getInstance().options
    private var tab = TABS.first().first
    private val list = ScrollState()
    private var listViewport = intArrayOf(0, 0, 0, 0)
    private val closedSections = HashSet<String>()
    private var menuOpen = false
    private var menuAnchor = intArrayOf(0, 0, 0, 0)
    private var heightsChanged = false

    private val labelLineH get() = ceil(MsdfFont.LINE_HEIGHT * fBody).toInt() + 1

    private fun general(block: com.soulreturns.config.GeneralConfig.() -> com.soulreturns.config.GeneralConfig) = ConfigManager.update { copy(general = general.block()) }

    private fun nucleus(block: com.soulreturns.config.NucleusConfig.() -> com.soulreturns.config.NucleusConfig) =
        ConfigManager.update { copy(mining = mining.copy(nucleus = mining.nucleus.block())) }

    private fun combo(block: com.soulreturns.config.ComboConfig.() -> com.soulreturns.config.ComboConfig) = ConfigManager.update { copy(combo = combo.block()) }

    private fun messages(block: com.soulreturns.config.MessagesConfig.() -> com.soulreturns.config.MessagesConfig) = ConfigManager.update { copy(messages = messages.block()) }

    private fun notifications(block: com.soulreturns.config.NotificationsConfig.() -> com.soulreturns.config.NotificationsConfig) =
        ConfigManager.update { copy(notifications = notifications.block()) }

    // ---------------------------------------------------------------- chat heights (Minecraft's options, in lines)

    private fun lineH(): Int = (9.0 * (options.chatLineSpacing().get() + 1.0)).toInt().coerceAtLeast(1)

    private fun lines(pct: Double): Int = ChatComponent.getHeight(pct) / lineH()

    /** Vanilla's 0..1 option for [lines] (its pixel height is `floor(pct * span + base)`; the half pixel keeps the floor exact). */
    private fun pct(lines: Int): Double {
        val base = ChatComponent.getHeight(0.0)
        val span = ChatComponent.getHeight(1.0) - base
        return ((lines * lineH() - base + 0.5) / span).coerceIn(0.0, 1.0)
    }

    private fun heightSlider(label: String, hint: String, option: OptionInstance<Double>, defaultPct: Double) =
        SliderOption(
            label, hint,
            get = { lines(option.get()).toDouble() },
            set = { v ->
                option.set(pct(v.roundToInt()))
                heightsChanged = true
            },
            default = lines(defaultPct).toDouble(),
            min = lines(0.0).toDouble(),
            max = lines(1.0).toDouble(),
            step = 1.0,
        )

    // ---------------------------------------------------------------- tab content

    /** One block of a tab's body: its height at a content width, and how it draws. */
    private abstract inner class Item {
        open fun shown(): Boolean = true

        abstract fun height(x0: Int, x1: Int): Int

        abstract fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int)
    }

    /** A config option row (label + hint left, control right); [x0]..[x1] is the content box. */
    private open inner class Row(val opt: ConfigOption) : Item() {
        override fun shown(): Boolean = opt.visible()

        override fun height(x0: Int, x1: Int): Int = optionRowHeight(opt, x0 - 8, x1 + 6, ROW_H)

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) =
            drawOptionRow(g, mx, my, x0 - 8, y, x1 + 6, y + h, opt, listViewport[1], listViewport[3])
    }

    /** A switch row whose hint ends in a lock: the Soul route is stored encrypted. */
    private inner class LockRow(private val toggle: ToggleOption) : Row(toggle) {
        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            super.draw(g, mx, my, x0, y, x1, h)
            // The label block's layout in ConfigScreenBase: label lines, 1 px, caption lines of 12, centered in the row.
            val maxW = (x1 + 6 - 6 - (resetW + 6 + toggleW)) - 8 - x0
            val label = wrapText(toggle.label, maxW, fBody)
            val hint = wrapText(toggle.description ?: return, maxW, fCaption)
            if (hint.isEmpty()) return
            val block = label.size * labelLineH + 1 + hint.size * 12
            val lastTop = y + h / 2 - block / 2 + label.size * labelLineH + 1 + (hint.size - 1) * 12
            drawIcon(g, "lock", x0 + textWidth(hint.last(), fCaption) + 3, lastTop + 1, 10, Theme.TEXT_DIM)
        }
    }

    /** Label + hint with one or more buttons at the right, lined up with the option rows' controls. */
    private inner class ButtonsRow(
        private val label: String,
        private val hint: String,
        private val buttons: () -> List<Pair<String, () -> Unit>>,
    ) : Item() {
        override fun shown(): Boolean = buttons().isNotEmpty()

        private fun buttonW(text: String) = (textWidth(text, fBody) + 24).coerceAtLeast(64)

        private fun textW(x0: Int, x1: Int): Int = (x1 - resetW - 6 - buttons().sumOf { buttonW(it.first) + 6 }) - 8 - x0

        override fun height(x0: Int, x1: Int): Int {
            val w = textW(x0, x1)
            return maxOf(ROW_H, wrapText(label, w, fBody).size * labelLineH + 1 + wrapText(hint, w, fCaption).size * 12 + 8)
        }

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            val w = textW(x0, x1)
            val labelLines = wrapText(label, w, fBody)
            val hintLines = wrapText(hint, w, fCaption)
            var ty = y + h / 2 - (labelLines.size * labelLineH + 1 + hintLines.size * 12) / 2
            for (line in labelLines) {
                drawTextV(g, line, x0, ty, ty + labelLineH, Theme.TEXT, fBody)
                ty += labelLineH
            }
            ty += 1
            for (line in hintLines) {
                drawTextV(g, line, x0, ty, ty + 12, Theme.TEXT_DIM, fCaption)
                ty += 12
            }
            val cy = y + h / 2
            var bx1 = x1 - resetW - 6
            for ((text, action) in buttons().asReversed()) {
                val bw = buttonW(text)
                clippedButton(g, mx, my, bx1 - bw, cy - 9, bx1, cy + 9, text, listViewport) { action() }
                bx1 -= bw + 6
            }
        }
    }

    /** A dim note in body size. */
    private inner class Note(private val text: String) : Item() {
        override fun height(x0: Int, x1: Int): Int = 4 + wrapText(text, x1 - x0, fBody).size * 15 + 6

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            for ((i, line) in wrapText(text, x1 - x0, fBody).withIndex()) drawTextV(g, line, x0, y + 4 + i * 15, y + 4 + (i + 1) * 15, Theme.TEXT_DIM, fBody)
        }
    }

    /** A collapsible group of rows from a feature, open by default; the summary says where else it lives. */
    private inner class Section(private val key: String, private val title: String, private val rows: List<Item>) : Item() {
        private fun open() = key !in closedSections

        private fun body() = if (open()) rows.filter { it.shown() } else emptyList()

        override fun height(x0: Int, x1: Int): Int {
            val cx0 = x0 + SEC_PAD_X
            val cx1 = x1 - SEC_PAD_X
            val body = body()
            return SEC_PAD_Y + SEC_HEAD_H + (if (body.isEmpty()) 0 else 4 + body.sumOf { it.height(cx0, cx1) }) + SEC_PAD_Y + SEC_GAP
        }

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            val bottom = y + h - SEC_GAP
            panel(g, x0, y, x1, bottom, Theme.SECTION, 0, SoulPanel.MEDIUM)
            val cx0 = x0 + SEC_PAD_X
            val cx1 = x1 - SEC_PAD_X
            val hy0 = y + SEC_PAD_Y
            val hy1 = hy0 + SEC_HEAD_H
            if (open()) caret(g, cx0 + 2, (hy0 + hy1) / 2 - 1) else caretRight(g, cx0 + 2, (hy0 + hy1) / 2, Theme.TEXT_DIM)
            drawTextV(g, title, cx0 + 10, hy0, hy1, Theme.TEXT, fHeading, MsdfFonts.menuSemibold)
            drawTextV(g, SUMMARY, cx1 - textWidth(SUMMARY, fCaption), hy0, hy1, Theme.TEXT_DIM, fCaption)
            clippedRegion(x0, y, x1, hy1 + 2, listViewport) { if (!closedSections.remove(key)) closedSections.add(key) }
            var iy = hy1 + 4
            for (row in body()) {
                val rh = row.height(cx0, cx1)
                if (iy + rh > listViewport[1] && iy < listViewport[3]) row.draw(g, mx, my, cx0, iy, cx1, rh)
                iy += rh
            }
        }
    }

    /** One added hider: name, the hidden line in its color, why and today's count, its switch and remove. */
    private inner class HiderCard(private val hider: ChatHider) : Item() {
        private val preset = MessageHiders.preset(hider.kind)

        private fun hint(): String {
            val n = MessageHiders.hiddenToday(hider.kind)
            val count = "Hidden $n ${if (n == 1) "time" else "times"} today."
            return if (preset == null) count else "${preset.hint} $count"
        }

        private fun textW(x0: Int, x1: Int) = x1 - 10 - 12 - 10 - toggleW - 10 - (x0 + 10)

        override fun height(x0: Int, x1: Int): Int = 8 + 15 + (if (preset == null) 0 else 14) + wrapText(hint(), textW(x0, x1), fCaption).size * 12 + 8 + 6

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            val bottom = y + h - 6
            panel(g, x0, y, x1, bottom, CARD_BG, CARD_RING, SoulPanel.MEDIUM)
            val tx = x0 + 10
            var ty = y + 8
            drawTextV(g, preset?.name ?: hider.kind, tx, ty, ty + 15, 0xFFFFFFFF.toInt(), fBody)
            ty += 15
            if (preset != null) {
                drawTextV(g, preset.line, tx, ty, ty + 14, preset.color, fBody)
                ty += 14
            }
            for (line in wrapText(hint(), textW(x0, x1), fCaption)) {
                drawTextV(g, line, tx, ty, ty + 12, Theme.TEXT_DIM, fCaption)
                ty += 12
            }
            val cy = (y + bottom) / 2
            val delX1 = x1 - 10
            val delX0 = delX1 - 12
            val overDel = mx in delX0 - 3..delX1 + 3 && my in cy - 9..cy + 9 && my in listViewport[1]..listViewport[3]
            drawIcon(g, "close", delX0, cy - 6, 12, if (overDel) DELETE_HOVER else Theme.TEXT_DIM)
            if (overDel) tooltip(delX0 - 3, cy - 9, delX1 + 3, cy + 9, "Remove")
            clippedRegion(delX0 - 3, cy - 9, delX1 + 3, cy + 9, listViewport) { MessageHiders.remove(hider.kind) }
            val tgx = delX0 - 10 - toggleW
            suppressRegions = true
            drawToggle(g, tgx, cy - toggleH / 2, hider.enabled) {}
            suppressRegions = false
            clippedRegion(tgx, cy - toggleH / 2, tgx + toggleW, cy + toggleH / 2, listViewport) { MessageHiders.setEnabled(hider.kind, !hider.enabled) }
        }
    }

    private inner class Empty : Item() {
        override fun height(x0: Int, x1: Int): Int = 44

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) =
            drawTextV(g, "No hiders yet.", (x0 + x1) / 2 - textWidth("No hiders yet.", fBody) / 2, y, y + h, Theme.TEXT_DIM, fBody)
    }

    /** "+ Add hider": opens the preset menu under it ([drawAddMenu], drawn last). */
    private inner class AddHider : Item() {
        override fun height(x0: Int, x1: Int): Int = 10 + 20 + 4

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            val label = "+ Add hider"
            val bw = textWidth(label, fBody) + 24
            val by0 = y + 10
            menuAnchor = intArrayOf(x0, by0, x0 + bw, by0 + 20)
            clippedButton(g, mx, my, x0, by0, x0 + bw, by0 + 20, label, listViewport, accent = true) { menuOpen = !menuOpen }
        }
    }

    private val windowTab: List<Item> by lazy {
        val soulChat = { cfg.general.soulChat }
        listOf(
            Row(ToggleOption("Soul chat", "Off: Minecraft's chat, still with tabs, timestamps, copy and this button", soulChat, { v -> general { copy(soulChat = v) } }, d.general.soulChat)),
            Row(
                SliderOption(
                    "Width", null, { cfg.general.chatWidth.toDouble() }, { v -> general { copy(chatWidth = v.roundToInt()) } }, d.general.chatWidth.toDouble(),
                    ChatHud.MIN_WIDTH.toDouble(), ChatHud.MAX_WIDTH.toDouble(), 10.0, disabled = { !soulChat() },
                ),
            ),
            Row(heightSlider("Height", "While playing: the newest lines, fading out", options.chatHeightUnfocused(), ChatComponent.defaultUnfocusedPct())),
            Row(heightSlider("Height when open", "While typing; never past the top of the screen", options.chatHeightFocused(), 1.0)),
            Row(
                CycleOption(
                    "Timestamps", "The chat grows by their column instead of wrapping",
                    { ConfigRegistry.TIMESTAMPS.indexOf(cfg.general.chatTimestamps).let { if (it < 0) ConfigRegistry.TIMESTAMPS.lastIndex else it } },
                    { i -> general { copy(chatTimestamps = ConfigRegistry.TIMESTAMPS[i]) } },
                    ConfigRegistry.TIMESTAMP_LABELS, ConfigRegistry.TIMESTAMPS.indexOf(d.general.chatTimestamps),
                ),
            ),
            Row(ToggleOption("Channel tabs", "All, Guild, Party and Messages above the chat", { cfg.general.chatTabs }, { v -> general { copy(chatTabs = v) } }, d.general.chatTabs)),
            Row(ToggleOption("Center messages", "Hypixel's centered messages centered in the Soul chat, dividers as lines", { cfg.general.chatCenter }, { v -> general { copy(chatCenter = v) } }, d.general.chatCenter, disabled = { !soulChat() })),
            Row(ActionOption("Position", null, "Move GUI", ConfigRegistry.MOVE_GUI, disabled = { !soulChat() })),
        )
    }

    private val chatTab: List<Item> by lazy {
        listOf(
            Note("These also work with Minecraft's own chat."),
            Row(ToggleOption("Copy on right click", "Right click: the message · Ctrl: one line · Shift: with color codes", { cfg.general.chatCopy }, { v -> general { copy(chatCopy = v) } }, d.general.chatCopy)),
            Row(ToggleOption("Compact chat", "A repeated message shows once, with a counter", { cfg.general.compactChat }, { v -> general { copy(compactChat = v) } }, d.general.compactChat)),
            Row(
                SliderOption(
                    "Stack within", null, { cfg.general.compactChatSeconds.toDouble() }, { v -> general { copy(compactChatSeconds = v.roundToInt()) } },
                    d.general.compactChatSeconds.toDouble(), 5.0, 600.0, 5.0, disabled = { !cfg.general.compactChat },
                ),
            ),
            Row(SliderOption("Messages kept", "Minecraft keeps 100", { cfg.general.chatHistory.toDouble() }, { v -> general { copy(chatHistory = v.roundToInt()) } }, d.general.chatHistory.toDouble(), 100.0, 100_000.0, 100.0)),
        )
    }

    private val dmsTab: List<Item> by lazy {
        listOf(
            LockRow(
                ToggleOption(
                    "Send through Soul", "/msg, /w, /tell, /message and /r to a SoulMod player go through Soul, stored encrypted",
                    { cfg.messages.throughSoul }, { v -> messages { copy(throughSoul = v) } }, d.messages.throughSoul,
                ),
            ),
            Row(ToggleOption("Messages window", "Your conversations in their own window: /soul messages", { cfg.messages.window }, { v -> messages { copy(window = v) } }, d.messages.window)),
            ButtonsRow(
                "Messages PIN",
                "Optional. A new Minecraft installation shows your Soul messages only after the PIN was entered there once, so someone else logged into your account elsewhere cannot read them.",
                ::pinButtons,
            ),
        )
    }

    private val featuresTab: List<Item> by lazy {
        val n = { cfg.mining.nucleus }
        listOf(
            Section(
                "nucleus", "Crystal Nucleus",
                listOf(
                    Row(ToggleOption("Compact nucleus chat", null, { n().compactChat }, { v -> nucleus { copy(compactChat = v) } }, d.mining.nucleus.compactChat)),
                    Row(ToggleOption("Compact CRYSTAL FOUND", "One hoverable line instead of 8", { n().compactFound }, { v -> nucleus { copy(compactFound = v) } }, d.mining.nucleus.compactFound)),
                    Row(ToggleOption("Compact loot bundle", "One hoverable line instead of ~22", { n().compactLoot }, { v -> nucleus { copy(compactLoot = v) } }, d.mining.nucleus.compactLoot)),
                    Row(ToggleOption("Hide \"already obtained\"", "You have already obtained this Crystal!", { n().hideAlreadyObtained }, { v -> nucleus { copy(hideAlreadyObtained = v) } }, d.mining.nucleus.hideAlreadyObtained)),
                ),
            ),
            Section(
                "combo", "Kill Combo",
                listOf(
                    Row(ToggleOption("Hide combo messages", "The \"+N Kill Combo\" milestone lines", { cfg.combo.hideComboMessages }, { v -> combo { copy(hideComboMessages = v) } }, d.combo.hideComboMessages)),
                    Row(ToggleOption("Hide expiry message", "Your Kill Combo has expired!", { cfg.combo.hideExpireMessage }, { v -> combo { copy(hideExpireMessage = v) } }, d.combo.hideExpireMessage)),
                ),
            ),
            Section(
                "notifications", "Notifications",
                listOf(Row(ToggleOption("Show in chat", "Backend notifications as a chat line", { cfg.notifications.chatEnabled }, { v -> notifications { copy(chatEnabled = v) } }, d.notifications.chatEnabled))),
            ),
        )
    }

    private val hidersNote by lazy { Note("Hidden from the chat only: other features still read these messages.") }
    private val hidersEmpty by lazy { Empty() }
    private val hidersAdd by lazy { AddHider() }

    private fun items(): List<Item> =
        if (tab == "window") {
            windowTab
        } else if (tab == "chat") {
            chatTab
        } else if (tab == "dms") {
            dmsTab
        } else if (tab == "features") {
            featuresTab
        } else {
            val hiders = cfg.general.chatHiders
            listOf(hidersNote) + (if (hiders.isEmpty()) listOf(hidersEmpty) else hiders.map { HiderCard(it) }) + hidersAdd
        }

    // ---------------------------------------------------------------- messages PIN (the config menu's prompts)

    private fun pinButtons(): List<Pair<String, () -> Unit>> {
        val status = SoulMessages.statusOrFetch() ?: return emptyList()
        if (!status.pinSet) return listOf("Set PIN" to { pinPrompt(change = false) })
        if (!status.unlocked) return listOf("Enter PIN" to ::unlockPrompt)
        return listOf("Change PIN" to { pinPrompt(change = true) }, "Remove" to ::removePin)
    }

    private fun pinPrompt(change: Boolean) {
        showPrompt(
            if (change) "Change your messages PIN" else "Set a messages PIN",
            if (change) "4 to 8 digits. Instances that entered the old PIN stay unlocked." else "4 to 8 digits. Every other instance needs it once before it loads your Soul messages.",
            if (change) "Change PIN" else "Set PIN",
            masked = true,
        ) { pin -> messagesPin(pin) { done -> SoulMessages.setPin(pin, done) } }
    }

    private fun unlockPrompt() {
        showPrompt("Enter your messages PIN", "Once on this instance, to load your Soul messages here.", "Unlock", masked = true) { pin ->
            messagesPin(pin) { done -> SoulMessages.unlock(pin, done) }
        }
    }

    private fun removePin() {
        showConfirm("Remove the messages PIN?", "Every instance loads your Soul messages without a PIN again.", "Remove") {
            SoulMessages.removePin { error ->
                if (minecraft?.gui?.screen() === this) {
                    if (error == null) showAlert("Messages PIN", "Removed. Every instance loads your Soul messages without a PIN again.", success = true) else showAlert("Messages PIN", error)
                }
            }
        }
    }

    /** Runs a messages PIN [call] from the open prompt: checks the shape, shows progress, then the result or the error in place. */
    private fun messagesPin(pin: String, call: ((String?) -> Unit) -> Unit) {
        if (pin.length !in 4..8 || pin.any { !it.isDigit() }) {
            setPromptState(busy = false, error = "The PIN is 4 to 8 digits.")
            return
        }
        setPromptState(busy = true)
        call { error ->
            if (minecraft?.gui?.screen() !== this) return@call
            if (error == null) showAlert("Messages PIN", "Done. Your Soul messages load on this instance.", success = true) else setPromptState(busy = false, error = error)
        }
    }

    // ---------------------------------------------------------------- frame

    override fun init() {
        parent?.init(width, height)
    }

    override fun isPauseScreen(): Boolean = parent?.isPauseScreen ?: false

    /** Over the chat the game stays sharp under the dim; the chat shows as the HUD's closed chat, not the open one. */
    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        if (parent !is ChatScreen) super.extractBackground(g, mouseX, mouseY, partialTick)
    }

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        // The open chat under the window would draw its input and lines a second time next to the HUD chat.
        parent?.takeIf { it !is ChatScreen }?.let {
            extractUnder(it, g, partialTick)
            g.nextStratum()
        }
        regions.clear()
        scrollTargets.clear()
        val s = SoulUi.factor()
        val uiW = (width / s).toInt()
        val uiH = (height / s).toInt()
        val mx = (mouseX / s).toInt()
        val my = (mouseY / s).toInt()
        g.pose().pushMatrix()
        g.pose().scale(s, s)

        g.fill(0, 0, uiW, uiH, 0x80000000.toInt())
        region(0, 0, uiW, uiH) { onClose() }

        val w = min(WIN_W, uiW - 16)
        val h = min(WIN_H, uiH - 16)
        val x0 = (uiW - w) / 2
        val y0 = (uiH - h) / 2
        val x1 = x0 + w
        val y1 = y0 + h
        panel(g, x0 - 1, y0 - 1, x1 + 1, y1 + 1, WIN_BG, WIN_RING, SoulPanel.LARGE)
        region(x0, y0, x1, y1) { onEmptyClick() }

        val bodyY = y0 + HEAD_H + 1
        val sideX1 = x0 + SIDE_W
        drawList(g, mx, my, sideX1 + 1, bodyY, x1, y1)
        // After the list, so a row scrolled half out under the header never takes the header's clicks.
        drawHeader(g, mx, my, x0, y0, x1)
        drawSidebar(g, mx, my, x0, bodyY, sideX1, y1)
        if (menuOpen && tab == "hiders") drawAddMenu(g, mx, my, uiW, uiH) else menuOpen = false

        drawTooltip(g, uiW, uiH)
        drawColorPicker(g, uiW, uiH, mx, my)
        drawDropdown(g, uiW, uiH, mx, my)
        drawAlertModal(g, uiW, uiH, mx, my)
        g.pose().popMatrix()
    }

    private fun drawHeader(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y0: Int, x1: Int) {
        val y1 = y0 + HEAD_H
        drawTextV(g, "Chat settings", x0 + 12, y0, y1, 0xFFFFFFFF.toInt(), fHeading, MsdfFonts.menuSemibold)
        g.fill(x0, y1, x1, y1 + 1, LINE)
        val cy = (y0 + y1) / 2
        val cx1 = x1 - 12
        val cx0 = cx1 - 12
        val over = mx in cx0 - 4..cx1 + 4 && my in cy - 10..cy + 10
        drawIcon(g, "close", cx0, cy - 6, 12, if (over) 0xFFFFFFFF.toInt() else Theme.TEXT_DIM)
        region(cx0 - 4, cy - 10, cx1 + 4, cy + 10) { onClose() }
    }

    private fun drawSidebar(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        roundRect(g, x0, y0, x1, y1, SIDE_BG, SoulRenderPipelines.ROUND_BL)
        g.fill(x1, y0, x1 + 1, y1, LINE)
        var ty = y0 + 6
        for ((id, label) in TABS) {
            val tx0 = x0 + 6
            val tx1 = x1 - 6
            val on = id == tab
            val over = mx in tx0..tx1 && my in ty..ty + TAB_H
            if (on) roundRect(g, tx0, ty, tx1, ty + TAB_H, Theme.ACCENT, SoulRenderPipelines.ROUND_MEDIUM)
            else if (over) roundRect(g, tx0, ty, tx1, ty + TAB_H, TAB_HOVER, SoulRenderPipelines.ROUND_MEDIUM)
            drawTextV(g, label, tx0 + 10, ty, ty + TAB_H, if (on) 0xFFFFFFFF.toInt() else if (over) Theme.TEXT else Theme.TEXT_DIM, fBody)
            region(tx0, ty, tx1, ty + TAB_H) { selectTab(id) }
            ty += TAB_H + 2
        }
    }

    private fun selectTab(id: String) {
        if (id == tab) return
        commit()
        closeDropdown()
        tab = id
        menuOpen = false
        list.pos = 0f
    }

    private fun drawList(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        listViewport = intArrayOf(x0, y0, x1, y1)
        list.view = y1 - y0
        list.clamp()
        beginClip(g, x0, y0, x1, y1)
        val cx0 = x0 + MAIN_PAD_X
        val cx1 = x1 - MAIN_PAD_X
        var y = y0 + MAIN_PAD_Y - list.pos.roundToInt()
        for (item in items()) {
            if (!item.shown()) continue
            val h = item.height(cx0, cx1)
            if (y + h > y0 && y < y1) item.draw(g, mx, my, cx0, y, cx1, h)
            y += h
        }
        list.content = y + MAIN_PAD_Y + list.pos.roundToInt() - y0
        endClip(g)
        drawScrollbar(g, mx, my, list, x0, y0, x1, y1)
    }

    /** The preset menu under "+ Add hider" (above it when there is no room below); a click outside closes it. */
    private fun drawAddMenu(g: GuiGraphicsExtractor, mx: Int, my: Int, uiW: Int, uiH: Int) {
        region(0, 0, uiW, uiH) { menuOpen = false }
        val added = cfg.general.chatHiders.mapTo(HashSet()) { it.kind }
        val itemH = 30
        val h = 8 + MessageHiders.presets.size * itemH
        val x0 = menuAnchor[0]
        val x1 = x0 + MENU_W
        val below = menuAnchor[3] + 2
        val y0 = if (below + h <= uiH - 4) below else (menuAnchor[1] - 2 - h).coerceAtLeast(4)
        panel(g, x0, y0, x1, y0 + h, MENU_BG, MENU_RING, SoulPanel.MEDIUM)
        region(x0, y0, x1, y0 + h) {}
        var iy = y0 + 4
        for (preset in MessageHiders.presets) {
            val done = preset.kind in added
            val over = !done && mx in x0 + 4..x1 - 4 && my in iy..iy + itemH
            if (over) roundRect(g, x0 + 4, iy, x1 - 4, iy + itemH, TAB_HOVER, SoulRenderPipelines.ROUND_SMALL)
            val dim = if (done) 0x8C else 0xFF
            drawTextV(g, preset.name, x0 + 12, iy + 3, iy + 16, (dim shl 24) or (Theme.TEXT and 0xFFFFFF), fBody, MsdfFonts.menuSemibold)
            drawTextV(g, preset.line, x0 + 12, iy + 16, iy + itemH - 2, (dim shl 24) or (Theme.TEXT_DIM and 0xFFFFFF), fCaption)
            if (done) {
                drawTextV(g, "Added", x1 - 12 - textWidth("Added", fCaption), iy + 3, iy + 16, Theme.ACCENT, fCaption)
            } else {
                region(x0 + 4, iy, x1 - 4, iy + itemH) {
                    MessageHiders.add(preset.kind)
                    menuOpen = false
                }
            }
            iy += itemH
        }
    }

    // ---------------------------------------------------------------- input

    override fun onAction(id: String) {
        if (id == ConfigRegistry.MOVE_GUI) {
            commit()
            minecraft?.setScreenAndShow(HudMoveScreen(this))
        }
    }

    override fun handleExtraKey(event: KeyEvent): Boolean {
        if (menuOpen && event.key() == InputConstants.KEY_ESCAPE) {
            menuOpen = false
            return true
        }
        return false
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val s = SoulUi.factor()
        val target = scrollTargetAt((mouseX / s).roundToInt(), (mouseY / s).roundToInt())
        if (target != null) {
            target.state.scrollBy(-scrollY.toFloat() * SCROLL_STEP)
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    /** Minecraft's options file is written once, when the window goes away, not on every slider step. */
    override fun removed() {
        super.removed()
        if (heightsChanged) {
            heightsChanged = false
            options.save()
        }
    }

    override fun onClose() {
        commit()
        val target = parent
        if (target != null) minecraft?.setScreenAndShow(target) else super.onClose()
    }
}
