package com.soulreturns.features.profileviewer.gui

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.config.cfg
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.Tokens.Tint
import com.soulreturns.soulkit.theme.Tokens.Type
import com.soulreturns.soulkit.ui.*
import com.soulreturns.data.hypixel.PlayerIdentity
import com.soulreturns.data.hypixel.PlayerIdentityResolver
import com.soulreturns.data.hypixel.PlayerSkillCaps
import com.soulreturns.data.hypixel.SkillCapsClient
import com.soulreturns.data.hypixel.SkyblockProfile
import com.soulreturns.data.hypixel.SkyblockProfileMember
import com.soulreturns.data.hypixel.SoulStatsAnswer
import com.soulreturns.data.hypixel.SoulStatsClient
import com.soulreturns.data.hypixel.activeMemberCount
import com.soulreturns.features.party.PartyManager
import com.soulreturns.features.profileviewer.ProfileLookupFailure
import com.soulreturns.features.profileviewer.ProfileView
import com.soulreturns.features.profileviewer.ProfileViewerService
import com.soulreturns.features.profileviewer.gui.ProfileViewerLayout as L
import com.soulreturns.features.profileviewer.gui.ProfileViewerState as St
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.kit.ViewState
import com.soulreturns.features.profileviewer.gui.sections.InventoriesSection
import com.soulreturns.features.profileviewer.gui.sections.OverviewSection
import com.soulreturns.features.profileviewer.gui.sections.SoulSection
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.platform.http.Limiter
import com.soulreturns.util.MojangUuid
import com.soulreturns.util.SoulLogger
import kotlinx.coroutines.launch
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import java.util.Locale

class ProfileViewerScreen private constructor(
    private val parent: Screen?,
) : KitScreen(Component.literal("Soul Profile Viewer")) {

    companion object {
        private val logger = SoulLogger("Soul/ProfileViewer")

        /** Point [ProfileViewerService]'s presenter seams at this screen. Called once, from [com.soulreturns.Soul]. */
        fun register() {
            ProfileViewerService.onLookupStarted = { name -> onClient { beginLookup(name) } }
            ProfileViewerService.onResolved = { identity -> onClient { current()?.resolvedTo(identity) } }
            ProfileViewerService.present = { view -> onClient { deliver(view) } }
            ProfileViewerService.presentFailure = { failure -> onClient { deliverFailure(failure) } }
        }

        private const val SEARCH = "player-search"
        private const val PROFILE = "profile-picker"
        private const val KEYS = "viewer-shortcuts"

        private val shortcuts = listOf(
            "Ctrl F  or  /" to "Look up a player",
            "Ctrl P" to "Switch profile",
            "Ctrl M" to "Your profile",
            "PgUp / PgDn" to "Previous / next section",
            "Alt Up / Down" to "Previous / next section",
            "1 - 9" to "First nine sections",
            "0" to "Soul stats",
            "R  or  F5" to "Refresh",
            "?" to "Keyboard shortcuts",
            "Esc" to "Clear search or go back",
        )

        /** Views fetched this session, by lower-case name: what offline and rate-limited fall back to. */
        private const val CACHED_VIEWS = 8

        private class Cached(val view: ProfileView, val at: Long, val soul: SoulStatsAnswer?, val caps: PlayerSkillCaps?, val capsLoaded: Boolean)

        private val cache = object : LinkedHashMap<String, Cached>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean = size > CACHED_VIEWS
        }

        private fun onClient(block: () -> Unit) {
            val mc = Minecraft.getInstance()
            if (mc.isSameThread) block() else mc.execute(block)
        }

        private fun current(): ProfileViewerScreen? = Minecraft.getInstance().gui?.screen() as? ProfileViewerScreen

        /** Where Esc returns for the next screen a lookup opens ([lookup]); taken by that screen. */
        private var nextParent: Screen? = null

        private fun takeParent(): Screen? = nextParent.also { nextParent = null }

        /** Looks up [name] (the player's own profile when blank); Esc in the viewer returns to [parent]. */
        fun lookup(name: String, parent: Screen?) {
            nextParent = if (enabled()) parent else null
            ProfileViewerService.open(name.ifBlank { selfName() })
        }

        /**
         * A lookup started: show it. Reuses the open screen; otherwise opens one through `execute`,
         * because a `/sp` typed into chat is dispatched before the chat screen tears itself down.
         */
        private fun beginLookup(name: String) {
            if (!enabled()) return
            current()?.let {
                it.startLoading(name)
                return
            }
            val mc = Minecraft.getInstance()
            val screen = ProfileViewerScreen(takeParent())
            screen.startLoading(name)
            mc.execute { mc.setScreenAndShow(screen) }
        }

        /** A profile arrived. If the player closed the screen meanwhile, that was a cancellation. */
        private fun deliver(view: ProfileView) {
            current()?.let {
                it.accept(view)
                return
            }
            if (!enabled()) return
            val mc = Minecraft.getInstance()
            val screen = ProfileViewerScreen(takeParent())
            screen.accept(view)
            mc.execute { mc.setScreenAndShow(screen) }
        }

        /** Only ever fills an open screen: the chat line has gone out regardless. */
        private fun deliverFailure(failure: ProfileLookupFailure) {
            current()?.accept(failure)
        }

        private fun enabled(): Boolean = try {
            cfg.profileViewer.enabled
        } catch (_: Throwable) {
            true
        }

        private fun selfUuid(): String? = try {
            MojangUuid.undashed(Minecraft.getInstance().user.profileId)
        } catch (_: Throwable) {
            null
        }

        private fun selfName(): String = Minecraft.getInstance().user.name
    }

    // ------------------------------------------------------------------ state

    private var lookupName = ""
    private var loading = false
    private var resolved: PlayerIdentity? = null
    private var failure: ProfileLookupFailure? = null
    private var view: ProfileView? = null
    private var profile: SkyblockProfile? = null
    private var member: SkyblockProfileMember? = null
    private var isSelfView = false
    private var loadedAt = 0L
    private var retryUntil = 0L

    /** The wait in [retryUntil] is Hypixel limiting Soul's server, not Soul's own lookup limit: wording only. */
    private var retryHypixel = false
    private var soulAnswer: SoulStatsAnswer? = null
    private var playerCaps: PlayerSkillCaps? = null
    private var capsLoaded = false

    private var sectionId = OverviewSection.id
    private val scrolls = HashMap<String, ScrollState>()

    private val viewState = ViewState()
    private var figure: ProfileFigure? = null
    private var nextUpdate = 0L
    private var itemRevision = 0L
    private var sections = ProfileSections.ALL
    private var searchAnchor: Node? = null
    private var profileAnchor: Node? = null
    private var keysAnchor: Node? = null
    private var rail: Scroll? = null

    // ------------------------------------------------------------------ transitions

    private fun startLoading(name: String) {
        val same = view?.identity?.name?.equals(name, ignoreCase = true) == true
        lookupName = St.displayName(name, knownNames())
        loading = true
        failure = null
        closeMenus()
        tree.invalidate()
        if (!same) {
            // A different player: drop the previous one entirely, never a half-updated screen, and start
            // on the Overview like the mock's lookup (a refresh or profile switch keeps the section).
            sectionId = OverviewSection.id
            rail?.let { (it.state as ScrollState).jumpTo(0f) }
            loadedAt = 0L
            tree.setFocus(null, false)
            view = null
            profile = null
            member = null
            resolved = null
            soulAnswer = null
            playerCaps = null
            capsLoaded = false
            viewState.clear()
            scrolls.clear()
            figure = null
        }
    }

    /** Names whose spelling is stored: yours, those resolved this session, the cached views and recent players. */
    private fun knownNames(): List<String> =
        listOf(selfName()) + PlayerIdentityResolver.cachedNames() + synchronized(cache) { cache.values.map { it.view.identity.name } } + RecentPlayers.list().map { it.name }

    private fun resolvedTo(identity: PlayerIdentity) {
        if (loading && identity.name.equals(lookupName, ignoreCase = true)) {
            resolved = identity
            tree.invalidate()
        }
    }

    private fun accept(v: ProfileView) {
        tree.invalidate()
        val same = view?.identity?.uuidUndashed == v.identity.uuidUndashed
        val keepProfile = if (same) profile?.profileId?.let { id -> v.profiles.profiles.firstOrNull { it.profileId == id } } else null
        val shown = keepProfile ?: v.profile
        view = v
        profile = shown
        member = shown.member(v.identity.uuidUndashed) ?: v.member
        resolved = v.identity
        lookupName = v.identity.name
        isSelfView = selfUuid()?.equals(v.identity.uuidUndashed, ignoreCase = true) == true
        loadedAt = System.currentTimeMillis() - (v.preloaded?.loadedAgoMs ?: 0L)
        failure = null
        loading = false
        if (!isSelfView) RecentPlayers.remember(v.identity.name, v.identity.uuidUndashed)
        val pre = v.preloaded
        if (pre != null) {
            soulAnswer = pre.soulStats
            playerCaps = pre.caps
            capsLoaded = true
            remember()
        } else {
            if (!same) {
                soulAnswer = null
                playerCaps = null
                capsLoaded = false
            }
            loadExtras(v.identity)
        }
    }

    private fun accept(f: ProfileLookupFailure) {
        tree.invalidate()
        loading = false
        failure = f
        // Not found: no account has that name, so the header keeps exactly what was typed.
        if (f.kind == ProfileLookupFailure.NOT_FOUND || f.kind == ProfileLookupFailure.INVALID_NAME) lookupName = f.name
        f.identity?.let { resolved = it }
        val now = System.currentTimeMillis()
        if (f.kind == ProfileLookupFailure.RATE_LIMITED) {
            retryUntil = now + St.retrySeconds(f) * 1000
            retryHypixel = f.limiter == Limiter.HYPIXEL
        }
        if (f.kind == ProfileLookupFailure.NO_PROFILES) loadedAt = now
        val fallback = f.kind == ProfileLookupFailure.RATE_LIMITED || f.kind == ProfileLookupFailure.OFFLINE
        if (fallback && view?.identity?.name?.equals(f.name, ignoreCase = true) == true) return
        val cached = if (fallback) synchronized(cache) { cache[f.name.lowercase()] } else null
        if (cached != null) {
            view = cached.view
            profile = cached.view.profile
            member = cached.view.member
            resolved = cached.view.identity
            isSelfView = selfUuid()?.equals(cached.view.identity.uuidUndashed, ignoreCase = true) == true
            loadedAt = cached.at
            soulAnswer = cached.soul
            playerCaps = cached.caps
            capsLoaded = cached.capsLoaded
            return
        }
        view = null
        profile = null
        member = null
    }

    /** Soul stats and skill caps: separate requests with their own failure models; none blocks the screen. */
    private fun loadExtras(who: PlayerIdentity) {
        val own = isSelfView
        SoulScope.io.launch {
            val stats = try {
                SoulStatsClient.fetch(who.uuidUndashed, ownProfile = own)
            } catch (_: Throwable) {
                SoulStatsAnswer(null, SoulStatsClient.CODE_UNAVAILABLE)
            }
            onClient {
                if (view?.identity?.uuidUndashed == who.uuidUndashed) {
                    soulAnswer = stats
                    tree.invalidate()
                }
            }
            val caps = try {
                SkillCapsClient.caps(who.uuidUndashed)
            } catch (_: Throwable) {
                null
            }
            onClient {
                if (view?.identity?.uuidUndashed == who.uuidUndashed) {
                    playerCaps = caps
                    capsLoaded = true
                    remember()
                    tree.invalidate()
                }
            }
        }
    }

    private fun remember() {
        val v = view ?: return
        synchronized(cache) { cache[v.identity.name.lowercase()] = Cached(v, loadedAt, soulAnswer, playerCaps, capsLoaded) }
    }

    private fun showProfile(p: SkyblockProfile) {
        val id = view?.identity ?: return
        val m = p.member(id.uuidUndashed) ?: return
        profile = p
        member = m
        tree.close(PROFILE)
        scrolls.clear()
        tree.invalidate()
    }

    private fun lookup(name: String) {
        val n = name.trim()
        closeMenus()
        if (n.isEmpty()) return
        if (!PlayerIdentityResolver.isValidName(n)) {
            startLoading(n)
            accept(ProfileLookupFailure(n, "Not a valid username", n, ProfileLookupFailure.INVALID_NAME))
            return
        }
        ProfileViewerService.open(n)
    }

    private fun refresh() {
        if (loading || retryUntil > System.currentTimeMillis()) return
        val name = view?.identity?.name ?: lookupName.ifEmpty { return }
        ProfileViewerService.open(name, profile?.cuteName)
    }

    private fun goSection(id: String) {
        closeMenus()
        if (id == sectionId) return
        sectionId = id
        tree.setFocus(null, false)
        tree.requestFocus("nav:$id", false)
        tree.invalidate()
    }

    private fun context(now: Long, width: Int): ProfileContext? {
        val v = view ?: return null
        val p = profile ?: return null
        val m = member ?: return null
        return ProfileContext(
            v.identity, v.profiles, p, m, isSelfView,
            playerCaps?.forProfile(p.profileId, p.selected), capsLoaded, soulAnswer, now,
            opener = ::goSection,
            looker = ::lookup,
            width = width,
            state = viewState,
            tree = tree,
            figure = figure?.takeIf { it.uuidUndashed == v.identity.uuidUndashed }
                ?: ProfileFigure(v.identity.uuidUndashed, v.identity.name).also { figure = it },
        )
    }

    private fun visibleSections(ctx: ProfileContext?): List<ProfileSection> =
        if (ctx == null) ProfileSections.ALL else ProfileSections.ALL.filter { safe(true) { it.visible(ctx) } }

    private inline fun <T> safe(fallback: T, block: () -> T): T = try {
        block()
    } catch (e: Throwable) {
        logger.warn("Profile Viewer section failed: ${e.message}")
        fallback
    }

    override val minLayoutWidth = L.MIN_WIDTH
    override val minLayoutHeight = L.MIN_HEIGHT

    override fun beforeFrame() {
        val now = System.currentTimeMillis()
        if (view != null && itemRevision != ProfileItems.revision) tree.invalidate()
        if (now >= nextUpdate && (view != null || retryUntil > 0L || failure?.kind == ProfileLookupFailure.NO_PROFILES)) {
            if (retryUntil <= now) retryUntil = 0L
            nextUpdate = now + 1000
            tree.invalidate()
        }
    }

    override fun KitBuilder.build() {
        itemRevision = ProfileItems.revision
        val card = L.card(tree.width, tree.height)
        val now = System.currentTimeMillis()
        nextUpdate = now + 1000
        val ctx = context(now, card.bodyWidth)
        val shell = St.shell(loading, resolved != null || ctx != null, ctx != null, failure?.kind, now, loadedAt, retryUntil)
        sections = visibleSections(ctx)
        val current = sections.firstOrNull { it.id == sectionId } ?: sections.first().also { sectionId = it.id }
        rail = null
        center {
            surface {
                header(card, ctx, shell, now)
                separator()
                row(align = Align.STRETCH) {
                    if (shell.rail) navigation(card, ctx)
                    when {
                        shell.body == St.BODY_SECTION && ctx != null -> content(current, ctx, shell)
                        loading -> loadingBody()
                        else -> failureBody(shell, now)
                    }
                }.grow()
            }.sized(card.w, card.h).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.header(card: L.Card, ctx: ProfileContext?, shell: St.Shell, now: Long) {
        row(gap = 8) {
            val who = view?.identity ?: resolved
            if (shell.body == St.BODY_NOT_FOUND) {
                text("Profile Viewer", Type.TITLE)
            } else {
                if (who == null) skeleton(29, 29) else playerFace(who.uuidUndashed, who.name, 29)
                column(align = Align.START) {
                    text(who?.name ?: lookupName, Type.TITLE).tooltip(who?.name ?: lookupName)
                    val level = member?.skyblockLevel?.level
                    if (level != null) text("Level $level", Type.DETAIL, Tint.CYAN).tooltip("SkyBlock Level $level")
                    else if (loading) skeleton(55, 8)
                }.shrinks()
            }
            profileAnchor = null
            if (ctx != null) {
                val p = ctx.profile
                val count = ctx.profiles.profiles.size
                val suffix = if (p.selected) " · playing" else ""
                val detail = "${p.cuteName}$suffix · ${profileMode(p)}"
                if (count > 1) {
                    profileAnchor = button(p.cuteName, KitIcons["expand"]) { openProfiles() }
                        .key(PROFILE).tooltip("$detail\nSwitch profile ($count profiles, Ctrl+P)")
                } else chip(p.cuteName).tooltip(detail)
            }
            spacer()
            searchAnchor = box(Tokens.Radius.CONTROL, 0x11FFFFFF, 0x18FFFFFF, hoverFill = 0x20FFFFFF, gap = 7) {
                icon(KitIcons["search"], 14)
                text("Find player", Type.LABEL).shrinks()
                if (!card.compact) {
                    spacer()
                    kbd("Ctrl F")
                }
            }.padHV(10, 0).sized(card.searchWidth, 29).key(SEARCH).label("Find player")
                .tooltip("Look up a player (Ctrl+F)").onClick { openSearch() }
            button("You", variant = ButtonVariant.GHOST) { lookup(selfName()) }.tooltip("Your profile (Ctrl+M)")
            spacer()
            if (shell.status == St.STATUS_LOADING) {
                spinner().tooltip("Loading…")
            } else if (shell.status != St.STATUS_NONE) {
                val ago = Format.ago(now - loadedAt)
                val limited = shell.status == St.STATUS_RATE_LIMITED
                val status = when (shell.status) {
                    St.STATUS_RATE_LIMITED -> St.limitStatus(retryHypixel, secondsLeft(now))
                    St.STATUS_OFFLINE -> if (ctx == null) "Offline" else "Cached"
                    else -> ago
                }
                val tip = when (shell.status) {
                    St.STATUS_RATE_LIMITED -> St.limitStatusTip(retryHypixel)
                    St.STATUS_OFFLINE -> "Can't reach Soul's server."
                    else -> "Loaded from Hypixel $ago."
                }
                if (!card.compact) text(status, Type.DETAIL, Tokens.Text.SECONDARY).tooltip(tip)
                iconButton(KitIcons["refresh"], if (limited) status else "Refresh (R) · $status") { refresh() }
                    .sized(29, 29).enabled(!limited)
            }
            keysAnchor = iconButton(KitIcons["keys"], "Keyboard shortcuts (?)") { openKeys() }.sized(29, 29).key(KEYS)
            iconButton(KitIcons["close"], "Close (Esc)", spin = true) { onClose() }.sized(29, 29)
        }.padHV(12, 0).fixedHeight(54)
    }

    private fun KitBuilder.playerFace(uuid: String?, name: String, size: Int) {
        val id = MojangUuid.parse(uuid)
        if (id != null) face(id, name, size) else icon(KitIcons["user"], size)
    }

    private fun ProfileSection.symbol() = KitIcons[when (icon) {
        "pv_helmet" -> "shield"
        "pv_ring" -> "gem"
        "pv_bars" -> "chart"
        "pv_boxes" -> "box"
        "pv_skull" -> "sword"
        "pv_sword" -> "skull"
        "pv_sprout" -> "leaf"
        "pv_flame" -> "sun"
        "pv_swirl" -> "moon"
        "pv_dots" -> "grid"
        "pv_soul" -> "spark"
        else -> icon.removePrefix("pv_")
    }]

    private fun KitBuilder.navigation(card: L.Card, ctx: ProfileContext?) {
        windowRail(card.railWidth) {
            column(gap = 4) {
                rail = scroll {
                    column(gap = 1) {
                        var last = ProfileSection.GROUP_TOP
                        for (section in sections) {
                            if (section == SoulSection) continue
                            if (last != section.group) {
                                last = section.group
                                if (card.compact) separator() else caption(last).pad(8, 6, 8, 2)
                            }
                            navItem(section, ctx, card.compact)
                        }
                    }.padHV(3, 1)
                }.grow()
                separator()
                navItem(SoulSection, ctx, card.compact)
            }.padHV(6, 7)
        }
    }

    private fun KitBuilder.navItem(section: ProfileSection, ctx: ProfileContext?, compact: Boolean) {
        val lock = if (section == SoulSection && ctx?.soulState == St.SOUL_PRIVATE) "Private Soul stats"
            else ctx?.let { safe(null) { section.locked(it) } }
        val badge = if (lock == null && ctx != null) safe(null) { section.badge(ctx) } else null
        val soul = section == SoulSection
        val muted = ctx != null && safe(false) { section.muted(ctx) }
        val item = railItem(if (compact) "" else section.title, section.symbol(), section.id == sectionId, trailing = {
            if (!compact) {
                when {
                    lock != null -> icon(KitIcons["lock"], 12)
                    soul -> icon(KitIcons["right"], 12, if (muted) Tokens.Text.SECONDARY else Tint.VIOLET)
                    badge != null -> text(badge, Type.SMALL, Tokens.Text.SECONDARY)
                }
            }
        }) { goSection(section.id) }.key("nav:${section.id}").label(section.title)
        if (compact) {
            item.gap = 0
            item.padHV(if (soul) 11 else 8, 0)
        }
        val note = if (soul) "Recorded by Soul, not by Hypixel" else section.subtitle
        item.tooltip(listOfNotNull(section.title, lock ?: badge, note).joinToString(" · "))
    }

    private fun KitBuilder.content(section: ProfileSection, ctx: ProfileContext, shell: St.Shell) {
        column(gap = 9) {
            if (shell.banner != St.BANNER_NONE) freshness(shell, ctx.nowMs)
            if (section != OverviewSection) {
                row(gap = 9) {
                    icon(section.symbol(), color = Tint.VIOLET)
                    text(section.title, Type.PAGE_TITLE)
                    spacer()
                    text("${ctx.name} · ${ctx.profile.cuteName}", Type.DETAIL, Tokens.Text.SECONDARY).shrinks()
                }.apply { section.subtitle?.let { tooltip(it) } }
            }
            try {
                column(gap = 9) {
                    if (section == InventoriesSection) {
                        InventoriesSection.withControls(ctx, this) { body ->
                            bodyScroll("${section.id}:${viewState.get("inventories.container") ?: "all"}", body)
                        }
                    } else bodyScroll(section.id) { section.build(ctx, this) }
                }.grow()
            } catch (e: Exception) {
                logger.warn("Section ${section.id} failed to build: ${e.message}")
                emptyState(KitIcons["warn"], "This section couldn't be drawn", "Something in ${ctx.name}'s profile surprised it. Other sections still work.")
            }
        }.grow().apply { padding = L.bodyPadding }
    }

    private fun KitBuilder.bodyScroll(id: String, body: KitBuilder.() -> Unit) {
        // A section leaves the mounted tree entirely while another section is open.
        add(object : Scroll() {
            override fun newState() = scrolls.getOrPut(id) { ScrollState() }
        }) {
            column(gap = 10, block = body).apply { padding = L.scrollPadding }
        }.grow().key("${profile?.profileId}:$id")
    }

    private fun secondsLeft(now: Long) = ((retryUntil - now + 999) / 1000).coerceAtLeast(0L)

    private fun KitBuilder.freshness(shell: St.Shell, now: Long) {
        val ago = Format.ago(now - loadedAt)
        when (shell.banner) {
            St.BANNER_RATE_LIMITED -> {
                val left = secondsLeft(now)
                banner(St.limitTitle(retryHypixel, left), St.limitBanner(retryHypixel, left, ago).substringAfter("§r "),
                    KitIcons["clock"], Tint.AMBER)
            }
            St.BANNER_OFFLINE -> banner("You're offline", "Can't reach Soul's server. Showing the last profile saved $ago.", KitIcons["offline"], Tint.AMBER) {
                button("Try again") { refresh() }
            }
            else -> banner("Loaded $ago", "Things may have changed since.", KitIcons["clock"], Tint.AMBER) {
                button("Refresh") { refresh() }
            }
        }
    }

    private fun KitBuilder.loadingBody() {
        scroll {
            column(gap = 10) {
                skeleton(h = 80)
                row(gap = 10) { repeat(5) { skeleton(h = 58).grow() } }
                repeat(2) {
                    row(gap = 10) {
                        repeat(2) { surface(SurfaceStyle.TILE) { skeletonLines(5) }.pad(14).grow() }
                    }
                }
            }.pad(14)
        }.grow()
    }

    private fun KitBuilder.failureBody(shell: St.Shell, now: Long) {
        val name = resolved?.name ?: lookupName
        scroll {
            column(gap = 8, align = Align.CENTER, justify = Justify.CENTER) {
                val retry = { lookup(name) }
                when (shell.body) {
                    St.BODY_NOT_FOUND -> emptyState(KitIcons["user"], "Player not found",
                        "Check the spelling of $lookupName or choose a recent player. Names are 1 to 16 letters, numbers or underscores.")
                    St.BODY_NO_PROFILES -> emptyState(KitIcons["user"], "$name hasn't played SkyBlock",
                        "This account has no SkyBlock profiles. Profiles show up here a few minutes after someone first joins SkyBlock.")
                    St.BODY_OFFLINE_EMPTY -> emptyState(KitIcons["offline"], "Can't reach Soul's server",
                        "Profiles load through Soul's server, which isn't answering. Nothing is saved for $name yet.",
                        actionLabel = "Try again", onAction = retry)
                    St.BODY_RATE_LIMITED_EMPTY -> {
                        val left = secondsLeft(now)
                        emptyState(KitIcons["clock"], St.limitTitle(retryHypixel, left), St.limitText(retryHypixel, name, left),
                            actionLabel = if (left == 0L) "Try again" else null, onAction = retry)
                    }
                    else -> emptyState(KitIcons["warn"], failure?.headline ?: "Something went wrong", failure?.detail,
                        actionLabel = "Try again", onAction = retry)
                }
                if (shell.body == St.BODY_NOT_FOUND || shell.body == St.BODY_NO_PROFILES) {
                    flow {
                        for (entry in RecentPlayers.without(RecentPlayers.list(), name, view?.identity?.name, selfName())) {
                            button(entry.name) { lookup(entry.name) }
                        }
                    }
                }
            }.grow().pad(18)
        }.grow()
    }

    private fun closeMenus() {
        while (tree.hasOverlay) tree.closeTop()
    }

    private fun popup(key: String, anchor: Node?, width: Int, block: KitBuilder.() -> Unit) {
        if (anchor == null) return
        val alreadyOpen = tree.openOverlays.lastOrNull()?.key == key
        closeMenus()
        if (alreadyOpen) return
        val placement = if (key == KEYS) Placement.BELOW_END else Placement.BELOW
        tree.open(KitOverlay(key, placement, anchor = anchor) {
            surface(SurfaceStyle.POPUP, gap = 6, block = block).pad(10).fixedWidth(width)
        })
    }

    private fun profileMode(p: SkyblockProfile): String {
        val members = p.activeMemberCount
        val mode = when (val game = p.gameMode) {
            null, "" -> null
            "island" -> "Stranded"
            else -> game.replaceFirstChar { it.uppercase() }
        }
        return listOfNotNull(mode, if (members > 1) "Co-op · $members members" else "Solo").joinToString(" · ")
    }

    private fun openProfiles() = popup(PROFILE, profileAnchor, 226) {
        caption("Switch profile")
        scroll {
            column(gap = 6) {
                val v = view ?: return@column
                for (p in v.profiles.profiles) {
                    val m = p.member(v.identity.uuidUndashed)
                    val selected = p.profileId == profile?.profileId
                    val title = if (p.selected) "${p.cuteName} · playing" else p.cuteName
                    val detail = profileMode(p) + (m?.skyblockLevel?.let { " · Level ${it.level}" } ?: "")
                    val row = listRow(title, detail, selected = selected, trailing = {
                        if (selected) icon(KitIcons["check"])
                    }) { showProfile(p) }.enabled(m != null)
                    if (m != null) {
                        val avg = m.skillAverageCapped(playerCaps?.forProfile(p.profileId, p.selected))
                        val skills = avg?.let { "Skill avg ${String.format(Locale.ROOT, "%.1f", it)} · " }.orEmpty()
                        row.tooltip("$detail\n${skills}Cata ${m.catacombsLevel.level}\nSwitch instantly without another lookup.")
                    }
                }
            }
        }.limits(maxH = tree.height - 132)
    }

    private fun openKeys() = popup(KEYS, keysAnchor, 300) {
        caption("Keyboard shortcuts")
        scroll {
            column(gap = 6) {
                for ((key, action) in shortcuts) row(gap = 6) {
                    text(action).shrinks()
                    spacer()
                    kbd(key)
                }
            }.pad(0, 0, 6, 0)
        }.limits(maxH = tree.height - 132)
    }

    private class SearchRow(val name: String, val right: String, val uuid: String?, val group: String?)

    private fun searchRows(query: String): List<SearchRow> {
        val q = query.trim()
        val now = System.currentTimeMillis()
        val rows = ArrayList<SearchRow>()
        if (q.isNotEmpty()) rows += SearchRow(q, "Enter", null, null)
        val me = selfName()
        if (me.contains(q, true)) rows += SearchRow(me, "Ctrl M", selfUuid(), "You")
        for (r in RecentPlayers.without(RecentPlayers.list(), me, view?.identity?.name)) {
            if (r.name.contains(q, true)) rows += SearchRow(r.name, Format.ago(now - r.at), r.uuid, "Recent players")
        }
        for (p in PartyManager.getPartyState()?.members?.values.orEmpty()) {
            if (!p.name.equals(me, true) && p.name.contains(q, true)) {
                rows += SearchRow(p.name, "party", p.uuid?.let(MojangUuid::undashed), "In your party")
            }
        }
        return rows
    }

    private fun openSearch() {
        val query = state("")
        val highlight = state(-1)
        popup(SEARCH, searchAnchor, 300) {
            val rows = searchRows(query.value)
            val index = highlight.value
            val results = ArrayList<Node>(rows.size)
            lateinit var list: Scroll
            textField(query, "Minecraft name", KitIcons["search"]) { highlight.value = -1 }.label("Minecraft name").apply {
                maxLength = 16
                allow = { it == '_'.code || it < 128 && it.toChar().isLetterOrDigit() }
                onSubmit = { typed -> lookup(rows.getOrNull(highlight.peek())?.name ?: typed) }
                onKey = { key, _ ->
                    if ((key == Keys.DOWN || key == Keys.UP) && rows.isNotEmpty()) {
                        val current = highlight.peek().coerceAtMost(rows.lastIndex)
                        val next = if (key == Keys.DOWN) (current + 1) % rows.size
                            else if (current <= 0) rows.lastIndex else current - 1
                        val node = results[next]
                        list.reveal(node.y, node.y + node.h)
                        highlight.value = next
                        true
                    } else false
                }
            }
            list = scroll {
                column(gap = 4) {
                    var group: String? = null
                    for ((i, entry) in rows.withIndex()) {
                        if (entry.group != group) {
                            group = entry.group
                            caption(entry.group.orEmpty())
                        }
                        if (entry.group == null) {
                            results += button("Look up ${entry.name}", KitIcons["enter"], ButtonVariant.ACCENT) {
                                lookup(entry.name)
                            }.enabled(PlayerIdentityResolver.isValidName(entry.name))
                        } else {
                            results += listRow(entry.name, selected = i == index, leading = {
                                playerFace(entry.uuid, entry.name, 20)
                            }, trailing = {
                                if (entry.group == "You") chip("You")
                                text(entry.right, Type.DETAIL, Tokens.Text.SECONDARY)
                            }) { lookup(entry.name) }.key("${entry.group}:${entry.name}")
                        }
                    }
                }.pad(0, 0, 6, 0)
            }.limits(maxH = tree.height - 168).key(query.value)
            text("Enter looks up · Up / Down choose · Esc closes", Type.SMALL, Tokens.Text.SECONDARY)
        }
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val key = event.key()
        val field = tree.focused as? TextField
        if (event.hasControlDown()) {
            when (key) {
                InputConstants.KEY_F -> openSearch()
                InputConstants.KEY_P -> openProfiles()
                InputConstants.KEY_M -> lookup(selfName())
                else -> return super.keyPressed(event)
            }
            return true
        }
        if (key == InputConstants.KEY_ESCAPE && field != null) {
            if (field.value.isNotEmpty()) field.replace(0, field.value.length, "")
            else if (!tree.closeTop()) tree.setFocus(null, false)
            return true
        }
        if (tree.hasOverlay) {
            if (key == InputConstants.KEY_SLASH && event.hasShiftDown() && tree.openOverlays.last().key == KEYS) {
                tree.close(KEYS)
                return true
            }
            return super.keyPressed(event)
        }
        when {
            key == InputConstants.KEY_PAGEDOWN || key == InputConstants.KEY_DOWN && event.hasAltDown() -> stepSection(1)
            key == InputConstants.KEY_PAGEUP || key == InputConstants.KEY_UP && event.hasAltDown() -> stepSection(-1)
            field != null -> return super.keyPressed(event)
            key == InputConstants.KEY_F5 || key == InputConstants.KEY_R -> refresh()
            key == InputConstants.KEY_SLASH -> if (event.hasShiftDown()) openKeys() else openSearch()
            else -> {
                val digit = KitInput.key(key) - Keys.DIGIT_0
                if (digit !in 0..9) return super.keyPressed(event)
                if (digit == 0) goSection(SoulSection.id) else sections.getOrNull(digit - 1)?.let { goSection(it.id) }
            }
        }
        return true
    }

    private fun stepSection(delta: Int) {
        val i = sections.indexOfFirst { it.id == sectionId }
        goSection(sections[(i + delta).coerceIn(0, sections.lastIndex)].id)
    }

    override fun onClose() {
        val target = parent
        if (target != null) minecraft?.setScreenAndShow(target) else super.onClose()
    }

    override fun removed() {
        figure = null
        super.removed()
    }
}
