package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitKeyCombo
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.colorButton
import com.soulreturns.soulkit.ui.collapsible
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.keyCapture
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.sectionHeader
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tintButton
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.window
import net.minecraft.client.gui.screens.Screen
import java.util.Locale

/** The settings example's values: they outlive the screen, so reopening it shows what was set last. */
private object SettingsValues {
    val showHud = state(true)
    val language = state("English")
    val accent = state(ChromaColor(Tokens.Accent.BASE))
    val opacity = state(80.0)
    val compact = state(false)
    val openMenu = state<KitKeyCombo?>(MENU_KEY)
    val quickSearch = state<KitKeyCombo?>(SEARCH_KEY)
    val peek = state<KitKeyCombo?>(null)
    val friendJoins = state(true)
    val partyInvites = state(true)
    val sound = state("Pling")
    val debug = state(false)
    val budget = state(6.0)
    val logLevel = state("Info")

    /** Puts every value back to its default (the UI scale is SoulKit's own setting and stays). */
    fun reset() {
        showHud.value = true
        language.value = "English"
        accent.value = ChromaColor(Tokens.Accent.BASE)
        opacity.value = 80.0
        compact.value = false
        openMenu.value = MENU_KEY
        quickSearch.value = SEARCH_KEY
        peek.value = null
        friendJoins.value = true
        partyInvites.value = true
        sound.value = "Pling"
        debug.value = false
        budget.value = 6.0
        logLevel.value = "Info"
    }
}

private val MENU_KEY = KitKeyCombo(Keys.A + ('M' - 'A'), Keys.CTRL)
private val SEARCH_KEY = KitKeyCombo(Keys.A + ('K' - 'A'), Keys.CTRL)
private val LANGUAGES = listOf("English", "Deutsch", "Español", "Français", "Italiano", "Nederlands", "Polski", "Português")
private val SOUNDS = listOf("Pling", "Bell", "Chime", "Experience orb", "Note block", "None")
private val LOG_LEVELS = listOf("Error", "Warn", "Info", "Debug", "Trace")
private val MAIN_SECTIONS = listOf("General", "Appearance", "Controls", "Notifications")
private const val ADVANCED = "Advanced"

/** One row of the settings page: where it sits, what it says, what the search matches and its control. */
private class SettingRow(
    val section: String,
    val title: String,
    val sub: String,
    val icon: String,
    val keywords: String,
    val click: (() -> Unit)? = null,
    val control: KitBuilder.() -> Unit,
) {
    private val haystack = (section + " " + title + " " + sub + " " + keywords).lowercase(Locale.ROOT)

    fun matches(query: String): Boolean = haystack.contains(query)
}

/**
 * The settings example: a search field that filters the rows as you type, sections of list rows with a toggle, sliders
 * (the UI scale applies on release, for real), dropdowns, a chroma-capable color button and key bindings, and an
 * Advanced section that stays folded until opened. Every value lives in a [com.soulreturns.soulkit.ui.KitState].
 */
internal class SettingsExample(back: Screen?) : ExampleScreen(back, "SoulKit settings") {
    private val query = state("")
    private val settingRows: List<SettingRow> by lazy { rows() }

    override fun KitBuilder.build() {
        frame(760, 600) { w, h ->
            window(
                title = "Settings",
                icon = icon("sliders"),
                actions = {
                    textField(query, "Search settings", icon("search"))
                        .also { f ->
                            f.autoFocus = true
                            // Esc clears the search first, then closes.
                            f.onKey = { k, _ -> if (k == Keys.ESCAPE && query.peek().isNotEmpty()) { query.value = ""; true } else false }
                        }
                        .fixedWidth(220).key("search")
                },
                onClose = { onClose() },
                footer = {
                    dot(Tokens.State.OK, pulse = false)
                    text("Changes apply at once", Tokens.Type.DETAIL)
                    spacer()
                    kbd("Esc")
                    scope { text(if (query.select { it.isEmpty() }) "close" else "clear search", Tokens.Type.DETAIL) }
                },
            ) {
                scope { rowsFor(query.select(::matches)) }
            }.sized(w, h).enter(Enter.WINDOW)
        }
    }

    /** A match set, not the query itself: more typing that leaves the same rows visible does not rebuild them. */
    private fun matches(query: String): Int {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return -1
        var mask = 0
        for (i in settingRows.indices) if (settingRows[i].matches(q)) mask = mask or (1 shl i)
        return mask
    }

    private fun KitBuilder.rowsFor(mask: Int) {
        val rows = settingRows
        if (mask == -1) {
            for (s in MAIN_SECTIONS) {
                column(gap = 2) {
                    sectionHeader(s)
                    for (r in rows) if (r.section == s) settingRow(r)
                }.key("section-$s")
            }
            val advanced = rows.filter { it.section == ADVANCED }
            collapsible(ADVANCED, initiallyOpen = false, trailing = { chip(advanced.size.toString(), Tokens.Tint.BLUE) }) {
                text("For tinkering; the defaults suit almost everyone.", Tokens.Type.DETAIL, wrap = true)
                for (r in advanced) settingRow(r)
            }.key("advanced")
            return
        }
        val found = rows.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
        if (found.isEmpty()) {
            scope {
                emptyState(
                    icon("search"), "No setting matches \"${query.value.trim()}\"", "Try another word, or clear the search to see every section.",
                    actionLabel = "Clear search", onAction = { query.value = "" },
                ).limits(minH = 220)
            }
            return
        }
        // Matches stay under their section's header, Advanced ones included (open, so nothing is hidden).
        for (s in MAIN_SECTIONS + ADVANCED) {
            val inSection = found.filter { it.section == s }
            if (inSection.isEmpty()) continue
            column(gap = 2) {
                sectionHeader(s)
                for (r in inSection) settingRow(r)
            }.key("found-$s")
        }
    }

    private fun KitBuilder.settingRow(r: SettingRow) {
        listRow(r.title, r.sub, icon(r.icon), trailing = { scope(block = r.control) }, onClick = r.click).key(r.title)
    }

    private fun rows(): List<SettingRow> {
        val v = SettingsValues
        return listOf(
            SettingRow("General", "Show the HUD", "Trackers and timers over the world", "eye", "overlay display", { v.showHud.value = !v.showHud.peek() }) {
                toggle(v.showHud, "Show the HUD")
            },
            SettingRow("General", "UI scale", "Applies when you let go of the slider", "monitor", "size zoom bigger smaller") {
                slider(SoulUi.scale.toDouble(), 1.0, 3.0, step = 0.5, label = "UI scale", ticks = true, applyOnRelease = true, format = { Gallery.fmt(it.toFloat()) + "x" }) { s ->
                    SoulKitSettings.update { it.copy(uiScale = s.toFloat()) }
                    tree.invalidate()
                }.fixedWidth(170)
            },
            SettingRow("General", "Language", "Menus and messages", "book", "locale translation") {
                dropdown(v.language.value, LANGUAGES, "Language") { v.language.value = it }
            },
            SettingRow("Appearance", "Accent color", "Buttons, switches and highlights; chroma cycles it", "spark", "colour theme rainbow chroma") {
                colorButton(v.accent.value, alpha = false, chroma = true) { v.accent.value = it }
            },
            SettingRow("Appearance", "Panel opacity", "How much of the world shows through", "layout", "transparency background alpha") {
                slider(v.opacity, 20.0, 100.0, step = 5.0, label = "Panel opacity", format = { String.format(Locale.ROOT, "%.0f %%", it) })
                    .fixedWidth(170)
            },
            SettingRow("Appearance", "Compact rows", "Less space between list rows", "list", "dense density spacing", { v.compact.value = !v.compact.peek() }) {
                toggle(v.compact, "Compact rows")
            },
            SettingRow("Controls", "Open the menu", "Esc cancels recording. When idle, press Delete or right-click for Clear.", "keys", "keybind hotkey shortcut") {
                keyCapture(v.openMenu.value, "Open the menu") { v.openMenu.value = it }
            },
            SettingRow("Controls", "Quick search", "Search settings, tools and players", "search", "keybind hotkey shortcut find") {
                keyCapture(v.quickSearch.value, "Quick search") { v.quickSearch.value = it }
            },
            SettingRow("Controls", "Hold to peek", "Shows hidden panels while held", "eyeoff", "keybind hotkey shortcut") {
                keyCapture(v.peek.value, "Hold to peek") { v.peek.value = it }
            },
            SettingRow("Notifications", "Friend joins", "A toast when a friend comes online", "users", "toast alert online", { v.friendJoins.value = !v.friendJoins.peek() }) {
                toggle(v.friendJoins, "Friend joins")
            },
            SettingRow("Notifications", "Party invites", "A toast with Accept and Decline", "bell", "toast alert party", { v.partyInvites.value = !v.partyInvites.peek() }) {
                toggle(v.partyInvites, "Party invites")
            },
            SettingRow("Notifications", "Alert sound", "Played with every toast", "sound", "audio noise volume") {
                dropdown(v.sound.value, SOUNDS, "Alert sound") { v.sound.value = it }
            },
            SettingRow(ADVANCED, "Debug overlay", "Frame times and node counts in a corner", "flask", "developer performance fps", { v.debug.value = !v.debug.peek() }) {
                toggle(v.debug, "Debug overlay")
            },
            SettingRow(ADVANCED, "Frame budget", "Work per frame before the rest waits", "chart", "performance milliseconds lag") {
                slider(v.budget, 1.0, 16.0, step = 1.0, label = "Frame budget", format = { String.format(Locale.ROOT, "%.0f ms", it) })
                    .fixedWidth(170)
            },
            SettingRow(ADVANCED, "Log level", "How much goes to the log file", "page", "logging verbose debug") {
                dropdown(v.logLevel.value, LOG_LEVELS, "Log level") { v.logLevel.value = it }
            },
            SettingRow(ADVANCED, "Reset every setting", "Back to the defaults; cannot be undone", "restart", "defaults clear factory") {
                tintButton("Reset") {
                    tree.confirm("Reset every setting?", "Every value on this page goes back to its default.", "Reset", danger = true) {
                        SettingsValues.reset()
                        toasts.push("Settings reset", "Every value is back to its default.", icon("restart"), Tokens.State.OK)
                    }
                }
            },
        )
    }
}
