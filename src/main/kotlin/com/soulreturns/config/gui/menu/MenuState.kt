package com.soulreturns.config.gui.menu

import com.soulreturns.config.ConfigManager
import com.soulreturns.config.ConfigMenuState
import com.soulreturns.config.SeenNew
import com.soulreturns.config.cfg

/** One What's-new line of a release, naming the features (`f:<card>`) or Settings tabs (`s:<tab>`) it touches. */
class ReleaseNote(val text: String, val ids: List<String>)

/**
 * NEW per mod version (spec: `RELEASES` in `mocks/config-menu/mock.js`): what each release added
 * or changed. Only the running version's set is NEW. Every release needs an entry for its exact
 * version, written with the `release-notes` skill (`make bump` refuses without it).
 */
object Releases {
    val notes: Map<String, List<ReleaseNote>> =
        mapOf(
            "0.4.0" to
                listOf(
                    ReleaseNote("Dashboard: open your tools, friends, and updates with /soul", listOf("s:interface")),
                    ReleaseNote("Party Finder: compare groups and manage Your Party", listOf("f:partyfinder")),
                    ReleaseNote("Settings and HUD editor: easier to navigate, with your setup carried over", listOf("s:interface", "s:huds")),
                    ReleaseNote("Slayers: Voidgloom laser timer and Tier V Sven target marker", listOf("f:voidgloom", "f:packmaster")),
                    ReleaseNote("Mining: worm cooldown, ready alert, and Ghost Vision", listOf("f:wormcooldown", "f:wormready", "f:ghostvision")),
                    ReleaseNote("Dungeon map: clearer markers and a live settings preview", listOf("f:dmap")),
                    ReleaseNote("Chat: channel tabs, message filters, and a live preview", listOf("f:chat", "f:chathistory")),
                    ReleaseNote("Storage: clearer page labels and steadier search results", listOf("f:storageoverlay")),
                ),
            "0.4.0-beta.5" to
                listOf(
                    ReleaseNote("Corpse locator: fewer false waypoints on mineshaft entry", listOf("f:corpselocator")),
                ),
            "0.4.0-beta.4" to
                listOf(
                    ReleaseNote("Party Finder: manage your party above the search results", listOf("f:partyfinder")),
                    ReleaseNote("Friends & Contests: Friends opens first, with a button for Contests", listOf("f:contests")),
                    ReleaseNote("HUD editor: start on General and use the arrows to switch categories", listOf("s:huds")),
                    ReleaseNote("Sounds: open the Sound replacer from the sound library", listOf("s:sounds")),
                ),
            "0.4.0-beta.3" to
                listOf(
                    ReleaseNote("Party Finder: compare dungeon groups and spot parties that already have your class", listOf("f:partyfinder")),
                    ReleaseNote("Search everywhere: exclude individual island chests from your results", listOf("f:searcheverywhere")),
                    ReleaseNote("Chat settings: preview chat while playing or typing", listOf("f:chat", "f:chathistory")),
                    ReleaseNote("Storage overlay: show or hide empty and locked pages across restarts", listOf("f:storageoverlay")),
                    ReleaseNote("Command keybinds: compare shortcuts and undo an import", listOf("s:shortcuts")),
                    ReleaseNote("Inventory buttons: undo edits with Ctrl Z", listOf("f:invbuttons")),
                    ReleaseNote("Scoreboard: reorder lines with the keyboard and undo deletions", listOf("f:scoreboard")),
                    ReleaseNote("Pet HUD: more accurate overflow XP and item colors after Autopet swaps", listOf("f:pethud")),
                ),
            "0.4.0-beta.2" to
                listOf(
                    ReleaseNote("Voidgloom laser timer: see the countdown on the boss", listOf("f:voidgloom")),
                    ReleaseNote("Worm cooldown: a 30-second timer and a separate ready alert", listOf("f:wormcooldown", "f:wormready")),
                    ReleaseNote("Command keybinds: find free keys and preview shared bindings", listOf("s:shortcuts")),
                    ReleaseNote("Scoreboard: try a preset with live preview and Undo", listOf("f:scoreboard")),
                    ReleaseNote("Inventory buttons: pick a spot, command and menu icon", listOf("f:invbuttons")),
                    ReleaseNote("Storage overlay: show page names and filter pages as you search", listOf("f:storageoverlay")),
                    ReleaseNote("Settings: drag to reorder pins and use Ctrl K to open a feature", listOf("s:interface")),
                    ReleaseNote("Packmaster Soul target: a clearer mark as the boss leaves a chief", listOf("f:packmaster")),
                ),
            "0.4.0-beta.1" to
                listOf(
                    ReleaseNote("Dashboard: /soul opens a home screen with your contest, friends, messages and tools", listOf("s:interface")),
                    ReleaseNote("Search with Ctrl K: find any feature, setting, tool or player", listOf("s:interface")),
                    ReleaseNote("Edit HUD: a new look for the editor, your HUDs stay where they are", listOf("s:interface")),
                ),
            "0.3.6-beta.5" to
                listOf(
                    ReleaseNote("Packmaster Soul target: carry mode, a mark on the flying boss and a fade setting", listOf("f:packmaster")),
                ),
            "0.3.6-beta.4" to
                listOf(
                    ReleaseNote("Packmaster Soul target: the wolf to hit in your Tier V Sven fight, outlined and tinted", listOf("f:packmaster")),
                ),
            "0.3.6-beta.3" to
                listOf(
                    ReleaseNote("Chat settings: tabs, timestamps, copy and message hiders, also for Minecraft's chat", listOf("f:chat", "f:chathistory")),
                    ReleaseNote("Compact chat: a repeated message shows once with a counter", listOf("f:compactchat")),
                    ReleaseNote("Block outline: your own color, chroma, width and see-through", listOf("f:blockoutline")),
                    ReleaseNote("Hide block break particles: no crumbs while mining", listOf("f:breakparticles")),
                ),
            "0.3.6-beta.2" to
                listOf(
                    ReleaseNote("Fire Freeze timer: when to freeze the Professor in F3/M3", listOf("f:firefreeze")),
                    ReleaseNote("Dungeon map: new look and its own settings window with a live preview", listOf("f:dmap")),
                    ReleaseNote("Forge planner: Still to gather counts lower forms toward the top form", listOf("f:searcheverywhere")),
                ),
            "0.3.6-beta.1" to
                listOf(
                    ReleaseNote("Ghost Vision: see the invisible ghosts in The Mist as a glowing model", listOf("f:ghostvision")),
                    ReleaseNote("Dark Mist: the bright floor of The Mist turns black", listOf("f:darkmist")),
                ),
            "0.3.5" to
                listOf(
                    ReleaseNote("Show cosmetics: a wardrobe, glints, badges, companions and capes that move with you", listOf("f:cosmetics")),
                    ReleaseNote("Soul messages and Chat: direct messages between SoulMod players, chat with Guild, Party and Messages tabs", listOf("f:messages", "f:chat")),
                    ReleaseNote("Profile Viewer: a Loadouts browser on the Gear page, skill icons", listOf("s:profile")),
                    ReleaseNote("Pangolin waypoints: marks every Pangolin you see in Torrhus Canyon, with optional party share", listOf("f:pangolin")),
                    ReleaseNote("Party coordinate waypoints: coordinates in party chat mark a waypoint", listOf("f:partywaypoints")),
                    ReleaseNote("Flyer bonus reminder: an alert when your Trial of Scorpius +10 Magic Find runs out", listOf("f:flyerbonus")),
                    ReleaseNote("Forge planner: mark parts as done, and Still to gather leads with what the recipes take", listOf("f:searcheverywhere")),
                ),
            "0.3.5-beta.7" to
                listOf(
                    ReleaseNote("Party coordinate waypoints: coordinates in party chat mark a waypoint", listOf("f:partywaypoints")),
                    ReleaseNote("Flyer bonus reminder: an alert when your Trial of Scorpius +10 Magic Find runs out", listOf("f:flyerbonus")),
                ),
            "0.3.5-beta.6" to
                listOf(
                    ReleaseNote("Chat: drawn by Soul, with Guild, Party and Messages tabs", listOf("f:chat")),
                    ReleaseNote("Soul messages: direct messages with links and images between SoulMod players", listOf("f:messages")),
                ),
            "0.3.5-beta.5" to
                listOf(
                    ReleaseNote("Profile Viewer: a Loadouts browser on the Gear page", listOf("s:profile")),
                ),
            "0.3.5-beta.4" to
                listOf(
                    ReleaseNote("Show cosmetics: a wardrobe with a live preview of you, and capes that move with you", listOf("f:cosmetics")),
                ),
            "0.3.5-beta.3" to
                listOf(
                    ReleaseNote("Show cosmetics: name glints, badges and companions other Soul users wear", listOf("f:cosmetics")),
                ),
            "0.3.5-beta.2" to
                listOf(
                    ReleaseNote("Forge planner: mark parts as done, and Still to gather leads with what the recipes take", listOf("f:searcheverywhere")),
                    ReleaseNote("Hide foliage: off in the Crimson Isle and the Rift unless you turn on their toggles", listOf("f:foliage")),
                    ReleaseNote("Friends & Contests: untradeable items show as ignored, runs are flagged only for a possibly wrong price", listOf("f:contests")),
                ),
            "0.3.5-beta.1" to
                listOf(
                    ReleaseNote("Pangolin waypoints: marks every Pangolin you see in Torrhus Canyon, with optional party share", listOf("f:pangolin")),
                    ReleaseNote("Commissions HUD: Only with a Royal Pigeon shows the HUD while you carry one", listOf("f:commissionshud")),
                ),
            "0.3.4" to
                listOf(
                    ReleaseNote("Scoreboard: SkyBlock's sidebar as a Soul HUD with about 140 line types, your own text rows and per-activity setups", listOf("f:scoreboard")),
                    ReleaseNote("Chroma: one softer rainbow across the whole screen, with its own settings", listOf("s:interface")),
                ),
            "0.3.3" to
                listOf(
                    ReleaseNote("Terminal solver: new look, Click in order rings the next clicks, Show title option", listOf("f:terminals")),
                    ReleaseNote("Profile Viewer sacks: every item listed, Gemstone Sack grouped, tiles jump to their sack", listOf("s:profile")),
                ),
            "0.3.2" to
                listOf(
                    ReleaseNote("Friends & Contests: add Soul friends and run Crystal Nucleus profit contests with them", listOf("f:contests")),
                    ReleaseNote("Profile Viewer rebuilt: 17 sections, player model, market value and the HOTM tree; opens with /sp", listOf("s:profile")),
                    ReleaseNote("Corpse locator: points you to Frozen Corpses and shares them with your party", listOf("f:corpselocator")),
                    ReleaseNote("Vanguard guild call: tells your guild about a Vanguard mineshaft", listOf("f:vanguardguild")),
                    ReleaseNote("Search everywhere also finds items in your sacks", listOf("f:searcheverywhere")),
                    ReleaseNote("Highlight active pet: the summoned pet stands out in the Pets menu", listOf("f:petmark")),
                    ReleaseNote("Kill Combo overlay: Combat Wisdom and coins per kill", listOf("f:combo")),
                ),
            "0.3.2-beta.6" to
                listOf(
                    ReleaseNote("Friends & Contests: add Soul friends and run contests with them, starting with Crystal Nucleus profit", listOf("f:contests")),
                ),
            "0.3.2-beta.5" to
                listOf(
                    ReleaseNote("Profile Viewer rebuilt: 17 sections, player model, market value and the HOTM tree; opens with /sp", listOf("s:profile")),
                    ReleaseNote("Use /pv: let /pv open Soul's Profile Viewer ahead of other mods", listOf("s:profile")),
                ),
            "0.3.2-beta.4" to
                listOf(
                    ReleaseNote("Vanguard guild call: tells your guild about a Vanguard mineshaft and invites whoever answers \"me\"", listOf("f:vanguardguild")),
                    ReleaseNote("Search everywhere also finds items in your sacks", listOf("f:searcheverywhere")),
                    ReleaseNote("Corpse locator: Mute the ding now silences every Organ Donor ding", listOf("f:corpselocator")),
                ),
            "0.3.2-beta.3" to
                listOf(
                    ReleaseNote("Corpse locator: shares located corpses with your party and marks any corpse you can see", listOf("f:corpselocator")),
                ),
            "0.3.2-beta.2" to
                listOf(
                    ReleaseNote("Corpse locator: points you to Frozen Corpses from the Organ Donor ding", listOf("f:corpselocator")),
                    ReleaseNote("Highlight active pet: the summoned pet stands out in the Pets menu", listOf("f:petmark")),
                ),
            "0.3.2-beta.1" to
                listOf(
                    ReleaseNote("Forge tab: compacted forms listed under their base materials", listOf("f:searcheverywhere")),
                    ReleaseNote("Kill Combo overlay: Combat Wisdom and coins, stacked per milestone", listOf("f:combo")),
                    ReleaseNote("Pet HUD: correct name and level right after summoning", listOf("f:pethud")),
                ),
            "0.3.1" to
                listOf(
                    ReleaseNote("Experimentation Table: solvers for all three games that block misclicks", listOf("f:experiments")),
                    ReleaseNote("Search everywhere: one search over island chests and storage, plus a Forge tab", listOf("f:searcheverywhere", "f:islandchests", "f:storageoverlay")),
                    ReleaseNote("Storage overlay: Ender Chest and backpacks in one searchable wall", listOf("f:storageoverlay")),
                    ReleaseNote("Commissions HUD: your commissions with their progress", listOf("f:commissionshud")),
                    ReleaseNote("Highlight completed commissions in the Commissions menu", listOf("f:commissionsdone")),
                    ReleaseNote("Hide Powder Coating particles around Divan armor", listOf("f:powdercoating")),
                ),
            "0.3.1-beta.10" to listOf(),
            "0.3.1-beta.9" to
                listOf(
                    ReleaseNote("Experimentation Table: solvers for all three games that block misclicks", listOf("f:experiments")),
                ),
            "0.3.1-beta.8" to listOf(),
            "0.3.1-beta.7" to listOf(),
            "0.3.1-beta.6" to
                listOf(
                    ReleaseNote("Search everywhere: a Forge tab that plans forge recipes from what you own", listOf("f:searcheverywhere")),
                ),
            "0.3.1-beta.5" to listOf(),
            "0.3.1-beta.4" to
                listOf(
                    ReleaseNote("Commissions HUD: your commissions with their progress", listOf("f:commissionshud")),
                    ReleaseNote("Highlight completed commissions in the Commissions menu", listOf("f:commissionsdone")),
                    ReleaseNote("Hide Powder Coating particles around Divan armor", listOf("f:powdercoating")),
                ),
            "0.3.1-beta.3" to
                listOf(
                    ReleaseNote("Search everywhere: one search over island chests and storage", listOf("f:searcheverywhere", "f:islandchests", "f:storageoverlay")),
                ),
            "0.3.1-beta.2" to
                listOf(
                    ReleaseNote("Storage overlay: Ender Chest and backpacks in one searchable wall", listOf("f:storageoverlay")),
                ),
            "0.3.1-beta.1" to
                listOf(
                    ReleaseNote("Island chests: blue slot highlights for the item you are locating", listOf("f:islandchests")),
                ),
            "0.3.0" to
                listOf(
                    ReleaseNote("Terminal solver: all six F7/M7 terminals show what to click", listOf("f:terminals")),
                    ReleaseNote("Device solvers: Simon Says, Lights, Arrow Align and Sharpshooter", listOf("f:devices")),
                    ReleaseNote("Leap menu: teammate tiles with locations and dungeon map highlighting", listOf("f:leapmenu", "f:dmap")),
                    ReleaseNote("Archer roles: your next objective and who to leap to in F7/M7", listOf("f:archerroles", "f:leapmenu")),
                    ReleaseNote("Island chests: search stored items and enchantments, share with your co-op", listOf("f:islandchests")),
                    ReleaseNote("Boss timers: pad tick, crush window, Storm phases and Goldor countdowns", listOf("f:bosstimers")),
                    ReleaseNote("Dragon spawn countdown and Goldor's section not open warning", listOf("f:dragoncountdown", "f:sectionwarning")),
                    ReleaseNote("Hide fire and the Haunted Skulls from Soulweaver Gloves", listOf("f:hidefire", "f:soulskulls")),
                ),
            "0.3.0-beta.6" to
                listOf(
                    ReleaseNote("Island chests: search books by enchantment and see their names and levels", listOf("f:islandchests")),
                    ReleaseNote("Island chests: compact locator, Escape to cancel, sharing defaults on", listOf("f:islandchests")),
                ),
            "0.3.0-beta.5" to
                listOf(
                    ReleaseNote("Island chests: one search key, also editable in /soul keybinds", listOf("f:islandchests")),
                    ReleaseNote("Updates: restart prompt appears in-game only while idle", listOf("s:about")),
                ),
            "0.3.0-beta.4" to
                listOf(
                    ReleaseNote("Island chests: find stored items and share remembered chests with your co-op", listOf("f:islandchests")),
                    ReleaseNote("Archer roles: your next objective and who to leap to in F7/M7", listOf("f:archerroles", "f:leapmenu")),
                ),
            "0.3.0-beta.3" to
                listOf(
                    ReleaseNote("Leap menu: marks the hovered teammate on the dungeon map, tiles show at once", listOf("f:leapmenu", "f:dmap")),
                    ReleaseNote("Dungeon map: class colors match the leap menu", listOf("f:dmap")),
                    ReleaseNote("Updates: the update window opens before the main menu", listOf("s:about")),
                    ReleaseNote("Boss timers: terminals countdown and death tick exact to the tick", listOf("f:bosstimers")),
                    ReleaseNote("Dragon spawn countdown ends on time on Hypixel", listOf("f:dragoncountdown")),
                    ReleaseNote("Terminal solver: Melody ignores teammates' sounds more reliably", listOf("f:terminals")),
                ),
            "0.3.0-beta.2" to
                listOf(
                    ReleaseNote("Leap menu: Spirit Leap with each class in its own corner and where everyone is", listOf("f:leapmenu")),
                    ReleaseNote("Dragon spawn countdown for M7 phase 5", listOf("f:dragoncountdown")),
                    ReleaseNote("Section not open warning for Goldor's phase", listOf("f:sectionwarning")),
                    ReleaseNote("Boss timers: terminals-open countdown, steadier crush and death tick", listOf("f:bosstimers")),
                    ReleaseNote("Device solvers: Lights handles a grid lit in Storm's phase", listOf("f:devices")),
                ),
            "0.3.0-beta.1" to
                listOf(
                    ReleaseNote("Terminal solver: Goldor's terminals in a clear Soul window", listOf("f:terminals")),
                    ReleaseNote("Device solvers: Simon Says, Lights, Arrow Align and Sharpshooter", listOf("f:devices")),
                    ReleaseNote("Boss timers: pad tick, crush window and Storm's phases at your crosshair", listOf("f:bosstimers")),
                    ReleaseNote("Hide Soulweaver skulls in dungeons", listOf("f:soulskulls")),
                    ReleaseNote("Hide fire: no flames on your screen or on burning entities", listOf("f:hidefire")),
                ),
            "0.2.1" to
                listOf(
                    ReleaseNote("Auto size: picks the UI size that fits your monitor", listOf("s:interface")),
                    ReleaseNote("Updates show on the title screen, with a one-time question about automatic updates", listOf("s:about")),
                ),
            "0.1.2" to
                listOf(
                    ReleaseNote("Equipment beside your armor, optionally inside the inventory frame", listOf("f:equipment")),
                    ReleaseNote("Inventory buttons: fixed rings around the inventory plus screen-edge spots", listOf("f:invbuttons")),
                    ReleaseNote("Move GUI rebuilt: attach HUDs to each other and to vanilla elements", listOf("s:huds")),
                    ReleaseNote("Crystal Hollows weather: mute the sounds and hide the visuals separately", listOf("f:weathermute", "f:weatherhide")),
                    ReleaseNote("Scavenged tools counter for Metal Detector runs", listOf("f:toolscounter")),
                    ReleaseNote("Pet HUD: your active pet with its level, XP bar and XP per hour", listOf("f:pethud")),
                    ReleaseNote("Pause menu: Soul GUI and Soul Config buttons", listOf("s:shortcuts")),
                ),
        )

    fun of(version: String): List<ReleaseNote> = notes[version].orEmpty()

    /**
     * The release whose notes the dashboard shows for [version]: its own, or on a dev build without an entry of its own
     * (`….dev`) the newest release's (the first entry).
     */
    fun shownVersion(version: String): String =
        if (version in notes || !version.endsWith(".dev")) version else notes.keys.firstOrNull() ?: version
}

/** Pure rules of the menu state, unit-tested; [MenuState] applies them to the live config. */
object MenuRules {
    const val RECENT_MAX = 6

    fun withRecent(state: ConfigMenuState, cardId: String): ConfigMenuState {
        if (state.recent.firstOrNull() == cardId) return state
        return state.copy(recent = (listOf(cardId) + state.recent.filter { it != cardId }).take(RECENT_MAX))
    }

    fun withPinToggled(state: ConfigMenuState, cardId: String): ConfigMenuState =
        state.copy(pins = if (cardId in state.pins) state.pins - cardId else state.pins + cardId)

    /** Moves [cardId] to [index] in the pin order (index counted without it). */
    fun withPinMoved(state: ConfigMenuState, cardId: String, index: Int): ConfigMenuState {
        if (cardId !in state.pins) return state
        val rest = state.pins.filter { it != cardId }.toMutableList()
        rest.add(index.coerceIn(0, rest.size), cardId)
        return state.copy(pins = rest)
    }

    fun newIds(version: String): List<String> = Releases.of(version).flatMap { it.ids }

    fun seenIds(state: ConfigMenuState, version: String): List<String> = if (state.seenNew.version == version) state.seenNew.ids else emptyList()

    /** NEW = in [version]'s release and not seen yet (panel opened, toggled, reached via search, tab visited). */
    fun isNew(state: ConfigMenuState, version: String, id: String): Boolean = id in newIds(version) && id !in seenIds(state, version)

    fun withSeen(state: ConfigMenuState, version: String, id: String): ConfigMenuState {
        if (!isNew(state, version, id)) return state
        return state.copy(seenNew = SeenNew(version, seenIds(state, version) + id))
    }

    /** A What's-new line is NEW while any id it names is unseen; seen lines stay listed, just without the emphasis. */
    fun isNoteNew(state: ConfigMenuState, version: String, note: ReleaseNote): Boolean = note.ids.any { isNew(state, version, it) }

    /** The jump target of a line: its first unseen id, else its first id (the line stays clickable once seen). */
    fun noteTarget(state: ConfigMenuState, version: String, note: ReleaseNote): String =
        note.ids.firstOrNull { isNew(state, version, it) } ?: note.ids.first()
}

/** The live menu state in `config.json` (`menu`), changed through [MenuRules]. */
object MenuState {
    val version: String get() = com.soulreturns.Soul.modVersion

    private fun update(block: (ConfigMenuState) -> ConfigMenuState) {
        val now = cfg.menu
        val next = block(now)
        if (next != now) ConfigManager.update { copy(menu = next) }
    }

    /** A feature was toggled or edited in the menu: Recently changed, and it counts as seen. */
    fun touch(cardId: String) = update { MenuRules.withSeen(MenuRules.withRecent(it, cardId), version, "f:$cardId") }

    fun togglePin(cardId: String) = update { MenuRules.withPinToggled(it, cardId) }

    fun movePin(cardId: String, index: Int) = update { MenuRules.withPinMoved(it, cardId, index) }

    fun isNew(id: String): Boolean = MenuRules.isNew(cfg.menu, version, id)

    fun markSeen(id: String) = update { MenuRules.withSeen(it, version, id) }

    fun set(block: ConfigMenuState.() -> ConfigMenuState) = update { it.block() }
}
