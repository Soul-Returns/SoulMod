package com.soulreturns.features.dashboard

import com.soulreturns.Soul
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.config.gui.menu.MenuRules
import com.soulreturns.config.gui.menu.Releases
import com.soulreturns.config.gui.menu.RightNow
import com.soulreturns.data.skyblock.SkyblockLocation
import com.soulreturns.data.skyblock.SkyblockState
import com.soulreturns.features.contests.ContestsStore
import com.soulreturns.features.contests.gui.ContestsFormat
import com.soulreturns.features.messages.DmMerge
import com.soulreturns.features.messages.SoulMessages
import com.soulreturns.platform.realtime.RealtimeClient
import com.soulreturns.platform.updater.UpdateService
import com.soulreturns.platform.updater.UpdateSnapshot
import com.soulreturns.soulkit.ui.state
import net.minecraft.client.gui.screens.Screen

/** A Right-now switch: a feature card that matters where the player is. */
internal data class NowRow(val cardId: String, val name: String, val icon: String, val on: Boolean, val blocked: String?)

/** One What's-new line of the running version, with its jump target and whether it is still NEW. */
internal data class NewsLine(val lead: String, val rest: String, val target: String, val fresh: Boolean)

/** A tool tile's live line. */
internal data class ToolLines(val buttons: Int, val keys: Int)

/** Everything the dashboard shows, as plain values: a new value rebuilds exactly the parts that read what changed. */
internal data class DashSnap(
    val link: Int = Link.CONNECTING,
    /** Seconds until the dashboard's next reconnect attempt while offline, else 0. */
    val retryIn: Int = 0,
    val location: String = "",
    val featuresOn: Int = 0,
    val featuresTotal: Int = 0,
    /** The Right-now caption ("Right now · Crystal Hollows"), or null when nothing matters here. */
    val nowLabel: String? = null,
    val now: List<NowRow> = emptyList(),
    /** Pinned features (Settings' pins), shown when nothing matters here. */
    val pins: List<NowRow> = emptyList(),
    val contests: ContestView = ContestView(TileKind.LOADING, ""),
    val friends: FriendsView = FriendsView(TileKind.LOADING, ""),
    val messages: MessagesView = MessagesView(TileKind.LOADING, ""),
    val update: UpdateBanner? = null,
    val news: List<NewsLine> = emptyList(),
    val tools: ToolLines = ToolLines(0, 0),
)

/**
 * Reads the live sources for the dashboard on the client thread and publishes a [DashSnap] in [snap] only when it
 * changed. Cheap identity and counter checks run every tick; the full read runs when one of them moved and once a
 * second (relative times, the link, the offline retry). Nothing here touches the network or the disk itself, except
 * the refreshes it asks the stores for (they run on their own threads).
 */
internal class DashboardData(private val openedOver: Screen?) {
    val snap = state(DashSnap())

    private var contestsVersion = -1L
    private var messagesRevision = -1
    private var update: UpdateSnapshot? = null
    private var config: SoulConfig? = null
    private var area: String? = null
    private var sub: String? = null
    private var ticks = 0
    private var retryAt = 0L
    private var chats: List<DashboardRules.Chat> = emptyList()
    private var fetchedContest: Long? = null

    /** On open: ask the stores for fresh data (as the Contests and Messages windows do when they open). */
    fun opened() {
        if (RealtimeClient.available()) {
            ContestsStore.refreshContests()
            ContestsStore.refreshFriends()
            if (ContestsStore.types.value == null && !ContestsStore.types.loading) ContestsStore.loadTypes()
            if (!SoulMessages.conversationsLoaded && !SoulMessages.locked()) SoulMessages.refreshConversations()
        }
        read()
    }

    /** Every client tick while the dashboard shows. */
    fun tick() {
        ticks++
        val moved = ContestsStore.version != contestsVersion || SoulMessages.revision != messagesRevision ||
            UpdateService.snapshot !== update || cfg !== config || SkyblockLocation.area != area || SkyblockLocation.subLocation != sub
        if (moved || ticks % 20 == 0) read()
    }

    /** Reads everything now (after a switch flipped, so it shows without waiting a tick). */
    fun read() {
        val now = System.currentTimeMillis()
        val c = cfg
        val messagesMoved = SoulMessages.revision != messagesRevision || cfg !== config
        contestsVersion = ContestsStore.version
        messagesRevision = SoulMessages.revision
        update = UpdateService.snapshot
        config = c
        area = SkyblockLocation.area
        sub = SkyblockLocation.subLocation

        val contests = ContestsStore.contests
        val friends = ContestsStore.friends
        val link = DashboardRules.link(
            ContestsStore.connection,
            contests.fetchedAt > 0 || friends.fetchedAt > 0,
            contests.loading || friends.loading,
            RealtimeClient.available(),
        )
        var retryIn = 0
        if (link == Link.OFFLINE) {
            if (retryAt == 0L) retryAt = now + RETRY_MS
            if (now >= retryAt) {
                retryAt = now + RETRY_MS
                ContestsStore.refreshContests()
                ContestsStore.refreshFriends()
            }
            retryIn = ((retryAt - now + 999) / 1000).toInt()
        } else {
            retryAt = 0L
        }

        val cards = ConfigRegistry.cards
        val switchable = cards.filter { it.master != null }
        val ctx = RightNow.live(openedOver)
        val groups = RightNow.groups(cards, ctx)
        val nowCards = groups.flatMap { it.cards }.filter { it.master != null }.take(NOW_ROWS)
        val nowLabel = groups.firstOrNull { g -> g.cards.any { it.master != null } }?.let { "Right now · ${it.label}" }
        val pins = c.menu.pins.mapNotNull { ConfigRegistry.card(it) }.filter { it.master != null }.take(NOW_ROWS)

        val types = ContestsStore.types.value.orEmpty()
        val view = DashboardRules.contests(
            contests.value, contests.loading, contests.error?.let { it.message ?: it.error }, link, ContestsStore.selfUuid(),
            units = { id -> types.firstOrNull { it.id == id }?.unit?.let { it.singular to it.plural } ?: ("run" to "runs") },
            format = { id, v -> types.firstOrNull { it.id == id }?.let { ContestsFormat.metric(it, v) } ?: ContestsFormat.coins(v) },
            now = now,
            held = { id -> ContestsStore.snapshot(id).value },
        )
        // Realtime runs update a held snapshot only, so hold the shown contest (as the HUD holds yours) to stay live.
        val shown = view.id
        if (shown != null && shown != fetchedContest && (link == Link.LIVE || link == Link.STALE)) {
            fetchedContest = shown
            val held = ContestsStore.snapshot(shown)
            if (held.value == null && !held.loading) ContestsStore.refreshContest(shown)
        }
        val friendsView = DashboardRules.friends(friends.value, friends.loading, friends.error?.let { it.message ?: it.error }, link, view.id, now)

        if (messagesMoved) chats = chats()
        val messages = DashboardRules.messages(c.messages.window, SoulMessages.locked(), SoulMessages.conversationsLoaded, link, chats, now)

        val version = Soul.modVersion
        // A dev build has no notes of its own: the ticker shows the newest release's.
        val notesVersion = Releases.shownVersion(version)
        val news = Releases.of(notesVersion).map { n ->
            val (lead, rest) = DashboardRules.tickerParts(n.text)
            NewsLine(lead, rest, MenuRules.noteTarget(c.menu, notesVersion, n), MenuRules.isNoteNew(c.menu, notesVersion, n))
        }
        val buttons = c.inventoryButtons.buttons.size + c.inventoryButtons.profiles.sumOf { it.buttons.size }
        val keys = c.commandBindings.size + c.commandKeybinds.presets.size

        snap.value = DashSnap(
            link = link,
            retryIn = retryIn,
            location = DashboardRules.location(SkyblockState.onSkyblock, ctx.area?.let(RightNow::areaLabel), ctx.subLocation),
            featuresOn = switchable.count { it.master?.get() == true },
            featuresTotal = switchable.size,
            nowLabel = nowLabel,
            now = nowCards.map(::row),
            pins = pins.map(::row),
            contests = view,
            friends = friendsView,
            messages = messages,
            update = DashboardRules.update(UpdateService.snapshot, version),
            news = news,
            tools = ToolLines(buttons, keys),
        )
    }

    private fun row(card: com.soulreturns.config.gui.model.FeatureCard): NowRow =
        NowRow(card.id, card.name, card.icon, card.master?.get() == true, card.blockedBy())

    /** Soul and Hypixel conversations merged, newest first (only when the messages changed). */
    private fun chats(): List<DashboardRules.Chat> {
        val partners = DmMerge.partners(
            SoulMessages.conversations,
            SoulMessages.hypixelConversations(),
            nameOf = { c -> c.player.name.ifEmpty { SoulMessages.name(c.player.uuid) ?: c.player.uuid } },
            uuidOf = SoulMessages::uuidOf,
        )
        return partners.map { p -> DashboardRules.Chat(p.uuid, p.name, DmMerge.preview(p), p.unread, DmMerge.lastAt(p)) }
    }

    private companion object {
        const val NOW_ROWS = 3
        const val RETRY_MS = 15_000L
    }
}
