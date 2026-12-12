package com.soulreturns.features.dashboard

import com.soulreturns.features.contests.ContestConnection
import com.soulreturns.features.contests.model.ContestSnapshot
import com.soulreturns.features.contests.model.ContestStates
import com.soulreturns.features.contests.model.ContestSummary
import com.soulreturns.features.contests.model.Friend
import com.soulreturns.features.contests.model.FriendsBody
import com.soulreturns.features.contests.model.Roles
import com.soulreturns.features.contests.model.SummaryMe
import com.soulreturns.features.contests.model.TopRow
import com.soulreturns.platform.updater.UpdateError
import com.soulreturns.platform.updater.UpdateNotice
import com.soulreturns.platform.updater.UpdatePhase
import com.soulreturns.platform.updater.UpdateSnapshot
import java.util.Locale

/*
 * The dashboard's pure rules (spec `mocks/dashboard/`, design a): what each tile shows for the state the live sources
 * are in. No Minecraft and no live state here; [DashboardData] reads the sources and calls these, the tests call them
 * with fixtures. Every tile has the same kinds: loading, empty, ready, away (Soul unreachable), error.
 */

/** A tile's state. */
internal object TileKind {
    const val LOADING = 0
    const val EMPTY = 1
    const val READY = 2
    const val AWAY = 3
    const val ERROR = 4
}

/**
 * How the dashboard reaches Soul's backend. [LIVE]: the realtime stream is up, numbers update by themselves.
 * [CONNECTING]: nothing loaded yet and nothing failed. [STALE]: data loaded, the stream is down (shown without LIVE
 * marks). [OFFLINE]: the backend does not answer. [UNAVAILABLE]: Soul does not connect here (not on Hypixel).
 */
internal object Link {
    const val LIVE = 0
    const val CONNECTING = 1
    const val STALE = 2
    const val OFFLINE = 3
    const val UNAVAILABLE = 4
}

/** The scene the window is in (the mock's scenes); the update banner shows in any of them. */
internal object Scene {
    const val HOME = "home"
    const val FIRST = "first"
    const val OFFLINE = "offline"
}

/** One leaderboard row of the contest tile. */
internal data class BoardLine(val uuid: String, val name: String, val rank: Int, val total: Long, val fraction: Float, val you: Boolean)

/** The contests tile. */
internal data class ContestView(
    val kind: Int,
    /** The header's sub line. */
    val sub: String,
    val id: Long? = null,
    /** Your place, 0 = not ranked yet. */
    val place: Int = 0,
    val line1: String = "",
    val line2: String = "",
    val board: List<BoardLine> = emptyList(),
    val endsAt: Long? = null,
    /** Contests you are invited to (the chip while none runs). */
    val invites: Int = 0,
    val live: Boolean = false,
    val message: String = "",
    /** You spectate this contest: no place of your own. */
    val watching: Boolean = false,
)

/** One friend's face in the friends tile. */
internal data class FriendFace(val uuid: String, val name: String, val online: Boolean)

/** The friends tile. */
internal data class FriendsView(
    val kind: Int,
    val sub: String,
    val online: Int = 0,
    val requests: Int = 0,
    val faces: List<FriendFace> = emptyList(),
    val headline: String = "",
    val line: String = "",
    val message: String = "",
)

/** The messages tile. [state] says why it has nothing to show when not ready. */
internal data class MessagesView(
    val kind: Int,
    val sub: String,
    val unread: Int = 0,
    val uuid: String? = null,
    val name: String = "",
    val preview: String = "",
    val ago: String = "",
    val message: String = "",
    /** [MessagesView.OFF] / [MessagesView.LOCKED] / null. */
    val state: String? = null,
) {
    companion object {
        const val OFF = "off"
        const val LOCKED = "locked"
    }
}

/** The update banner: [kind] picks icon, colors and buttons ([UpdateBannerKind]). */
internal data class UpdateBanner(val kind: String, val title: String, val text: String, val progress: Float = -1f)

internal object UpdateBannerKind {
    const val AVAILABLE = "available"
    const val DOWNLOADING = "downloading"
    const val RESTART = "restart"
    const val FAILED = "failed"
    const val CANT_INSTALL = "cantInstall"
    const val UPDATED = "updated"
    const val URGENT = "urgent"
}

internal object DashboardRules {
    /** The greeting for the hour of day (0-23). */
    fun greeting(hour: Int): String = if (hour < 5) "Good night" else if (hour < 12) "Good morning" else if (hour < 18) "Good afternoon" else "Good evening"

    /** The welcome scene shows on a fresh config (the menu's first-launch question not answered) until the dashboard was opened once. */
    fun fresh(onboardingDone: Boolean, dashboardUsed: Boolean): Boolean = !onboardingDone && !dashboardUsed

    fun scene(fresh: Boolean, link: Int): String = if (fresh) Scene.FIRST else if (link == Link.OFFLINE) Scene.OFFLINE else Scene.HOME

    /** The location line under the greeting: area · sublocation, or why there is none. */
    fun location(onSkyblock: Boolean, area: String?, sub: String?): String {
        if (!onSkyblock) return "Not on SkyBlock"
        if (area.isNullOrBlank()) return "SkyBlock"
        return if (sub.isNullOrBlank() || sub == area) area else "$area · $sub"
    }

    fun featuresSub(on: Int, total: Int): String = if (on <= 0) "Nothing on yet" else "$on of $total on"

    /**
     * The link state from the contests store's connection, whether anything ever loaded, whether a load runs, and
     * whether Soul connects here at all ([available]: the production dataset is confirmed or a test backend is set).
     */
    fun link(connection: ContestConnection, loadedOnce: Boolean, loading: Boolean, available: Boolean): Int {
        if (connection == ContestConnection.OFFLINE) return Link.OFFLINE
        if (connection == ContestConnection.LIVE) return Link.LIVE
        if (!available && !loadedOnce && !loading) return Link.UNAVAILABLE
        return if (loadedOnce) Link.STALE else Link.CONNECTING
    }

    // ------------------------------------------------------------------ contests

    /**
     * The contests tile from the store's list ([body] null = never loaded), the link, the player's undashed uuid, the
     * unit names of a contest type ([units]: type id -> singular/plural) and [now]. [held] gives the store's live
     * snapshot of a contest when it holds one: realtime runs update that snapshot, not the list, so its standings win.
     */
    fun contests(
        body: com.soulreturns.features.contests.model.ContestsBody?,
        loading: Boolean,
        error: String?,
        link: Int,
        self: String?,
        units: (String) -> Pair<String, String>,
        format: (String, Long) -> String,
        now: Long,
        held: (Long) -> ContestSnapshot? = { null },
    ): ContestView {
        val idle = "Race your Soul friends"
        if (link == Link.OFFLINE) return ContestView(TileKind.AWAY, idle)
        if (link == Link.UNAVAILABLE) return ContestView(TileKind.AWAY, idle, message = UNAVAILABLE_TEXT)
        if (body == null) {
            if (error != null && !loading) return ContestView(TileKind.ERROR, idle, message = error)
            return ContestView(TileKind.LOADING, idle)
        }
        val running = body.active.filter { it.state == ContestStates.RUNNING }.sortedBy { it.endsAt ?: Long.MAX_VALUE }
        val c = running.firstOrNull() ?: return ContestView(TileKind.EMPTY, idle, invites = body.invitations.size)
        val live = held(c.id)?.takeIf { it.rev >= c.rev && it.contest.state == ContestStates.RUNNING }
        return running(if (live == null) c else overlay(c, live, self), link, self, units(c.type), format, now)
    }

    /** [c] with the standings and your own row of its newer [snap]. */
    fun overlay(c: ContestSummary, snap: ContestSnapshot, self: String?): ContestSummary {
        val mine = snap.standings.firstOrNull { it.uuid == self }
        val me = SummaryMe(
            role = snap.me.role.ifBlank { c.me.role },
            status = snap.me.status.ifBlank { c.me.status },
            rank = mine?.rank,
            shared = mine?.shared ?: c.me.shared,
            units = mine?.units ?: 0,
            total = mine?.total ?: 0L,
        )
        val top = snap.standings.map { TopRow(it.uuid, it.name, it.rank, it.shared, it.units, it.total) }
        return c.copy(rev = snap.rev, me = me, top = top)
    }

    private fun running(c: ContestSummary, link: Int, self: String?, unit: Pair<String, String>, format: (String, Long) -> String, now: Long): ContestView {
        val goal = c.goal.units
        val title = c.name.ifBlank { c.typeTitle }
        val sub = if (goal != null && goal > 0) "$title · $goal ${if (goal == 1) unit.first else unit.second}" else title
        val me = c.me
        val place = me.rank ?: 0
        val ranked = c.top.filter { it.rank != null }.sortedBy { it.rank }
        val leader = ranked.firstOrNull()
        val players = "${c.players} player${if (c.players == 1) "" else "s"}"
        val line1: String
        val line2: String
        if (me.role == Roles.SPECTATOR) {
            line1 = "Watching · $players"
            line2 = if (leader == null || leader.total <= 0L) "No run yet" else "${leader.name} leads with ${format(c.type, leader.total)}"
        } else {
            val unitsDone = if (goal != null && goal > 0) "${me.units}/$goal ${unit.second}" else "${me.units} ${if (me.units == 1) unit.first else unit.second}"
            line1 = "of $players · $unitsDone"
            line2 = if (place == 0) {
                "No run yet"
            } else if (place == 1) {
                val second = ranked.firstOrNull { it.uuid != self }
                if (second == null) format(c.type, me.total) else "${format(c.type, me.total)} · ${format(c.type, me.total - second.total)} ahead of ${second.name}"
            } else if (leader != null) {
                "${format(c.type, me.total)} · ${format(c.type, leader.total - me.total)} behind ${leader.name}"
            } else {
                format(c.type, me.total)
            }
        }
        val board = board(ranked.map { BoardLine(it.uuid, it.name, it.rank ?: 0, it.total, 0f, it.uuid == self) }, self, me.total, place)
        return ContestView(
            TileKind.READY, sub, id = c.id, place = place, line1 = line1, line2 = line2, board = board,
            endsAt = c.endsAt?.takeIf { it > now }, live = link == Link.LIVE, watching = me.role == Roles.SPECTATOR,
        )
    }

    /**
     * Three leaderboard rows: the top three, or the top two and you when you are further down. Bars are each total's
     * share of the leader's (at least a sliver for a non-zero total).
     */
    fun board(ranked: List<BoardLine>, self: String?, myTotal: Long, myPlace: Int): List<BoardLine> {
        val top = ranked.take(3)
        val rows = if (self == null || top.any { it.you } || myPlace == 0) top else ranked.take(2) + BoardLine(self, "You", myPlace, myTotal, 0f, true)
        val max = rows.maxOfOrNull { it.total } ?: 0L
        return rows.map { r ->
            val f = if (max <= 0L) 0f else (r.total.toFloat() / max).coerceIn(if (r.total > 0) 0.04f else 0f, 1f)
            r.copy(name = if (r.you) "You" else r.name, fraction = f)
        }
    }

    // ------------------------------------------------------------------ friends

    /** The friends tile from the store's friends list, the running contest's id and [now] (for "last online"). */
    fun friends(body: FriendsBody?, loading: Boolean, error: String?, link: Int, contestId: Long?, now: Long): FriendsView {
        if (link == Link.OFFLINE) return FriendsView(TileKind.AWAY, "Offline", message = "Friends show again once Soul is reachable.")
        if (link == Link.UNAVAILABLE) return FriendsView(TileKind.AWAY, "Soul friends, not Hypixel friends", message = UNAVAILABLE_TEXT)
        if (body == null) {
            if (error != null && !loading) return FriendsView(TileKind.ERROR, "Soul friends, not Hypixel friends", message = error)
            return FriendsView(TileKind.LOADING, "Soul friends, not Hypixel friends")
        }
        val requests = body.incoming.size
        if (body.friends.isEmpty()) {
            val text = if (requests > 0) "${plural(requests, "friend request")} waiting. Open Friends to answer." else "No Soul friends yet. Add one by Minecraft name and race them in a contest."
            return FriendsView(TileKind.EMPTY, "Soul friends, not Hypixel friends", requests = requests, message = text)
        }
        val online = body.friends.filter { it.presence.online }.sortedBy { it.name.lowercase(Locale.ROOT) }
        val offline = body.friends.filter { !it.presence.online }.sortedByDescending { it.presence.lastOnlineAt ?: 0L }
        val faces = (online + offline).map { FriendFace(it.uuid, it.name, it.presence.online) }
        // Nobody online: the subtitle counts the friends and the headline says it once.
        val sub = if (online.isEmpty()) plural(body.friends.size, "friend") else "${online.size} online"
        val inContest = if (contestId == null) emptyList() else online.filter { f -> f.contests.any { it.id == contestId } }
        val headline: String
        val line: String
        if (online.isEmpty()) {
            val last = offline.firstOrNull()
            headline = "Nobody online"
            line = if (last?.presence?.lastOnlineAt != null) "${last.name} was online ${ago(last.presence.lastOnlineAt, now)}" else ""
        } else if (inContest.isNotEmpty()) {
            headline = "${inContest.size} in your contest"
            val others = online.filter { it !in inContest }
            line = inContest.joinToString(", ") { it.name } + (if (others.isEmpty()) "" else " · " + others.joinToString(", ") { place(it) })
        } else {
            headline = online.first().let { place(it) }
            line = online.drop(1).joinToString(", ") { place(it) }
        }
        return FriendsView(TileKind.READY, sub, online.size, requests, faces, headline, line)
    }

    /** "Kibo_ in Crystal Hollows", or the bare name when the area is hidden or unknown. */
    fun place(f: Friend): String {
        val p = f.presence
        if (p.areaHidden || p.area.isNullOrBlank()) return f.name
        return "${f.name} in ${p.area}"
    }

    // ------------------------------------------------------------------ messages

    /** One conversation as the tile needs it. */
    class Chat(val uuid: String?, val name: String, val preview: String, val unread: Int, val at: Long)

    /**
     * The messages tile: [chats] newest first (Soul and Hypixel merged). [windowOn] = the Messages window setting,
     * [locked] = a PIN locks Soul messages here, [loaded] = the Soul side has loaded (the Hypixel side is local).
     */
    fun messages(windowOn: Boolean, locked: Boolean, loaded: Boolean, link: Int, chats: List<Chat>, now: Long): MessagesView {
        val sub = if (link == Link.OFFLINE) "Paused" else "Soul and Hypixel /msg in one place"
        if (!windowOn) return MessagesView(TileKind.EMPTY, sub, state = MessagesView.OFF, message = "The Messages window is off.")
        if (locked) return MessagesView(TileKind.EMPTY, sub, state = MessagesView.LOCKED, message = "Your Soul messages are locked with a PIN.")
        val unread = chats.sumOf { it.unread }
        val top = chats.firstOrNull { it.unread > 0 } ?: chats.firstOrNull()
        if (top == null) {
            if (link == Link.OFFLINE) return MessagesView(TileKind.AWAY, sub, message = "Soul messages are paused until the connection is back.")
            if (!loaded && link != Link.UNAVAILABLE) return MessagesView(TileKind.LOADING, sub)
            return MessagesView(TileKind.EMPTY, sub, message = "No messages yet. /msg a player to start.")
        }
        val ready = if (link == Link.OFFLINE) "Paused" else if (unread > 0) "${unread} unread" else "All read"
        return MessagesView(TileKind.READY, ready, unread, top.uuid, top.name, top.preview, if (top.at > 0) short(now - top.at) else "")
    }

    // ------------------------------------------------------------------ update

    /** The banner for the updater's [s] (running version [running]), or null when there is nothing to say. */
    fun update(s: UpdateSnapshot, running: String): UpdateBanner? {
        val r = s.release
        val urgent = s.urgent
        if (urgent != null) {
            val title = if (urgent.kind == UpdateNotice.REVOKED) "Soul $running was withdrawn" else "Soul $running is too old for Soul's server"
            val to = r?.let { "Please update to ${it.version}." } ?: "Please update."
            return UpdateBanner(UpdateBannerKind.URGENT, title, "Everything keeps working. $to")
        }
        if (s.phase == UpdatePhase.DOWNLOADING && r != null) {
            return UpdateBanner(UpdateBannerKind.DOWNLOADING, if (s.verifying) "Checking Soul ${r.version}" else "Downloading Soul ${r.version}", if (s.verifying) "Making sure the file is really from Soul" else "${(s.progress * 100).toInt()} %", if (s.verifying) 1f else s.progress)
        }
        if (s.phase == UpdatePhase.READY_RESTART && r != null) {
            return UpdateBanner(UpdateBannerKind.RESTART, "Soul ${r.version} is ready", "Restart Minecraft to use it · you are on $running")
        }
        if (s.phase == UpdatePhase.ERROR && r != null) {
            if (s.errorKind == UpdateError.INCOMPATIBLE) return UpdateBanner(UpdateBannerKind.CANT_INSTALL, "Can't install Soul ${r.version}", "${s.error}. Update it in your launcher.")
            val what = if (s.errorKind == UpdateError.VERIFY) "The file is not signed by Soul, so nothing was installed." else "${s.error}. Nothing changed."
            return UpdateBanner(UpdateBannerKind.FAILED, "Updating to ${r.version} failed", what)
        }
        if (s.phase == UpdatePhase.AVAILABLE && r != null && !s.skipped) {
            val inc = s.incompatible
            if (inc != null) return UpdateBanner(UpdateBannerKind.CANT_INSTALL, "Can't install Soul ${r.version}", "$inc. Update it in your launcher.")
            val summary = summary(r.notes.mapNotNull { it.changelog })
            return UpdateBanner(UpdateBannerKind.AVAILABLE, "Soul ${r.version} is ready", (if (summary.isEmpty()) "" else "$summary · ") + "you are on $running")
        }
        val u = s.updated
        if (u != null) return UpdateBanner(UpdateBannerKind.UPDATED, "Updated to Soul ${u.to}", "from ${u.from}")
        return null
    }

    /**
     * One line from release notes (markdown, newest first): the bold names of the first two new or changed items, then
     * how many fixes ("Ghost Vision, Dark Mist and 4 fixes"); empty when the notes name nothing.
     */
    fun summary(notes: List<String>): String {
        val names = ArrayList<String>()
        var fixes = 0
        var more = 0
        for (md in notes) {
            var fixSection = false
            for (raw in md.lines()) {
                val line = raw.trim()
                if (line.startsWith("#")) {
                    val h = line.trimStart('#').trim().lowercase(Locale.ROOT)
                    fixSection = h.startsWith("fix")
                    continue
                }
                if (!line.startsWith("- ") && !line.startsWith("* ")) continue
                if (fixSection) {
                    fixes++
                    continue
                }
                val bold = BOLD.find(line)?.groupValues?.get(1)?.trim()
                if (bold != null && names.size < 2 && bold !in names) names += bold else more++
            }
        }
        val tail = ArrayList<String>()
        if (more > 0 && names.isNotEmpty()) tail += plural(more, "more change", "more changes")
        if (fixes > 0) tail += plural(fixes, "fix", "fixes")
        val parts = names + tail
        if (parts.isEmpty()) return if (more > 0) plural(more, "change", "changes") else ""
        if (parts.size == 1) return parts[0]
        return parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    }

    // ------------------------------------------------------------------ text

    /** A What's-new line split for the ticker: the name before ": " and the rest (empty lead when there is none). */
    fun tickerParts(text: String): Pair<String, String> {
        val i = text.indexOf(": ")
        if (i <= 0 || i > 40) return "" to text
        return text.substring(0, i) to text.substring(i)
    }

    fun plural(n: Int, one: String, many: String = one + "s"): String = "$n ${if (n == 1) one else many}"

    /** "2 min", "1 h", "3 d": how long ago, short. */
    fun short(ms: Long): String {
        val m = (ms.coerceAtLeast(0L) / 60_000L)
        if (m < 1) return "now"
        if (m < 60) return "$m min"
        val h = m / 60
        if (h < 24) return "$h h"
        return "${h / 24} d"
    }

    fun ago(at: Long, now: Long): String {
        val s = short(now - at)
        return if (s == "now") "just now" else "$s ago"
    }

    const val UNAVAILABLE_TEXT = "Friends, contests and messages connect on Hypixel."

    private val BOLD = Regex("\\*\\*([^*]+)\\*\\*")
}
