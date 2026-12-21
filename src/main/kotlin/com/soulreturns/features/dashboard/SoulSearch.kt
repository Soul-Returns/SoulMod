package com.soulreturns.features.dashboard

import com.soulreturns.config.cfg
import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.config.gui.menu.MenuSearch
import com.soulreturns.config.gui.menu.RightNow
import com.soulreturns.config.gui.menu.SearchItem
import com.soulreturns.features.chat.AutoMeow
import com.soulreturns.features.chat.ChatSettingsScreen
import com.soulreturns.features.chat.MeowReveal
import com.soulreturns.features.contests.gui.ContestsNavState
import com.soulreturns.features.contests.gui.ContestsScreen
import com.soulreturns.features.cosmetics.wardrobe.WardrobeScreen
import com.soulreturns.features.dungeons.map.DungeonMapConfigScreen
import com.soulreturns.features.inventorybuttons.InventoryButtonsScreen
import com.soulreturns.features.keybinds.CommandKeybindScreen
import com.soulreturns.features.messages.MessagesScreen
import com.soulreturns.features.profileviewer.gui.ProfileViewerScreen
import com.soulreturns.features.profit.dragon.gui.DragonSessionScreen
import com.soulreturns.features.scoreboard.gui.ScoreboardSetupScreen
import com.soulreturns.features.search.SearchEverywhere
import com.soulreturns.features.updater.UpdateScreen
import com.soulreturns.platform.devaccess.DevAccess
import com.soulreturns.platform.updater.UpdateService
import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.PaletteRanker
import com.soulreturns.soulkit.ui.PaletteState
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.sound.gui.SoundLibraryScreen
import com.soulreturns.sound.gui.SoundReplacerScreen
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import java.util.IdentityHashMap

/**
 * Soul's search palette (Ctrl K), shared by the dashboard and the settings menu: the rows of [DashboardSearch] over
 * Settings' index, plus Auto meow's door (typing exactly "meow" while it is secret unlocks it, then the prints walk to
 * its row and the cat peeks over it). Each screen runs a row its own way; [openDestination] opens the places.
 */
internal object SoulSearch {
    fun ic(name: String): KitIcon = KitIcons.find(name) ?: icon("sliders")

    /** Opens the palette in [tree]; [back] is the screen the calling menu opened over (for Right now), [run] runs a row. */
    fun open(tree: KitTree, back: Screen?, run: (SearchEntry) -> Unit): PaletteState {
        var index = index()
        val rightNow = RightNow.cards(ConfigRegistry.cards, RightNow.live(back))
        val entries = IdentityHashMap<PaletteItem, SearchEntry>()
        val order = IdentityHashMap<PaletteItem, Int>()
        var meowAt = 0L
        lateinit var st: PaletteState
        st = tree.openPalette(
            "Search features, settings, players…",
            ranker = PaletteRanker { _, item -> order[item] ?: -1 },
            decor = {
                custom(0, 0, Redraw.EVERY_FRAME) { d, n ->
                    if (meowAt == 0L) return@custom
                    val t = (System.currentTimeMillis() - meowAt) / 1000.0
                    if (t >= MeowReveal.CAT_END) {
                        meowAt = 0L
                        return@custom
                    }
                    val item = st.items.firstOrNull { entries[it]?.card?.secret == true } ?: return@custom
                    val row = st.rowOf(item) ?: return@custom
                    val panel = n.parent ?: return@custom
                    val rowTop = (row.y - tree.scrollAbove(row)).toInt()
                    val feather = 1f / SoulUi.scale
                    MeowReveal.trail(d.g, t, (panel.x - 215).toFloat(), minOf(panel.y + 468, tree.height - 30).toFloat(), (panel.x + 155).toFloat(), (rowTop + row.h - 1).toFloat(), 10, feather)
                    MeowReveal.cat(d.g, t, panel.x + panel.w - 170, rowTop + MeowReveal.CAT_OVERLAP - MeowReveal.CAT_H, feather)
                }
            },
        ) { q ->
            if (AutoMeow.unlockBySearch(q)) {
                index = index()
                meowAt = System.currentTimeMillis()
            }
            val rows = DashboardSearch.entries(q, index, rightNow, DevAccess.unlocked, { it.master?.get() == true }, ConfigRegistry::pathOf)
            entries.clear()
            order.clear()
            rows.mapIndexed { i, e ->
                val feature = e.card != null && (e.kind == SearchEntry.FEATURE || e.item?.kind == SearchItem.Kind.FEATURE)
                val tag = if (feature && e.card?.secret == true) "SECRET" else if (feature && e.card?.beta == true) "BETA" else null
                val tint = if (tag == "SECRET") Tokens.Tint.PINK else if (tag == "BETA") Tokens.Tint.AMBER else 0
                PaletteItem(e.title, e.group, e.sub, ic(e.icon), tag = tag, tagTint = tint) { run(e) }.also {
                    entries[it] = e
                    order[it] = rows.size - i
                }
            }
        }
        return st
    }

    private fun index(): List<SearchItem> = MenuSearch.index(ConfigRegistry.cards, ConfigRegistry.visibleSettingsTabs(), ConfigRegistry.optionSynonyms)

    /**
     * Opens what [id] ([DashboardSearch.DESTINATIONS]) names with [me] as the way back. "features" and "news" belong to
     * the calling screen: returns false for them (and for unknown ids).
     */
    fun openDestination(id: String, me: Screen, tree: KitTree): Boolean {
        val go: (Screen) -> Unit = { Minecraft.getInstance().setScreenAndShow(it) }
        when (id) {
            "contests" -> ContestsScreen.open(ContestsNavState.HOME, parent = me)
            "friends" -> ContestsScreen.open(ContestsNavState.FRIENDS, parent = me)
            "messages" -> if (cfg.messages.window) MessagesScreen.open(null, me) else go(SoulConfigScreen.forFeature(me, "messages"))
            "hud" -> HudEditor.open(me)
            "buttons" -> InventoryButtonsScreen.open(me)
            "keys" -> CommandKeybindScreen.open(me)
            "wardrobe" -> WardrobeScreen.open(me)
            "sp" -> lookupPrompt(tree, me)
            "more" -> tree.dialog(
                "More tools", icon = icon("tools"), width = 524, key = "more-tools",
                actions = listOf(DialogAction("Close", DialogRole.CANCEL)),
            ) {
                grid(Track.repeat(2), gap = 8) {
                    for (tool in DashboardSearch.MORE_TOOLS) {
                        tile(Tokens.Tint.BLUE, ic(tool.icon), tool.title, tool.detail, arrow = false,
                            onClick = { openDestination(tool.id, me, tree) }).key(tool.id)
                    }
                }
            }
            "scoreboard" -> ScoreboardSetupScreen.open(me)
            "sounds" -> SoundLibraryScreen.open(me)
            "replacer" -> SoundReplacerScreen.open(me)
            "search" -> SearchEverywhere.open(me)
            "map" -> go(DungeonMapConfigScreen(me))
            "dragons" -> DragonSessionScreen.open(me)
            "chat" -> go(ChatSettingsScreen.create(me))
            "update" -> {
                UpdateService.checkNow()
                go(UpdateScreen(me, UpdateScreen.AUTO))
            }
            "reload" -> tree.confirm(
                "Reload settings from disk?", "In-game changes that are not on disk would be replaced.",
                confirm = "Reload", danger = true, icon = icon("refresh"),
            ) { command(me, "soul reload") }
            "dev" -> command(me, "soul dev")
            "devbackend" -> command(me, "soul dev backend")
            else -> return false
        }
        return true
    }

    /** Runs a Soul chat command as typed (Fabric handles client commands before anything goes to the server). */
    private fun command(me: Screen, cmd: String) {
        me.onClose()
        Minecraft.getInstance().player?.connection?.sendCommand(cmd)
    }

    /** The Profile Viewer: whose profile (the own name by default). */
    private fun lookupPrompt(tree: KitTree, me: Screen) {
        val name = Minecraft.getInstance().gameProfile.name()
        val who = state("")
        tree.dialog(
            "Look up a player", "Their SkyBlock profile in the Profile Viewer. Leave it empty for your own.", icon("user"),
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction("Look up", DialogRole.PRIMARY, enabled = { DashboardSearch.lookupName(who.value.ifBlank { name }) != null }) {
                    ProfileViewerScreen.lookup(who.peek().trim(), me)
                    true
                },
            ),
        ) {
            textField(who, name, icon("user")).label("Player name")
        }
    }
}
