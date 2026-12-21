package com.soulreturns.features.dashboard

import com.soulreturns.Soul
import com.soulreturns.config.SoulConfig
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.config.gui.menu.RightNow
import com.soulreturns.config.gui.model.FeatureCard
import com.soulreturns.data.skyblock.SkyblockLocation
import com.soulreturns.data.skyblock.SkyblockState
import com.soulreturns.features.contests.ContestsStore
import com.soulreturns.features.messages.DmMerge
import com.soulreturns.features.messages.SoulMessages
import com.soulreturns.platform.realtime.RealtimeClient
import com.soulreturns.platform.updater.UpdateService
import com.soulreturns.platform.updater.UpdateSnapshot
import com.soulreturns.soulkit.ui.state
import net.minecraft.client.gui.screens.Screen

internal data class NowRow(val cardId: String, val name: String, val icon: String, val on: Boolean, val blocked: String?)

internal data class FeaturesView(
    val sub: String = "",
    val caption: String = "Right now",
    val rows: List<NowRow> = emptyList(),
)

internal data class DashSnap(
    val link: Int = Link.CONNECTING,
    val retryIn: Int = 0,
    val location: String = "",
    val features: FeaturesView = FeaturesView(),
    val friends: FriendsView = FriendsView(TileKind.LOADING, ""),
    val messages: MessagesView = MessagesView(TileKind.LOADING, ""),
    val wardrobe: WardrobeLook = WardrobeLook(),
    val update: UpdateBanner? = null,
)

/** Read on the client thread when a source changes, and once a second for relative times and connectivity. */
internal class DashboardData(private val openedOver: Screen?) {
    val snap = state(DashSnap())

    private var friendsVersion = -1L
    private var messagesRevision = -1
    private var update: UpdateSnapshot? = null
    private var config: SoulConfig? = null
    private var area: String? = null
    private var sub: String? = null
    private var ticks = 0
    private var retryAt = 0L
    private var available = false
    private var chats: List<DmMerge.Partner> = emptyList()

    private fun refresh() {
        if (!ContestsStore.friends.loading) ContestsStore.refreshFriends()
        if (cfg.messages.window && !SoulMessages.conversationsLoaded && !SoulMessages.locked()) SoulMessages.refreshConversations()
    }

    fun tick() {
        ticks++
        val moved = ContestsStore.version != friendsVersion || SoulMessages.revision != messagesRevision ||
            UpdateService.snapshot !== update || cfg !== config || SkyblockLocation.area != area || SkyblockLocation.subLocation != sub
        if (moved || ticks % 20 == 0) read()
    }

    fun beforeFrame() {
        // A lock can arrive between ticks while a conversation preview is open.
        if (snap.peek().messages.state == null && (!cfg.messages.window || SoulMessages.locked())) read()
    }

    fun read() {
        val now = System.currentTimeMillis()
        val c = cfg
        val canConnect = RealtimeClient.available()
        val enabled = c.messages.window && !SoulMessages.locked()
        val wasHidden = snap.peek().messages.state != null
        if (canConnect && !available) refresh()
        else if (canConnect && enabled && wasHidden && !SoulMessages.conversationsLoaded) SoulMessages.refreshConversations()
        available = canConnect

        val friends = ContestsStore.friends
        val link = DashboardRules.link(ContestsStore.connection, friends.fetchedAt > 0, friends.loading, available)
        if (available && link == Link.OFFLINE) {
            if (retryAt == 0L) retryAt = now + RETRY_MS
            if (now >= retryAt) {
                retryAt = now + RETRY_MS
                refresh()
            }
        } else retryAt = 0L

        val localOnly = DashboardRules.localOnly(link)
        if (!enabled) chats = emptyList()
        else if (wasHidden || SoulMessages.revision != messagesRevision || localOnly != DashboardRules.localOnly(snap.peek().link)) {
            // Filter before merging so a mixed thread can only expose its local preview and unread count offline.
            chats = SoulMessages.partners(localOnly = localOnly)
        }
        friendsVersion = ContestsStore.version
        messagesRevision = SoulMessages.revision
        update = UpdateService.snapshot
        config = c
        area = SkyblockLocation.area
        sub = SkyblockLocation.subLocation

        val ctx = RightNow.live(openedOver)
        val cards = ConfigRegistry.cards
        val groups = RightNow.groups(cards, ctx)
        val current = groups.asSequence().flatMap { it.cards }.filter { it.master != null }.take(NOW_ROWS).map(::row).toList()
        val rows = current.ifEmpty {
            c.menu.pins.asSequence().mapNotNull { ConfigRegistry.card(it) }.filter { it.master != null }.take(NOW_ROWS).map(::row).toList()
        }
        val caption = when {
            current.isNotEmpty() -> "Right now · ${groups.first { g -> g.cards.any { it.master != null } }.label}"
            rows.isNotEmpty() -> "Pinned"
            else -> "Right now"
        }
        val counts = DashboardRules.featuresSub(cards.count { it.master?.get() == true }, cards.count { it.master != null })
        val syncedAt = ContestsStore.reconnectingSince ?: friends.fetchedAt.takeIf { it > 0 }
        snap.value = DashSnap(
            link = link,
            retryIn = if (retryAt == 0L) 0 else ((retryAt - now + 999) / 1000).toInt(),
            location = DashboardRules.location(SkyblockState.onSkyblock, ctx.area?.let(RightNow::areaLabel), ctx.subLocation),
            features = FeaturesView(counts, caption, rows),
            friends = DashboardRules.friends(friends.value, friends.loading, friends.error?.let { it.message ?: it.error }, link, now, syncedAt),
            messages = DashboardRules.messages(
                c.messages.window, SoulMessages.locked(), SoulMessages.conversationsLoaded, link, chats, now, syncedAt, SoulMessages.conversationsFailed,
            ),
            wardrobe = wardrobeLook(),
            update = DashboardRules.update(UpdateService.snapshot, Soul.modVersion),
        )
    }

    fun previewed(chat: ChatRow) {
        // Do not acknowledge a newer message that was not in the preview the player clicked.
        if (chat.unread == 0 || !cfg.messages.window || SoulMessages.locked() || messagesRevision != SoulMessages.revision) return
        val partner = chats.firstOrNull { it.uuid == chat.uuid && it.name == chat.name } ?: return
        partner.local?.takeIf { it.unread > 0 }?.let { SoulMessages.markHypixelRead(it.name) }
        partner.soul?.takeIf { it.unread > 0 }?.let { SoulMessages.markRead(it.player.uuid) }
        read()
    }

    private fun row(card: FeatureCard): NowRow = NowRow(card.id, card.name, card.icon, card.master?.get() == true, card.blockedBy())

    private companion object {
        const val NOW_ROWS = 3
        const val RETRY_MS = 15_000L
    }
}
