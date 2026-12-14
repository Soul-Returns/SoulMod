package com.soulreturns.devbridge

import kotlinx.serialization.json.JsonElement
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.PlayerTabOverlay
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam

/**
 * Where the player is, read by the bridge itself (the `location` event, `world.location`, marks, `/status` place):
 * the same keys Soul's readers had, from what the client already holds.
 *
 * - `server_id`, `server_type`, `mode`, `map`: the Hypixel Mod API location packet, observed only when the
 *   `hypixel-mod-api` mod is installed and another mod subscribed to it ([ModApiPlace]): the bridge never subscribes
 *   (subscribing makes the client send something). Without it, `server_id` comes from the sidebar's first line
 *   (`12/14/26 m61A`).
 * - `area` (tab list `Area: X`, else the packet's `map` on SkyBlock), `profile` (tab `Profile: X`), `sub_location`
 *   (the sidebar's location line: Hypixel's marker glyph, else the line under the SkyBlock clock), `profile_type` (the
 *   sidebar title), `on_skyblock` (the packet's server type, else a SkyBlock sidebar title).
 *
 * Polled every [POLL_TICKS] client ticks on the client thread; a missing area or sublocation must stay missing for
 * two polls before it clears (Hypixel blanks the tab list for seconds after a warp). Every change is a `location`
 * event (always on: it feeds the backlog).
 */
object Place {
    private const val POLL_TICKS = 10
    private const val NULL_CONFIRM_POLLS = 2

    private val AREA = Regex("Area:\\s*(.+)")
    private val PROFILE = Regex("Profile(?:\\s*\\([^)]+\\))?:\\s*([A-Za-z][A-Za-z0-9_]*)")
    private val SKYBLOCK_TITLE = Regex("SK[YI]BLOCK(?: CO-OP| GUEST)?(?: [♲☀Ⓑ])?")
    private val SIDEBAR_SERVER = Regex("^\\d{2}/\\d{2}/\\d{2}\\s+(\\S+)")
    private val CLOCK = Regex("\\d{1,2}:\\d{2}\\s*[ap]m", RegexOption.IGNORE_CASE)
    private val NAME = Regex("[a-zA-Z][a-zA-Z\\s']*")

    /** Hypixel's location line markers: the private-use glyph (since 2026-08-11), then the old `⏣`. */
    private val MARKERS = charArrayOf('\uE067', '\u23E3')

    // Mod API (ModApiPlace), any thread.
    @Volatile var serverId: String? = null
    @Volatile var serverType: String? = null
    @Volatile var mode: String? = null
    @Volatile var map: String? = null

    // Polled, client thread.
    @Volatile private var area: String? = null
    @Volatile private var subLocation: String? = null
    @Volatile private var profile: String? = null
    @Volatile private var profileType = "UNKNOWN"
    @Volatile private var sidebarServer: String? = null
    private var areaMisses = 0
    private var subMisses = 0

    @Volatile
    private var pollNext = false
    private var ticks = 0
    private var last: String? = null

    private val tabOrder: Comparator<PlayerInfo> by lazy {
        @Suppress("UNCHECKED_CAST")
        runCatching { PlayerTabOverlay::class.java.getDeclaredField("PLAYER_COMPARATOR").apply { isAccessible = true }.get(null) as Comparator<PlayerInfo> }
            .getOrElse { compareBy(String.CASE_INSENSITIVE_ORDER) { it.profile.name } }
    }

    fun init() {
        if (FabricLoader.getInstance().isModLoaded("hypixel-mod-api")) ModApiPlace.register()
    }

    /** The mod API reported a server switch: every place the tab list and sidebar described is gone. */
    fun onServerSwitch() {
        area = null
        subLocation = null
        profileType = "UNKNOWN"
        sidebarServer = null
        pollNext = true
    }

    /** A new connection or none: nothing is known. */
    fun clear() {
        serverId = null
        serverType = null
        mode = null
        map = null
        onServerSwitch()
        profile = null
    }

    /** END_CLIENT_TICK. */
    fun tick() {
        if (!pollNext && ++ticks % POLL_TICKS != 0) return
        pollNext = false
        poll()
        val now = describe().toString()
        if (now != last) {
            last = now
            Bridge.emit("location") { describe() }
        }
    }

    private fun poll() {
        val connection = Minecraft.getInstance().player?.connection
        if (connection == null) {
            offerArea(null)
            offerSub(null)
            return
        }
        var freshArea: String? = null
        var freshProfile: String? = null
        for (info in connection.listedOnlinePlayers.sortedWith(tabOrder)) {
            val line = Text.plain(Text.legacy(info.tabListDisplayName ?: continue)).trim()
            if (freshArea == null) freshArea = AREA.matchEntire(line)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
            if (freshProfile == null) freshProfile = PROFILE.find(line)?.groupValues?.get(1)
            if (freshArea != null && freshProfile != null) break
        }
        val packetArea = if (serverType == "SKYBLOCK") map else null
        offerArea(freshArea.real() ?: packetArea.real())
        if (freshProfile != null) profile = freshProfile

        val scoreboard = connection.scoreboard()
        val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR)
        if (objective == null) {
            offerSub(null)
            return
        }
        val title = Text.plain(Text.legacy(objective.displayName)).trim()
        profileType = profileType(title)
        val lines =
            scoreboard.listPlayerScores(objective).sortedByDescending { it.value() }.map { entry ->
                val team = scoreboard.getPlayersTeam(entry.owner())
                val rendered = if (team == null) entry.ownerName() else PlayerTeam.formatNameForTeam(team, entry.ownerName())
                Text.plain(Text.legacy(rendered)).trim()
            }
        sidebarServer = lines.firstNotNullOfOrNull { SIDEBAR_SERVER.find(it)?.groupValues?.get(1) }
        offerSub(subLocation(lines))
    }

    private fun offerArea(fresh: String?) {
        if (fresh == null && area != null && ++areaMisses < NULL_CONFIRM_POLLS) return
        areaMisses = 0
        area = fresh
    }

    private fun offerSub(fresh: String?) {
        if (fresh == null && subLocation != null && ++subMisses < NULL_CONFIRM_POLLS) return
        subMisses = 0
        subLocation = fresh
    }

    private fun subLocation(lines: List<String>): String? {
        for (line in lines) {
            val marker = line.indexOfFirst { it in MARKERS }
            if (marker >= 0) return name(line.substring(marker + 1))
        }
        val clock = lines.indexOfFirst { CLOCK.containsMatchIn(it) }
        if (clock < 0) return null
        return name(lines.getOrNull(clock + 1) ?: return null)
    }

    private fun name(text: String): String? = NAME.find(text)?.value?.trim()?.ifEmpty { null }.real()

    /** Hypixel shows `None` for a couple of seconds after a transfer: unknown, not a place. */
    private fun String?.real(): String? = if (this == null || equals("None", ignoreCase = true)) null else this

    private fun profileType(title: String): String =
        if (!SKYBLOCK_TITLE.matches(title)) {
            "UNKNOWN"
        } else if (title.contains("GUEST")) {
            "GUEST"
        } else if (title.endsWith('♲')) {
            "IRONMAN"
        } else if (title.endsWith('☀')) {
            "STRANDED"
        } else if (title.endsWith('Ⓑ')) {
            "BINGO"
        } else if (title.contains("CO-OP")) {
            "COOP"
        } else {
            "NORMAL"
        }

    /** The current place; any thread (plain volatile reads). */
    fun describe(): JsonElement {
        val type = serverType
        val onSkyblock = if (type != null) type == "SKYBLOCK" else profileType != "UNKNOWN"
        return json(
            linkedMapOf(
                "on_skyblock" to onSkyblock,
                "profile_type" to profileType,
                "area" to area,
                "sub_location" to subLocation,
                "profile" to profile,
                "server_id" to (serverId ?: sidebarServer),
                "server_type" to type,
                "mode" to mode,
                "map" to map,
                "in_dungeon" to (type == "SKYBLOCK" && mode == "dungeon"),
            ),
        )
    }
}
