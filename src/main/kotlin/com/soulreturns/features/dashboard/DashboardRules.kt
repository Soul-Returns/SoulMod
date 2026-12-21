package com.soulreturns.features.dashboard

import com.soulreturns.features.contests.ContestConnection
import com.soulreturns.features.contests.model.Friend
import com.soulreturns.features.contests.model.FriendRequestRow
import com.soulreturns.features.contests.model.FriendsBody
import com.soulreturns.features.messages.DmMerge
import com.soulreturns.platform.updater.UpdateError
import com.soulreturns.platform.updater.UpdateNotice
import com.soulreturns.platform.updater.UpdatePhase
import com.soulreturns.platform.updater.UpdateSnapshot
import java.util.Locale

internal const val FRIEND_SLOTS = 6
internal const val CHAT_SLOTS = 4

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

internal data class FriendFace(val uuid: String, val name: String, val online: Boolean, val status: String)

internal data class FriendsView(
    val kind: Int,
    val sub: String,
    val requests: Int = 0,
    val request: FriendRequestRow? = null,
    val faces: List<FriendFace> = emptyList(),
    val message: String = "",
    val stale: Boolean = false,
)

internal data class ChatRow(
    val uuid: String?,
    val name: String,
    val preview: String,
    val unread: Int,
    val ago: String,
    val source: String,
)

internal data class MessagesView(
    val kind: Int,
    val sub: String,
    val unread: Int = 0,
    val rows: List<ChatRow> = emptyList(),
    val message: String = "",
    val state: String? = null,
    val offline: Boolean = false,
) {
    companion object {
        const val OFF = "off"
        const val LOCKED = "locked"
    }
}

/** Update status and actions in the dashboard footer. */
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
        if (!available && !loadedOnce && !loading) return Link.UNAVAILABLE
        if (connection == ContestConnection.OFFLINE) return Link.OFFLINE
        if (connection == ContestConnection.LIVE) return Link.LIVE
        return if (loadedOnce) Link.STALE else Link.CONNECTING
    }

    private val friendOrder = Comparator<Friend> { a, b ->
        val pa = a.presence
        val pb = b.presence
        when {
            pa.online != pb.online -> pb.online.compareTo(pa.online)
            pa.online -> a.name.compareTo(b.name, ignoreCase = true)
            else -> (pb.lastOnlineAt ?: 0L).compareTo(pa.lastOnlineAt ?: 0L)
        }
    }

    private fun lastSync(at: Long?, now: Long) = if (at == null) "Reconnecting" else "Last synced ${ago(at, now)}"

    fun friends(body: FriendsBody?, loading: Boolean, error: String?, link: Int, now: Long, syncedAt: Long? = null): FriendsView {
        if (link == Link.OFFLINE) return FriendsView(TileKind.AWAY, "Offline", message = "Friends will return when Soul reconnects.")
        if (link == Link.UNAVAILABLE) return FriendsView(TileKind.AWAY, "Soul friends", message = "Connect to Hypixel to see your Soul friends.")
        if (body == null) {
            if (error != null && !loading) return FriendsView(TileKind.ERROR, "Soul friends", message = error)
            return FriendsView(TileKind.LOADING, "Connecting")
        }
        val stale = link != Link.LIVE
        val requests = if (stale) emptyList() else body.incoming
        val online = body.friends.count { it.presence.online }
        val sub = when {
            stale -> lastSync(syncedAt, now)
            online > 0 -> "$online online"
            else -> plural(body.friends.size, "friend")
        }
        val faces = body.friends.sortedWith(friendOrder).take(FRIEND_SLOTS).map { friend ->
            val p = friend.presence
            val status = when {
                !p.online -> p.lastOnlineAt?.let { ago(it, now) } ?: "Offline"
                !p.areaHidden && !p.area.isNullOrBlank() -> p.area
                stale -> "Area not shared"
                else -> "Online"
            }
            FriendFace(friend.uuid, friend.name, p.online, status)
        }
        val message = when {
            faces.isNotEmpty() -> ""
            requests.isNotEmpty() -> "${plural(requests.size, "friend request")} waiting. Open Friends to answer."
            else -> "Add a friend by Minecraft name to see them here."
        }
        return FriendsView(
            if (faces.isEmpty()) TileKind.EMPTY else TileKind.READY, sub,
            requests.size, requests.firstOrNull(), faces, message, stale,
        )
    }

    fun localOnly(link: Int): Boolean = link == Link.OFFLINE || link == Link.UNAVAILABLE

    /** [chats] are merged newest first, excluding the Soul channel when [localOnly]. */
    fun messages(
        windowOn: Boolean, locked: Boolean, loaded: Boolean, link: Int,
        chats: List<DmMerge.Partner>, now: Long, syncedAt: Long? = null, failed: Boolean = false,
    ): MessagesView {
        if (!windowOn) return MessagesView(TileKind.EMPTY, "Off", state = MessagesView.OFF, message = "Turn on the Messages window in settings.")
        if (locked) return MessagesView(TileKind.EMPTY, "Private", state = MessagesView.LOCKED, message = "Enter your PIN to see your conversations.")
        val offline = localOnly(link)
        if (chats.isEmpty()) {
            if (offline) return MessagesView(TileKind.AWAY, "Paused", message = "Your local Hypixel /msg history will appear here.", offline = true)
            if (failed) return MessagesView(TileKind.ERROR, "Unavailable", message = "Open Messages to try again.")
            if (!loaded) return MessagesView(TileKind.LOADING, "Connecting")
            return MessagesView(TileKind.EMPTY, "Soul and Hypixel /msg", message = "Your recent chats will appear here.")
        }
        val unread = chats.sumOf { it.unread }
        val sub = when {
            offline -> "Hypixel /msg history"
            link == Link.STALE -> lastSync(syncedAt, now)
            unread > 0 -> "$unread unread"
            else -> "All read"
        }
        val rows = chats.take(CHAT_SLOTS).map { chat ->
            val time = if (chat.lastAt > 0) short(now - chat.lastAt) else ""
            ChatRow(chat.uuid, chat.name, DmMerge.preview(chat), chat.unread, time, if (chat.latestIsSoul) "Soul" else "Hypixel /msg")
        }
        return MessagesView(TileKind.READY, sub, unread, rows, offline = offline)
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
            return UpdateBanner(UpdateBannerKind.RESTART, "Restart to use Soul ${r.version}", "You are on $running")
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
            return UpdateBanner(UpdateBannerKind.AVAILABLE, "Soul ${r.version} is available", (if (summary.isEmpty()) "" else "$summary · ") + "you are on $running")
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

    /** Name and description of a What's-new entry, with an empty name for free-form notes. */
    fun noteParts(text: String): Pair<String, String> {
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

    private val BOLD = Regex("\\*\\*([^*]+)\\*\\*")
}
