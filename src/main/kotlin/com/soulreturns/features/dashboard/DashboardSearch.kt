package com.soulreturns.features.dashboard

import com.soulreturns.config.gui.menu.MenuSearch
import com.soulreturns.config.gui.menu.SearchItem
import com.soulreturns.config.gui.model.FeatureCard
import com.soulreturns.soulkit.ui.PaletteRanking

/**
 * A place the dashboard opens: a screen, a tool or a command. [id] names what the screen does with it; [cmd] is the
 * chat command that reaches the same place (shown as the palette row's sub text when there is no [sub]).
 */
internal class Destination(
    val id: String,
    val title: String,
    val icon: String,
    val cmd: String?,
    val keywords: String = "",
    val group: String = DashboardSearch.JUMP,
    /** Developer-only: listed only while developer access is unlocked. */
    val dev: Boolean = false,
    val detail: String? = null,
)

/** One palette row: what it does ([kind]) and what it points at. */
internal class SearchEntry(
    val kind: Int,
    val title: String,
    val group: String,
    val sub: String?,
    val icon: String,
    val keywords: String = "",
    val destination: Destination? = null,
    val item: SearchItem? = null,
    val card: FeatureCard? = null,
    /** The player name of a [LOOKUP]. */
    val player: String? = null,
) {
    companion object {
        /** Enter opens a screen or runs the command. */
        const val OPEN = 0

        /** Enter jumps to a setting, a feature or a page in Settings. */
        const val JUMP = 1

        /** Enter opens the feature's card in Settings (never flips its switch). */
        const val FEATURE = 2

        /** Enter opens the Profile Viewer for [player]. */
        const val LOOKUP = 3
    }
}

/**
 * The dashboard's palette (Ctrl K and the search pill): features and settings from Settings' own search index and
 * ranking ([MenuSearch], with its dedupe), the dashboard's screens, tools and commands, and "look up <player>". Pure:
 * the caller passes the index, what matters right now and whether developer entries may show.
 */
internal object DashboardSearch {
    const val NOW = "Right now"
    const val FEATURES = "Features"
    const val SETTINGS = "Settings"
    const val PAGES = "Settings pages"
    const val JUMP = "Jump to"
    const val COMMANDS = "Commands"
    const val PLAYERS = "Players"
    const val DEV = "Developer"

    /** Minecraft names: 1-16 letters, digits and underscores. */
    private val NAME = Regex("[A-Za-z0-9_]{1,16}")

    val DOCK = listOf(
        Destination("hud", "Edit HUD", "layout", "/soul gui", "move gui huds place"),
        Destination("buttons", "Inventory Buttons", "grid", "/soul buttons", "inventory shortcuts"),
        Destination("keys", "Keybinds", "keys", "/soul keybinds", "keys shortcuts commands"),
        Destination("sp", "Profile Viewer", "user", "/sp", "profile stats player lookup"),
        Destination("map", "Dungeon map", "map", "/soul map", "dungeons map settings"),
        Destination("more", "More tools", "more", null, "other tools"),
    )

    val MORE_TOOLS = listOf(
        Destination("scoreboard", "Scoreboard", "list", "/soul scoreboard", "sidebar", detail = "Customize your sidebar"),
        Destination("sounds", "Sounds", "sound", "/soul sounds", "sound library audio", detail = "Browse game sounds"),
        Destination("search", "Search everywhere", "chest", "/soul search", "items storage chests find forge", detail = "Find any item you own"),
        Destination("chat", "Chat settings", "chat", null, "chat tabs timestamps", detail = "Tabs, timestamps and filters"),
        Destination("dragons", "Dragon loot", "chart", "/soul dragons", "dragon profit session", detail = "Track dragon loot and profit"),
        Destination("replacer", "Sound replacer", "music", "/soul sounds replacer", "replace sounds audio", detail = "Swap any game sound"),
    )

    val DESTINATIONS = listOf(
        Destination("features", "Features & Settings", "sliders", "/soul config", "settings options config menu"),
        Destination("contests", "Contests", "trophy", "/soul contests", "race leaderboard"),
        Destination("friends", "Friends", "users", "/soul friends", "players requests"),
        Destination("messages", "Messages", "chat", "/soul messages", "dm msg direct"),
        Destination("wardrobe", "Wardrobe", "cape", "/soul cosmetics", "cosmetics cape badge glint companion"),
    ) + DOCK + MORE_TOOLS + listOf(
        Destination("news", "What's new", "spark", null, "changelog release notes"),
        Destination("update", "Check for updates", "download", "/soul update check", "update version", COMMANDS),
        Destination("reload", "Reload settings from disk", "refresh", "/soul reload", "reload config", COMMANDS),
        Destination("dev", "Developer commands", "tools", "/soul dev", "debug", DEV, dev = true),
        Destination("devbackend", "Backend diagnostics", "cloud", "/soul dev backend", "debug realtime", DEV, dev = true),
    )

    /**
     * The palette's rows for [query], in the order they show (groups in order, best first in each). [index] is
     * Settings' search index, [rightNow] the features that matter where the player is (an empty query lists their
     * switches), [isOn] reads a feature's switch, [pathOf] gives a feature's place ("Mining › Crystal Hollows").
     */
    fun entries(
        query: String,
        index: List<SearchItem>,
        rightNow: List<FeatureCard>,
        devUnlocked: Boolean,
        isOn: (FeatureCard) -> Boolean,
        pathOf: (FeatureCard) -> String,
    ): List<SearchEntry> {
        val dests = DESTINATIONS.filter { devUnlocked || !it.dev }
        val q = query.trim()
        val out = ArrayList<SearchEntry>()
        if (q.isEmpty()) {
            for (c in rightNow.filter { it.master != null }.take(5)) out += feature(c, NOW, isOn, pathOf)
            for (d in dests) if (d.group != DEV) out += open(d)
            return out
        }
        // A place matches at a word start of its title, keywords or command; letters merely in order are too loose here.
        val scored = dests.map { it to score(q, it) }.filter { it.second >= PaletteRanking.WORD - PaletteRanking.KEYWORD_PENALTY }.sortedByDescending { it.second }
        val jumps = scored.filter { it.first.group == JUMP }
        val strong = (jumps.firstOrNull()?.second ?: -1) >= PaletteRanking.WORD
        if (strong) jumps.forEach { out += open(it.first) }
        val shown = jumps.mapTo(HashSet()) { it.first.title.lowercase() }
        // Settings' own order lists features first; here the group whose best row matches by its name leads, so
        // "timestamps" puts the Timestamps setting before the Chat feature that only has it as a keyword.
        val found = LinkedHashMap<String, ArrayList<SearchEntry>>()
        for (g in MenuSearch.results(index, q, rightNow)) {
            for (it in g.items) {
                val card = it.card
                if (it.kind == SearchItem.Kind.FEATURE && card != null) {
                    if (card.name.lowercase() in shown) continue
                    found.getOrPut(FEATURES) { ArrayList() } += if (card.master != null) feature(card, FEATURES, isOn, pathOf) else jump(it, FEATURES)
                } else if (it.kind == SearchItem.Kind.PAGE) {
                    found.getOrPut(PAGES) { ArrayList() } += jump(it, PAGES)
                } else {
                    found.getOrPut(SETTINGS) { ArrayList() } += jump(it, SETTINGS)
                }
            }
        }
        found.values.sortedByDescending { rows -> rows.maxOf { PaletteRanking.score(q, it.title) } }.forEach { out += it }
        if (!strong) jumps.forEach { out += open(it.first) }
        scored.filter { it.first.group != JUMP }.forEach { out += open(it.first) }
        lookupName(q)?.let { out += SearchEntry(SearchEntry.LOOKUP, "Look up $it", PLAYERS, "Profile Viewer", "user", player = it) }
        return regroup(out)
    }

    /** "Kibo_" or "/sp Kibo_" / "sp Kibo_" → the name; null when the query cannot be a player name. */
    fun lookupName(query: String): String? {
        val q = query.trim().removePrefix("/").let { if (it.startsWith("sp ", ignoreCase = true)) it.substring(3).trim() else it }
        return q.takeIf { NAME.matches(it) }
    }

    private fun score(q: String, d: Destination): Int {
        val t = PaletteRanking.score(q, d.title)
        val k = if (d.keywords.isEmpty()) -1 else PaletteRanking.score(q, d.keywords).let { if (it < 0) -1 else it - PaletteRanking.KEYWORD_PENALTY }
        val c = d.cmd?.let { PaletteRanking.score(q, it) }?.let { if (it < 0) -1 else it - PaletteRanking.KEYWORD_PENALTY } ?: -1
        return maxOf(t, k, c)
    }

    private fun open(d: Destination) = SearchEntry(SearchEntry.OPEN, d.title, d.group, d.cmd, d.icon, d.keywords, destination = d)

    private fun jump(it: SearchItem, group: String): SearchEntry {
        val sub = if (it.kind == SearchItem.Kind.SETTING && it.advanced) "${it.path} · Advanced" else it.path
        return SearchEntry(SearchEntry.JUMP, it.name, group, sub, it.icon, item = it, card = it.card)
    }

    private fun feature(c: FeatureCard, group: String, isOn: (FeatureCard) -> Boolean, pathOf: (FeatureCard) -> String): SearchEntry {
        val blocked = c.blockedBy()
        val state = if (blocked != null) "Needs $blocked" else if (isOn(c)) "On" else "Off"
        return SearchEntry(SearchEntry.FEATURE, c.name, group, "$state · ${pathOf(c)}", c.icon, card = c)
    }

    /** Groups in the order of their first row, rows keeping their order within a group. */
    private fun regroup(rows: List<SearchEntry>): List<SearchEntry> {
        val groups = LinkedHashMap<String, ArrayList<SearchEntry>>()
        for (r in rows) groups.getOrPut(r.group) { ArrayList() }.add(r)
        return groups.values.flatten()
    }
}
