package com.soulreturns.soulkitexample

import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.collapsible
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.sectionHeader
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tabLabels
import com.soulreturns.soulkit.ui.tintButton
import com.soulreturns.soulkit.ui.toastStack
import com.soulreturns.soulkit.ui.window
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.util.Locale

/**
 * The example's screen: a window with two pages, "Overview" (a few controls and buttons) and "Settings" (a settings
 * page with sections and an Advanced part that stays folded). Every value is a `KitState` shared with the HUD
 * ([ExampleSettings]), so flipping a switch here changes the tracker at once.
 *
 * [parent] is the screen to return to on close (null: back to the game); [startPage] is [PAGE_OVERVIEW] or [PAGE_SETTINGS].
 */
class ExampleScreen(private val parent: Screen? = null, startPage: Int = PAGE_OVERVIEW) : KitScreen(Component.literal("SoulKit Example")) {
    /** This screen's own toasts, shown in its top right corner (the HUD has a stack of its own, `KitHud.toasts`). */
    private val toasts = KitToasts()
    private val page = state(startPage)

    override fun KitBuilder.build() {
        val w = minOf(600, tree.width - 24)
        val h = minOf(440, tree.height - 24)
        // The toast stack goes last in a stack over the window: it fills the screen and only takes input on a card.
        stack {
            center {
                window(title = "SoulKit Example", icon = icon("spark"), onClose = { onClose() }) {
                    // Read the page in a scope: switching tabs rebuilds only these two, not the window around them.
                    scope { tabLabels(PAGES, page.value, "Page") { page.value = it } }
                    scope(gap = 12) { if (page.value == PAGE_OVERVIEW) overview() else settingsPage() }
                }.sized(w, h).enter(Enter.WINDOW)
            }
            toastStack(toasts)
        }
    }

    override fun onClose() {
        if (parent != null) Minecraft.getInstance().setScreenAndShow(parent) else super.onClose()
    }

    // ---------------------------------------------------------------- overview

    private fun KitBuilder.overview() {
        text("A small mod made only with SoulKit's public API. These controls change the tracker on your HUD.", Tokens.Type.BODY, wrap = true)

        column(gap = 8) {
            sectionHeader("Tracker")
            row(gap = 12) {
                text("Show the tracker on the HUD").grow()
                toggle(ExampleSettings.hudOn, "Show the tracker on the HUD")
            }
            row(gap = 12) {
                text("Panel opacity").grow()
                slider(ExampleSettings.opacity, 20.0, 100.0, step = 5.0, label = "Panel opacity", format = ::percent).fixedWidth(180)
            }
            row(gap = 12) {
                text("Order rows by").grow()
                scope { segmented(SORTS, SORTS.indexOf(ExampleSettings.sortBy.value), "Order rows by") { ExampleSettings.sortBy.value = SORTS[it] } }
            }
        }

        column(gap = 8) {
            sectionHeader("Try it")
            row(gap = 8) {
                button("Show a toast", icon("bell")) {
                    toasts.push("Hello from SoulKit Example", "A toast of this screen's own stack.", icon("bell"), Tokens.Tint.GREEN)
                }
                button("Count a click", icon("spark"), ButtonVariant.ACCENT) { ExampleCounters.clicks.update { it + 1 } }
                button("Edit the HUD", icon("monitor"), ButtonVariant.GHOST) { HudEditor.open(this@ExampleScreen) }
            }
            scope { text("Clicks counted: ${ExampleCounters.clicks.value}", Tokens.Type.DETAIL) }
        }
    }

    // ---------------------------------------------------------------- settings

    private fun KitBuilder.settingsPage() {
        column(gap = 2) {
            sectionHeader("Tracker HUD")
            setting("Show the tracker", "On the HUD while you play", "monitor") { toggle(ExampleSettings.hudOn, "Show the tracker") }
            setting("Background", "A card behind the panel", "layout") { toggle(ExampleSettings.background, "Background") }
            setting("Panel opacity", "How much of the world shows through", "eye") {
                slider(ExampleSettings.opacity, 20.0, 100.0, step = 5.0, label = "Panel opacity", format = ::percent).fixedWidth(170)
            }
        }.key("tracker")

        column(gap = 2) {
            sectionHeader("Rows")
            setting("Order rows by", "The panel's own Sort menu changes it too", "list") {
                // A control with no state binding of its own: read the state in a scope and write it on change.
                scope { dropdown(ExampleSettings.sortBy.value, SORTS, "Order rows by") { ExampleSettings.sortBy.value = it } }
            }
        }.key("rows")

        collapsible("Advanced", initiallyOpen = false) {
            text("For tinkering; the defaults suit almost everyone.", Tokens.Type.DETAIL, wrap = true)
            setting("Count time in the air", "Off keeps the \"in the air\" row at its number", "flask") {
                toggle(ExampleSettings.countAir, "Count time in the air")
            }
            setting("Reset every setting", "Back to the defaults; cannot be undone", "restart") {
                tintButton("Reset") {
                    tree.confirm("Reset every setting?", "Every value on this page goes back to its default.", "Reset", danger = true) {
                        ExampleSettings.reset()
                        toasts.push("Settings reset", "Every value is back to its default.", icon("restart"), Tokens.State.OK)
                    }
                }
            }
        }.key("advanced")
    }

    /** One settings row: [title] and [sub] with a [control] at the right. */
    private fun KitBuilder.setting(title: String, sub: String, iconName: String, control: KitBuilder.() -> Unit) {
        listRow(title, sub, icon(iconName), trailing = { scope(block = control) }).key(title)
    }

    companion object {
        /** The page with the controls and buttons. */
        const val PAGE_OVERVIEW = 0

        /** The settings page. */
        const val PAGE_SETTINGS = 1

        private val PAGES = listOf("Overview", "Settings")
        private val SORTS = listOf("Count", "Name")
    }
}

private fun percent(v: Double): String = String.format(Locale.ROOT, "%.0f %%", v)
