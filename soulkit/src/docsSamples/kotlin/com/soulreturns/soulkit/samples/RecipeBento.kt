package com.soulreturns.soulkit.samples

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.Presence
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.span
import com.soulreturns.soulkit.ui.state
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

// region recipe
/** A home screen; [open] goes to one of the mod's pages by id ("contests", "keybinds", …). */
class HomeDashboard(private val open: (String) -> Unit) : KitScreen(Component.literal("Home")) {
    private val features = listOf(state(true), state(false), state(true))
    private val featureNames = listOf("Run tracker", "Metal detector solver", "Commissions HUD")
    private val tools = listOf("keys" to "Keybinds", "sound" to "Sounds", "chest" to "Storage", "map" to "Waypoints")

    private fun go(id: String): () -> Unit = { open(id) }

    override fun KitBuilder.build() {
        center {
            surface(SurfaceStyle.WINDOW, gap = 14) {
                header()
                // Three columns, two rows: the first tile spans both rows.
                grid(listOf(Track.px(300), Track.fr(), Track.fr()), listOf(Track.px(112), Track.px(112)), gap = 10) {
                    tile(Tokens.Tint.BLUE, icon("sliders"), "Features", "Switch them here", onClick = go("features")) {
                        for (i in features.indices) {
                            listRow(featureNames[i], trailing = { toggle(features[i], featureNames[i]) })
                        }
                    }.span(rows = 2).pad(16).enter(Enter.RISE)
                    tile(
                        Tokens.Tint.AMBER, icon("trophy"), "Contests", "Nucleus profit · 50 runs",
                        chip = { chip("LIVE", Tokens.Tint.AMBER, dot = true) }, onClick = go("contests"),
                    ).enter(Enter.RISE)
                    tile(Tokens.Tint.GREEN, icon("users"), "Friends", "3 online", onClick = go("friends")).enter(Enter.RISE)
                    tile(Tokens.Tint.VIOLET, icon("chat"), "Messages", "2 unread", chip = { badge(2, Tokens.Tint.VIOLET) }, onClick = go("messages"))
                        .enter(Enter.RISE)
                    tile(Tokens.Tint.CYAN, icon("chart"), "Stats", "Updated a minute ago", onClick = go("stats")).enter(Enter.RISE)
                }
                caption("Tools")
                grid(Track.repeat(4), gap = 10) {
                    for ((ic, name) in tools) {
                        tile(Tokens.Tint.BLUE, icon(ic), name, compact = true, onClick = go(name.lowercase())).enter(Enter.RISE)
                    }
                }
            }.pad(22, 22, 22, 14).fixedWidth(900).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.header() {
        row(gap = 10) {
            face(Minecraft.getInstance().gameProfile, 40, presence = Presence.ONLINE)
            column(gap = 2) {
                text("Good evening", Tokens.Type.HEADING)
                text("3 friends online", Tokens.Type.DETAIL)
            }.grow().shrinks()
            // A search box that is a button: a click (or Ctrl K, below) opens the palette.
            box(Tokens.Radius.ICON_BOX, Tokens.Surface.ROW_HOVER, Tokens.Border.CONTROL, hoverFill = Tokens.Surface.CONTROL, gap = 8) {
                icon(icon("search"), 15)
                text("Search features, tools…", Tokens.Type.LABEL, Tokens.Text.DIM).grow().shrinks()
                kbd("Ctrl K")
            }.sized(280, 34).padHV(10, 0).label("Search").onClick { openSearch() }
            iconButton(icon("close"), "Close", spin = true) { onClose() }
        }
    }

    private fun openSearch() {
        // A switch stays open after Enter; the palette then asks for its items again, so the row shows its new state.
        tree.openPalette(placeholder = "Search features, tools…", keepOpen = { it.group == "Features" }) { searchItems() }
    }

    private fun searchItems(): List<PaletteItem> {
        val items = ArrayList<PaletteItem>()
        for (i in features.indices) {
            val on = features[i]
            items += PaletteItem(featureNames[i], "Features", if (on.peek()) "On" else "Off", icon("sliders")) { on.value = !on.peek() }
        }
        for ((ic, name) in tools) items += PaletteItem(name, "Tools", icon = icon(ic), action = go(name.lowercase()))
        return items
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val ctrl = event.modifiers() and (InputConstants.MOD_CONTROL or InputConstants.MOD_SUPER) != 0
        if (ctrl && event.key() == InputConstants.KEY_K && !tree.hasOverlay) {
            openSearch()
            return true
        }
        return super.keyPressed(event)
    }
}
// endregion
