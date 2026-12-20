package com.soulreturns.features.chat

import com.soulreturns.config.ConfigManager
import com.soulreturns.config.GeneralConfig
import com.soulreturns.config.NucleusConfig
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.util.Locale
import kotlin.math.roundToInt

class ChatSettingsScreen private constructor(private val parent: Screen?) : KitScreen(Component.literal("Chat settings")) {
    companion object {
        fun create(parent: Screen?): Screen = ChatSettingsScreen(parent)

        @JvmStatic
        fun open() {
            val mc = Minecraft.getInstance()
            mc.setScreenAndShow(create(mc.gui.screen()))
        }

        private val pages = listOf("Chat window" to "panel", "Behavior" to "sliders", "Direct messages" to "lock", "Feature messages" to "spark", "Message hiders" to "eyeoff")
        private val defaults by lazy { SoulConfig() }
    }

    private val page = state(0)
    private val typing = state(true)
    private val messages = ChatMessagesPanel(tree)
    private val options = Minecraft.getInstance().options
    private var heightsChanged = false
    private var lastConfig = cfg
    private var lastCount = -1
    private var ticks = 0

    // Chat itself would draw the input and history twice under this window.
    override val underlay: Screen? get() = parent?.takeUnless { it is ChatScreen }

    override fun init() {
        parent?.init(width, height)
        tree.invalidate()
    }

    override fun extractBlurredBackground(g: GuiGraphicsExtractor) {
        if (parent !is ChatScreen) super.extractBlurredBackground(g)
    }

    override fun isPauseScreen(): Boolean = parent?.isPauseScreen ?: false

    override fun tick() {
        if (lastConfig !== cfg) {
            lastConfig = cfg
            tree.invalidate()
        }
        if (page.peek() == 2) messages.tick()
        if (page.peek() == 4 && ++ticks % 20 == 0) {
            val count = cfg.general.chatHiders.sumOf { MessageHiders.hiddenToday(it.kind) }
            if (count != lastCount) {
                lastCount = count
                tree.invalidate()
            }
        }
    }

    override fun KitBuilder.build() {
        val w = (tree.width - 16).coerceIn(1, 750)
        val h = (tree.height - 16).coerceIn(1, 450)
        val compact = w < 640
        val selected = page.value
        stack {
            box(0f, 0) {}.onClick { onClose() }
            center {
                surface(SurfaceStyle.WINDOW) {
                    row(align = Align.STRETCH) {
                        windowRail(if (compact) 54 else 166) {
                            column(gap = 4) {
                                row(gap = 9) {
                                    icon(icon("chat"), 18, Tokens.Accent.LIGHT)
                                    if (!compact) text("Chat settings", Tokens.Type.TITLE)
                                }.fixedHeight(40).padHV(8, 0)
                                scroll {
                                    column(gap = 4) {
                                        for ((i, entry) in pages.withIndex()) {
                                            val (title, symbol) = entry
                                            railItem(if (compact) "" else title, icon(symbol), i == selected) { page.value = i }
                                                .fixedHeight(32).label(title).apply { if (compact) tooltip(title) }
                                        }
                                    }.pad(10)
                                }.grow()
                                if (!compact) keyHint("Esc", action = "Back").padHV(18, 8)
                            }.padHV(0, 12).grow()
                        }
                        column(gap = 8) {
                            row(gap = 8) {
                                text(pages[selected].first, Tokens.Type.PAGE_TITLE).grow().shrinks()
                                if (selected == 0) button("Move GUI", icon("move")) { HudEditor.open(this@ChatSettingsScreen) }.enabled(cfg.general.soulChat)
                                iconButton(icon("close"), "Close", spin = true) { onClose() }
                            }.fixedHeight(40).pad(6, 0, 0, 0)
                            scroll {
                                column(gap = 10) {
                                    when (selected) {
                                        0 -> windowPage()
                                        1 -> behavior()
                                        2 -> with(messages) { content() }
                                        3 -> features()
                                        4 -> hiders()
                                    }
                                }.pad(0, 0, 8, 8)
                            }.key("page-$selected").grow()
                        }.pad(18, 12, 12, 12).grow()
                    }.grow()
                }.pad(0).sized(w, h).enter(Enter.WINDOW)
            }
        }
    }

    private fun general(change: GeneralConfig.() -> GeneralConfig) = ConfigManager.update { copy(general = general.change()) }
    private fun nucleus(change: NucleusConfig.() -> NucleusConfig) = ConfigManager.update { copy(mining = mining.copy(nucleus = mining.nucleus.change())) }

    private fun KitBuilder.reset(title: String, action: () -> Unit) {
        iconButton(icon("restart"), "Reset $title", onClick = action).sized(24, 24).tooltip("Reset to default")
    }

    private fun KitBuilder.switch(title: String, value: Boolean, default: Boolean, hint: String? = null, active: Boolean = true, change: (Boolean) -> Unit) {
        listRow(title, hint, wrap = hint != null, trailing = {
            if (active && value != default) reset(title) { change(default) }
            toggle(value, title, change).enabled(active)
        }, onClick = if (active) ({ change(!value) }) else null)
    }

    private fun KitBuilder.range(title: String, value: Int, default: Int, min: Int, max: Int, step: Int, unit: String, active: Boolean = true, deferred: Boolean = false, change: (Int) -> Unit) {
        listRow(title, trailing = {
            if (active && value != default) reset(title) { change(default) }
            slider(value.toDouble(), min.toDouble(), max.toDouble(), step.toDouble(), title, applyOnRelease = deferred,
                format = { if (unit.isEmpty()) String.format(Locale.ROOT, "%,d", it.roundToInt()) else "${it.roundToInt()} $unit" },
            ) { change(it.roundToInt()) }.fixedWidth(200).enabled(active)
        })
    }

    private fun lineHeight() = (9 * (options.chatLineSpacing().get() + 1)).toInt().coerceAtLeast(1)
    private fun lines(percent: Double) = ChatComponent.getHeight(percent) / lineHeight()
    private fun heightOption(open: Boolean) = if (open) options.chatHeightFocused() else options.chatHeightUnfocused()

    private fun KitBuilder.heightRow(open: Boolean) {
        val option = heightOption(open)
        val title = if (open) "Height while typing" else "Height while playing"
        range(title, lines(option.get()), lines(if (open) 1.0 else ChatComponent.defaultUnfocusedPct()), lines(0.0), lines(1.0), 1, "lines") {
            val base = ChatComponent.getHeight(0.0)
            val span = ChatComponent.getHeight(1.0) - base
            // Vanilla floors pixels, so target the middle of the pixel rather than its boundary.
            option.set(((it * lineHeight() - base + 0.5) / span).coerceIn(0.0, 1.0))
            heightsChanged = true
            typing.value = open
            tree.invalidate()
        }
    }

    private fun KitBuilder.windowPage() {
        val g = cfg.general
        val d = defaults.general
        val open = typing.value
        chatWindowPreview(open, lines(heightOption(open).get())) { typing.value = it }
        column {
            switch("Soul chat", g.soulChat, d.soulChat, if (g.soulChat) "Use Soul's chat window instead of Minecraft's." else "Minecraft chat still supports tabs, timestamps and copying.") { general { copy(soulChat = it) } }
            range("Width", g.chatWidth, d.chatWidth, ChatHud.MIN_WIDTH, ChatHud.MAX_WIDTH, 10, "px", g.soulChat, deferred = true) { general { copy(chatWidth = it) } }
            heightRow(false)
            heightRow(true)
            listRow("Timestamps", trailing = {
                if (g.chatTimestamps != d.chatTimestamps) reset("timestamps") { general { copy(chatTimestamps = d.chatTimestamps) } }
                val labels = ConfigRegistry.TIMESTAMP_LABELS
                dropdown(labels.getOrElse(ConfigRegistry.TIMESTAMPS.indexOf(g.chatTimestamps)) { labels.last() }, labels, "Timestamps") { label ->
                    general { copy(chatTimestamps = ConfigRegistry.TIMESTAMPS[labels.indexOf(label)]) }
                }.fixedWidth(120)
            })
            switch("Channel tabs", g.chatTabs, d.chatTabs) { general { copy(chatTabs = it) } }
            switch("Center Hypixel messages and dividers", g.chatCenter, d.chatCenter, active = g.soulChat) { general { copy(chatCenter = it) } }
        }
    }

    private fun KitBuilder.behavior() {
        val g = cfg.general
        val d = defaults.general
        text("These settings work in both Soul and Minecraft chat.", color = Tokens.Text.SECONDARY, wrap = true).padHV(8, 0)
        surface(SurfaceStyle.TILE) {
            switch("Copy on right click", g.chatCopy, d.chatCopy, "Hold Ctrl to copy one line or Shift to include color codes.") { general { copy(chatCopy = it) } }
            separator()
            switch("Compact chat", g.compactChat, d.compactChat, "Show repeated messages once with a counter.") { general { copy(compactChat = it) } }
            range("Stack repeats within", g.compactChatSeconds, d.compactChatSeconds, 5, 600, 5, "s", g.compactChat) { general { copy(compactChatSeconds = it) } }
        }.pad(6)
        surface(SurfaceStyle.TILE) {
            range("Messages kept", g.chatHistory, d.chatHistory, 100, 100000, 100, "") { general { copy(chatHistory = it) } }
            text("Minecraft normally keeps 100 messages.", Tokens.Type.DETAIL).pad(8, 0, 8, 6)
        }.pad(6)
    }

    private fun KitBuilder.group(title: String, body: KitBuilder.() -> Unit) {
        surface(SurfaceStyle.TILE) { collapsible(title, content = body).contentGap = 0 }.pad(6)
    }

    private fun KitBuilder.features() {
        val n = cfg.mining.nucleus
        val d = defaults.mining.nucleus
        text("Changes here also apply on each feature's settings page.", color = Tokens.Text.SECONDARY, wrap = true).padHV(8, 0)
        group("Crystal Nucleus") {
            switch("Compact nucleus chat", n.compactChat, d.compactChat) { nucleus { copy(compactChat = it) } }
            switch("Compact CRYSTAL FOUND", n.compactFound, d.compactFound, "Replace 8 lines with one. Hover for details.") { nucleus { copy(compactFound = it) } }
            switch("Compact loot bundle", n.compactLoot, d.compactLoot, "Replace about 22 lines with one. Hover for details.") { nucleus { copy(compactLoot = it) } }
            switch("Hide \"You have already obtained this Crystal!\"", n.hideAlreadyObtained, d.hideAlreadyObtained) { nucleus { copy(hideAlreadyObtained = it) } }
        }
        group("Kill Combo") {
            switch("Hide combo milestones", cfg.combo.hideComboMessages, defaults.combo.hideComboMessages, "+N Kill Combo") { ConfigManager.update { copy(combo = combo.copy(hideComboMessages = it)) } }
            switch("Hide expiry message", cfg.combo.hideExpireMessage, defaults.combo.hideExpireMessage, "Your Kill Combo has expired!") { ConfigManager.update { copy(combo = combo.copy(hideExpireMessage = it)) } }
        }
        group("Notifications") {
            switch("Show Soul notifications in chat", cfg.notifications.chatEnabled, defaults.notifications.chatEnabled) { ConfigManager.update { copy(notifications = notifications.copy(chatEnabled = it)) } }
        }
    }

    private fun KitBuilder.hiders() {
        text("Other features can still read messages you hide from chat.", color = Tokens.Text.SECONDARY, wrap = true).padHV(8, 0)
        val added = cfg.general.chatHiders
        for (hider in added) hiderCard(hider.kind, hider.enabled)
        for (preset in MessageHiders.presets) if (added.none { it.kind == preset.kind }) hiderCard(preset.kind, null)
    }

    private fun KitBuilder.hiderCard(kind: String, enabled: Boolean?) {
        val preset = MessageHiders.preset(kind)
        val name = preset?.name ?: kind
        surface(SurfaceStyle.TILE, gap = 6) {
            row(gap = 8) {
                text(name, Tokens.Type.TITLE).grow().shrinks()
                if (enabled == null) {
                    button("Add hider", icon("plus"), ButtonVariant.ACCENT) { MessageHiders.add(kind) }
                } else {
                    val count = MessageHiders.hiddenToday(kind)
                    text("Hidden $count ${if (count == 1) "time" else "times"} today", Tokens.Type.DETAIL)
                    toggle(enabled, "Hide $name") { MessageHiders.setEnabled(kind, it) }
                    iconButton(icon("trash"), "Remove $name") { MessageHiders.remove(kind) }.tooltip("Remove hider")
                }
            }
            if (preset != null) {
                box(Tokens.Radius.CONTROL, Tokens.Surface.FIELD) { text(preset.line, color = preset.color, wrap = true) }.pad(10)
                text(preset.hint, color = Tokens.Text.SECONDARY, wrap = true)
            }
        }.pad(14).key(kind)
    }

    override fun removed() {
        messages.removed()
        super.removed()
        if (heightsChanged) {
            options.save()
            heightsChanged = false
        }
    }

    override fun onClose() {
        if (parent != null) minecraft?.setScreenAndShow(parent) else super.onClose()
    }
}
