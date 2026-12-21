package com.soulreturns.config.gui

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.Soul
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.menu.Detector
import com.soulreturns.config.gui.menu.MenuState
import com.soulreturns.config.gui.menu.NowContext
import com.soulreturns.config.gui.menu.NowGroup
import com.soulreturns.config.gui.menu.RightNow
import com.soulreturns.config.gui.menu.SearchItem
import com.soulreturns.config.gui.menu.visibleOption
import com.soulreturns.config.gui.model.ActionOption
import com.soulreturns.config.gui.model.ConfigOption
import com.soulreturns.config.gui.model.FeatureCard
import com.soulreturns.config.gui.model.SettingsSection
import com.soulreturns.config.gui.model.SettingsTab
import com.soulreturns.config.gui.model.SliderOption
import com.soulreturns.config.gui.model.SoundOption
import com.soulreturns.features.dashboard.DashboardScreen
import com.soulreturns.features.dashboard.SearchEntry
import com.soulreturns.features.dashboard.SoulSearch
import com.soulreturns.features.dungeons.map.DungeonMapConfigScreen
import com.soulreturns.features.dungeons.sync.SoulBackendChannel
import com.soulreturns.features.fishing.FishingTracker
import com.soulreturns.features.inventory.InventoryInfoScreen
import com.soulreturns.features.inventorybuttons.InventoryButtonsScreen
import com.soulreturns.features.keybinds.CommandKeybindScreen
import com.soulreturns.features.profileviewer.gui.ProfileViewerScreen
import com.soulreturns.features.profit.dragon.DragonProfitTracker
import com.soulreturns.features.updater.UpdateNotices
import com.soulreturns.features.updater.UpdateScreen
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.platform.devaccess.DevAccess
import com.soulreturns.platform.http.BackendAuth
import com.soulreturns.platform.http.BackendClient
import com.soulreturns.platform.http.SoulHttp
import com.soulreturns.platform.realtime.RealtimeClient
import com.soulreturns.platform.updater.UpdateNotice
import com.soulreturns.platform.updater.UpdatePhase
import com.soulreturns.platform.updater.UpdateService
import com.soulreturns.platform.updater.UpdateSnapshot
import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.scale.AutoUiScale
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.KitToasts
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.StripItem
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.ToastCorner
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alert
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.banner
import com.soulreturns.soulkit.ui.collapsible
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.drawerHost
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flash
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.link
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.passwordField
import com.soulreturns.soulkit.ui.railGroup
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.segmentedItems
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.sortableList
import com.soulreturns.soulkit.ui.span
import com.soulreturns.soulkit.ui.spinner
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.toastStack
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.windowRail
import com.soulreturns.sound.gui.SoundLibraryScreen
import com.soulreturns.sound.gui.SoundPick
import com.soulreturns.sound.gui.SoundPickerScreen
import com.soulreturns.sound.gui.SoundReplacerScreen
import com.soulreturns.util.WindowSystem
import kotlinx.coroutines.launch
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import kotlin.math.min

/** Soul's settings, optionally opened on a feature (`f:<id>`), a Settings tab (`s:<tab>[:<section>]`) or an activity (`a:<id>`). */
class SoulConfigScreen(
    private val parent: Screen? = null,
    target: String? = null,
) : KitScreen(Component.literal("Soul Config")), RowHost {
    companion object {
        private const val WIDE = 1000
        private const val TALL = 640
        private const val MARGIN = 12
        private const val RAIL_W = 200
        private const val DRAWER_W = 382
        private const val PICK_W = 180
        private const val START = "start"
        private const val SETTINGS = "s:"
        private const val DRAWER_DONE = "drawer-done"
        private const val DRAWER_MASTER = "drawer-master"

        // The hidden developer unlock: this many clicks on the version in About, each within the gap of the previous one.
        private const val VERSION_CLICKS = 7
        private const val VERSION_CLICK_GAP_MS = 1500L

        private const val OFF_TINT = 0xFF8A8F98.toInt()
        private const val UPD_GREEN = 0xFF4ADE80.toInt()
        private const val UPD_RED = 0xFFE05252.toInt()
        private const val RAIL_FILL = 0x08FFFFFF
        private const val RAIL_EDGE = 0x0FFFFFFF
        private val COUNT = TypeStyle(10f, 600, 0f, false, 12f)

        private class Tip(val kind: String, val text: String, val button: String, val action: String)

        /** Pinned's tip card: a new one each time the menu opens, the refresh button cycles. Only true facts. */
        private val TIPS =
            listOf(
                Tip("Did you know", "Ctrl+K searches every feature and setting.", "Try it", "pal"),
                Tip("Tip", "Right-click a HUD in the Move GUI for its settings.", "Open Move GUI", "movegui"),
                Tip("Tip", "Hold Alt while dragging in the Move GUI to ignore snapping.", "Open Move GUI", "movegui"),
                Tip("Tip", "Scroll over a HUD in the Move GUI to scale it.", "Open Move GUI", "movegui"),
                Tip("Did you know", "The Move GUI has undo and redo (Ctrl+Z, Ctrl+Y).", "Open Move GUI", "movegui"),
                Tip("Tip", "Arrow keys nudge the selected HUD in the Move GUI.", "Open Move GUI", "movegui"),
                Tip("Tip", "Middle-click an item in a sack menu to track it, again to untrack.", "Go to", "f:sacks"),
                Tip("Tip", "Right-click an inventory button to open the buttons editor.", "Open editor", "invbuttons"),
                Tip("Did you know", "/sp <name> opens the Profile Viewer for any player.", "Go to", "s:profile:spv"),
                Tip("Tip", "Click \"Profile\" in the SkyBlock info beside your inventory to open your own profile.", "Go to", "f:sbinfo"),
                Tip("Tip", "With price tooltips on, hold Shift on an item for its value and stack total.", "Go to", "f:prices"),
                Tip("Did you know", "Right-click a bound key in Settings and choose Clear to unbind it.", "Go to", "s:shortcuts:cmdkeys"),
            )

        /** Counts menu opens, so each open shows the next tip. */
        private var opens = 0

        /** Opens the menu on [cardId]'s drawer (a HUD's "settings" entry). */
        fun forFeature(parent: Screen?, cardId: String): SoulConfigScreen = SoulConfigScreen(parent, "f:$cardId")

        /** Opens the menu on a Settings tab, optionally pointing at one of its sections. */
        fun forSettings(parent: Screen?, tab: String, section: String? = null): SoulConfigScreen =
            SoulConfigScreen(parent, if (section == null) "s:$tab" else "s:$tab:$section")

        /** Opens the menu where a search result points (the dashboard's palette), as choosing it in the menu's own search would. */
        fun forSearch(parent: Screen?, item: SearchItem): SoulConfigScreen = SoulConfigScreen(parent).also { it.pendingSearch = item }

        private fun ic(name: String) = SoulSearch.ic(name)

        private fun alpha(c: Int, a: Float): Int = ((a * 255f + 0.5f).toInt() shl 24) or (c and 0xFFFFFF)

        private fun plural(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"
    }

    // ---------------------------------------------------------------- state

    /** [START], an activity id, or [SETTINGS] + a Settings tab id. */
    private val page = state(START)

    /** The tab each activity shows. */
    private val tabs = state<Map<String, String>>(emptyMap())

    private enum class Origin { GRID, PINNED, RECENT }

    private data class DrawerTarget(val id: String, val origin: Origin)

    private val drawerTarget = state<DrawerTarget?>(null)

    private data class Fold(val open: Boolean = false, val reveal: Int = 0)

    private val folds = state<Map<String, Fold>>(emptyMap())

    override val minLayoutWidth: Int get() = WIDE + 2 * MARGIN
    override val pending: KitState<Map<SliderOption, Double>> = state(emptyMap())

    private val onboarding = state(false)
    private val picks = state<Set<String>>(emptySet())
    private val tip = state(0)

    /** Bumped when anything the pages show changed outside them (config, SoulKit settings, updates, Right now). */
    private val rev = state(0)

    /** What a jump points at (a card, an option or `sec:<id>`) and its flash token. */
    private var flashTarget: Any? = null
    private var flashCount = 0

    private val toasts = KitToasts()
    private var pendingTarget = target
    private var pendingSearch: SearchItem? = null
    private var started = false

    private var seenCfg: Any? = null
    private var seenKit: Any? = null
    private var seenUpdate: Any? = null
    private var seenDev = false
    private var now = NowContext(null)
    private var nowGroups: List<NowGroup> = emptyList()
    private var nowTicks = 0

    private var versionClicks = 0
    private var lastVersionClickAt = 0L

    init {
        // The first start's question takes an answer: Esc does not dismiss it.
        tree.onEscape = { if (!onboarding.peek()) onClose() }
    }

    override fun init() {
        super.init()
        // Back from a screen it opened: the same tree, so nothing replays.
        if (started) return
        started = true
        tip.value = opens++ % TIPS.size
        refreshNow()
        if (!cfg.menu.onboardingDone) onboarding.value = true else openInitialTarget()
    }

    private fun openInitialTarget() {
        pendingTarget?.let { jump(it) }
        pendingSearch?.let { choose(it) }
        pendingTarget = null
        pendingSearch = null
    }

    override fun tick() {
        val c = cfg
        val kit = SoulKitSettings.current
        val upd = UpdateService.snapshot
        val dev = DevAccess.unlocked
        var changed = c !== seenCfg || kit !== seenKit || upd !== seenUpdate || dev != seenDev
        seenCfg = c
        seenKit = kit
        seenUpdate = upd
        seenDev = dev
        if (++nowTicks >= 20) {
            nowTicks = 0
            changed = refreshNow() || changed
        }
        if (changed) rev.update { it + 1 }
    }

    /** Reads Right now again; true when it changed. */
    private fun refreshNow(): Boolean {
        val n = RightNow.live(parent)
        if (n == now && nowGroups.isNotEmpty() == (n.area != null || n.active.isNotEmpty())) return false
        now = n
        nowGroups = RightNow.groups(ConfigRegistry.cards, n)
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val mods = event.modifiers()
        val ctrl = mods and InputConstants.MOD_CONTROL != 0 || mods and InputConstants.MOD_SUPER != 0
        if (ctrl && event.key() == InputConstants.KEY_K && !tree.hasOverlay && !onboarding.peek() && tree.focused?.capturesKeys != true) {
            openSearch()
            return true
        }
        return super.keyPressed(event)
    }

    override fun onClose() {
        val back = parent
        if (back != null) minecraft?.setScreenAndShow(back) else super.onClose()
    }

    private fun go(screen: Screen) {
        minecraft?.setScreenAndShow(screen)
    }

    private fun goHome() = go(parent ?: DashboardScreen.screen(null))

    private fun toast(text: String) {
        toasts.push(text, durationMs = 2600)
    }

    // ---------------------------------------------------------------- navigation

    private fun navKey(page: String) = "nav:$page"
    private fun tabsKey(activity: String) = "tabs:$activity"

    private fun navigate(id: String) {
        page.value = id
        drawerTarget.value = null
        flashTarget = null
        tree.requestFocus(navKey(id))
    }

    private fun openStart() = navigate(START)

    private fun openActivity(id: String, tab: String? = null) {
        val t = tab ?: RightNow.tabFor(id, ConfigRegistry.cards, now) ?: tabs.peek()[id] ?: ConfigRegistry.tabsOf(id).firstOrNull()?.id ?: ""
        tabs.update { it + (id to t) }
        navigate(id)
    }

    private fun openSettings(tab: String) {
        navigate(SETTINGS + tab)
        MenuState.markSeen("s:$tab")
    }

    private fun openDrawer(target: DrawerTarget, reveal: Boolean = false) {
        drawerTarget.value = target
        MenuState.markSeen("f:${target.id}")
        tree.requestFocus(DRAWER_DONE, reveal || tree.focusVisible)
    }

    private fun openFeature(card: FeatureCard, reveal: Boolean = false) {
        openActivity(card.activity, card.tab)
        openDrawer(DrawerTarget(card.id, Origin.GRID), reveal)
        setFlash(card)
    }

    private fun closeDrawer() {
        val target = drawerTarget.peek() ?: return
        drawerTarget.value = null
        val openerPresent = ConfigRegistry.card(target.id) != null && when (target.origin) {
            Origin.GRID -> true
            Origin.PINNED -> target.id in cfg.menu.pins
            Origin.RECENT -> target.id in cfg.menu.recent
        }
        tree.requestFocus(if (openerPresent) target else navKey(page.peek()))
    }

    /** `f:<card>` opens and points at a card; `s:<tab>[:<section>]` a Settings tab (and section); `a:<activity>` an activity. */
    private fun jump(target: String) {
        val parts = target.split(":")
        if (parts[0] == "f") {
            val card = ConfigRegistry.card(parts.getOrNull(1) ?: return) ?: return
            openFeature(card)
        } else if (parts[0] == "s") {
            val id = parts.getOrNull(1) ?: return
            val tab = ConfigRegistry.visibleSettingsTabs().find { it.id == id } ?: return
            openSettings(id)
            tab.sections.find { it.id == parts.getOrNull(2) }?.let { section ->
                setFlash("sec:${section.id}")
                val first = section.simple.firstOrNull { it.visible() && !it.disabled() }
                if (first != null) tree.requestFocus(first)
            }
        } else if (parts[0] == "a") {
            val id = parts.getOrNull(1) ?: return
            if (ConfigRegistry.activity(id) != null) openActivity(id)
        }
    }

    private fun setFlash(target: Any) {
        flashTarget = target
        flashCount++
        rev.update { it + 1 }
    }

    override fun flashOf(target: Any): Any? = if (flashTarget == target) flashCount else null

    override fun focusOption(opt: ConfigOption) = tree.requestFocus(opt)

    private fun choose(item: SearchItem) {
        val card = item.card
        if (item.kind == SearchItem.Kind.FEATURE && card != null) {
            openFeature(card, reveal = true)
        } else if (item.kind == SearchItem.Kind.PAGE) {
            val tab = item.settingsTab
            if (tab != null) {
                openSettings(tab)
                tree.requestFocus(navKey(SETTINGS + tab), visible = true)
            } else {
                val activity = item.activity ?: return
                openActivity(activity, item.tab)
                val hasStrip = item.tab != null && ConfigRegistry.tabsOf(activity).size > 1
                tree.requestFocus(if (hasStrip) tabsKey(activity) else navKey(activity), visible = true)
            }
        } else if (card != null) {
            openFeature(card, reveal = true)
            val opt = item.visibleOption(if (item.advanced) card.advanced else card.simple)
            revealOption(opt, foldId = card.id, advanced = item.advanced, fallback = DRAWER_DONE)
        } else {
            val tab = ConfigRegistry.visibleSettingsTabs().find { it.id == item.settingsTab } ?: return
            val section = tab.sections.find { it.id == item.section } ?: return
            openSettings(tab.id)
            val opt = item.visibleOption(if (item.advanced) section.advanced else section.simple)
            if (opt == null) setFlash("sec:${section.id}")
            revealOption(opt, foldId = "set:${section.id}", advanced = item.advanced, fallback = navKey(SETTINGS + tab.id))
        }
    }

    private fun revealOption(opt: ConfigOption?, foldId: String, advanced: Boolean, fallback: String) {
        if (opt != null) {
            if (advanced && !cfg.menu.alwaysAdvanced) {
                // A fresh open fold is fully laid out before focus and scroll reveal the destination.
                folds.update { it + (foldId to Fold(true, (it[foldId]?.reveal ?: 0) + 1)) }
            }
            setFlash(opt)
        }
        tree.requestFocus(if (opt != null && !opt.disabled()) opt else fallback, visible = true)
    }

    private fun openSearch() {
        SoulSearch.open(tree, parent, ::run)
    }

    private fun run(e: SearchEntry) {
        val card = e.card
        if (e.kind == SearchEntry.FEATURE && card != null) {
            openFeature(card, reveal = true)
        } else if (e.kind == SearchEntry.JUMP) {
            choose(e.item ?: return)
        } else if (e.kind == SearchEntry.LOOKUP) {
            ProfileViewerScreen.lookup(e.player ?: return, this)
        } else {
            val id = e.destination?.id ?: return
            if (id == "features") openStart()
            else if (id == "news") go(DashboardScreen.screen(this))
            else SoulSearch.openDestination(id, this, tree)
        }
    }

    // ---------------------------------------------------------------- frame

    override fun KitBuilder.build() {
        val winW = (tree.width - 2 * MARGIN).coerceIn(1, WIDE)
        val winH = (tree.height - 2 * MARGIN).coerceIn(1, TALL)
        stack {
            center {
                surface(SurfaceStyle.WINDOW) {
                    scope {
                        if (onboarding.value) {
                            onboardingPage(winW)
                        } else {
                            row(align = Align.STRETCH) {
                                rail()
                                column {
                                    scope { pageArea() }.grow()
                                    scope { applyBar() }
                                }.pad(17, 17, 17, 12).grow()
                            }.grow()
                        }
                    }.grow()
                }.pad(0).sized(winW, winH).enter(Enter.WINDOW)
            }
            toastStack(toasts, ToastCorner.BOTTOM_RIGHT)
        }
    }

    // ---------------------------------------------------------------- rail

    private fun KitBuilder.rail() {
        windowRail(RAIL_W, RAIL_FILL, RAIL_EDGE) {
            column(gap = 7) {
                row(gap = 5) {
                    button("Home", icon("left"), ButtonVariant.GHOST, ::goHome)
                    spacer()
                    button("Done", variant = ButtonVariant.GHOST, onClick = ::onClose)
                }
                box(
                    Tokens.Radius.ICON_BOX, Tokens.Surface.ROW_HOVER, Tokens.Border.CONTROL,
                    hoverFill = Tokens.Surface.CONTROL, hoverRing = alpha(Tokens.Accent.BASE, 0.65f),
                    halo = alpha(Tokens.Accent.BASE, 0.16f), gap = 7,
                ) {
                    spacer()
                    icon(icon("search"), 14)
                    text("Search", Tokens.Type.LABEL, Tokens.Text.BODY)
                    kbd("Ctrl K")
                    spacer()
                }.fixedHeight(28).label("Search features and settings (Ctrl K)").onClick(::openSearch)
                scroll {
                    scope(gap = 2) { railItems() }.pad(0, 0, 4, 6)
                }.grow()
            }.pad(9, 10, 9, 10)
        }
    }

    private fun KitBuilder.railItems() {
        rev.value
        val current = page.value
        val pins = cfg.menu.pins.count { ConfigRegistry.card(it) != null }
        railItem("Pinned", icon("pushpin"), selected = current == START, trailing = {
            if (pins > 0) text("$pins", COUNT, Tokens.Text.DIM)
        }, onClick = ::openStart).key(navKey(START)).label("Pinned, ${plural(pins, "feature")}")
        railGroup("Features")
        val cardsByActivity = ConfigRegistry.cards.groupBy { it.activity }
        for (a in ConfigRegistry.activities) {
            val cards = cardsByActivity[a.id] ?: continue
            val total = cards.count { it.master != null }
            val on = cards.count { it.master?.get() == true }
            val fresh = cards.any { MenuState.isNew("f:${it.id}") }
            val why = RightNow.why(a.id, null, nowGroups)
            val title = buildString {
                append(a.name)
                if (total > 0) append(", $on of $total on")
                if (fresh) append(", new features")
                if (why.isNotEmpty()) append(", matters now: $why")
            }
            railItem(a.name, ic(a.icon), selected = current == a.id, trailing = {
                row(gap = 5) {
                    if (fresh) dot(Tokens.Accent.BASE, pulse = false).tooltip("New features")
                    if (why.isNotEmpty()) dot(Tokens.Tint.GREEN, pulse = false).tooltip("Matters now: $why")
                    if (total > 0) text("$on/$total", COUNT, Tokens.Text.SECONDARY)
                }
            }) { openActivity(a.id) }.key(navKey(a.id)).tooltip(title)
        }
        railGroup("Soul")
        for (t in ConfigRegistry.visibleSettingsTabs()) {
            val id = SETTINGS + t.id
            val fresh = MenuState.isNew(id)
            val update = if (t.id == "about") updateDot(UpdateService.snapshot) else null
            railItem(t.name, ic(t.icon), selected = current == id, trailing = {
                if (update != null) dot(update.first, pulse = false).tooltip(update.second)
                else if (fresh) chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT)
            }) { openSettings(t.id) }.key(navKey(id)).label(
                t.name + when {
                    update != null -> ", ${update.second}"
                    fresh -> ", new"
                    else -> ""
                },
            )
        }
    }

    // ---------------------------------------------------------------- page

    private fun KitBuilder.pageArea() {
        rev.value
        val p = page.value
        val selected = drawerTarget.value?.let { ConfigRegistry.card(it.id) }
        urgentBanner()
        drawerHost(
            open = selected != null, onClose = ::closeDrawer, width = DRAWER_W, inset = 0,
            drawer = { if (selected != null) drawer(selected) },
        ) {
            if (p.startsWith(SETTINGS)) {
                val tab = ConfigRegistry.visibleSettingsTabs().find { it.id == p.removePrefix(SETTINGS) }
                if (tab != null) settingsPage(tab) else pinnedPage()
            } else if (p != START && ConfigRegistry.activity(p) != null) {
                activityPage(p, selected)
            } else {
                pinnedPage()
            }
        }.grow()
    }

    private fun KitBuilder.header(title: String, sub: String?, advanced: Boolean) {
        row(gap = 8) {
            column {
                text(title, Tokens.Type.PAGE_TITLE, Tokens.Text.STRONG, wrap = true)
                if (sub != null) text(sub, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
            }.grow().shrinks()
            if (advanced) {
                row(gap = 8) {
                    text("Advanced", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                    toggle(cfg.menu.alwaysAdvanced, "Advanced everywhere") { v -> MenuState.set { copy(alwaysAdvanced = v) } }
                }.tooltip("Opens every Advanced fold")
            }
        }.enter(Enter.SLIDE)
    }

    /** The red strip on every page while this version is withdrawn or below the minimum; it stays until Soul is updated. */
    private fun KitBuilder.urgentBanner() {
        val s = UpdateService.snapshot
        val urgent = s.urgent ?: return
        val to = s.release?.let { "Please update to v${it.version}." } ?: "Please update."
        val v = "v${s.running}"
        val (title, text) = if (urgent.kind == UpdateNotice.REVOKED) {
            val why = urgent.detail?.trim()?.trimEnd('.')?.replaceFirstChar { it.uppercase() } ?: "It has a known problem"
            "Soul $v was withdrawn" to "$why. Everything keeps working. $to"
        } else {
            "Soul $v is too old for the backend" to "Prices, party sync and notifications may stop working. $to"
        }
        banner(title, text, icon("warn"), tint = UPD_RED, tint2 = Tokens.State.WARN) {
            button("Update now", variant = ButtonVariant.ACCENT) { if (s.canInstall) UpdateService.install() else go(UpdateScreen(this@SoulConfigScreen, UpdateScreen.OFFER)) }
        }.label("$title. $text")
        gap(h = 12)
    }

    // ---------------------------------------------------------------- activity page

    private fun KitBuilder.activityPage(id: String, selected: FeatureCard?) {
        val a = ConfigRegistry.activity(id) ?: return
        val cardsByTab = ConfigRegistry.cards.filter { it.activity == id }.groupBy { it.tab }
        val tabList = a.tabs.filter { it.id in cardsByTab }
        val tab = tabs.value[id]?.takeIf { it in cardsByTab } ?: tabList.firstOrNull()?.id.orEmpty()
        val total = cardsByTab.values.sumOf { cards -> cards.count { it.master != null } }
        val on = cardsByTab.values.sumOf { cards -> cards.count { it.master?.get() == true } }
        val matter = nowGroups.asSequence().flatMap { it.cards.asSequence() }.filter { it.activity == id }.distinct().count()

        header(a.name, "$on of $total on" + if (matter > 0) " · $matter matter right now" else "", true)
        if (tabList.size > 1) {
            gap(h = 9)
            val items = tabList.map { t ->
                val fresh = cardsByTab.getValue(t.id).any { MenuState.isNew("f:${it.id}") }
                val why = RightNow.why(id, t.id, nowGroups)
                StripItem(
                    t.name, dot = if (why.isNotEmpty()) Tokens.Tint.GREEN else 0, tag = if (fresh) "NEW" else null,
                    dotLabel = why.takeIf { it.isNotEmpty() }?.let { "Matters now: $it" },
                )
            }
            segmentedItems(items, tabList.indexOfFirst { it.id == tab }.coerceAtLeast(0), "${a.name} tabs") { i ->
                flashTarget = null
                tabs.update { it + (id to tabList[i].id) }
            }.alignSelf(Align.START).key(tabsKey(id))
        }
        gap(h = 9)
        scroll {
            grid(Track.repeat(2), gap = 8) {
                for (c in cardsByTab[tab].orEmpty()) cardTile(c, c === selected)
            }.pad(0, 0, 4, 6)
        }.grow().key("activity:$id:$tab")
    }

    private fun KitBuilder.cardTile(c: FeatureCard, selected: Boolean) {
        val on = c.master?.get() == true
        val blocked = c.blockedBy()
        val line = if (blocked != null && !on) blocked else c.line
        val n = c.simple.count { it.visible() } + c.advanced.count { it.visible() }
        val details = if (n == 0) "Details" else plural(n, "option")
        val target = DrawerTarget(c.id, Origin.GRID)
        flash(flashOf(c), Tokens.Radius.TILE) {
            tile(
                if (on || c.master == null) Tokens.Tint.BLUE else OFF_TINT, ic(c.icon), c.name, line,
                arrow = false, selected = selected, chip = { masterControl(c) },
            ) {
                gap(h = 4)
                row(gap = 5) {
                    cardChips(c)
                    spacer()
                    button("$details ›", variant = ButtonVariant.GHOST) { openDrawer(target) }
                        .key(target).label("$details for ${c.name}").tooltip(line)
                }
            }.pad(14, 14, 14, 10).enter(Enter.RISE)
        }.key(c.id)
    }

    private fun KitBuilder.cardChips(c: FeatureCard) {
        if (c.hud) chip("HUD", Tokens.Tint.VIOLET)
        if (MenuState.isNew("f:${c.id}")) chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT)
        if (c.beta) chip("BETA", Tokens.Tint.AMBER)
        if (c.secret) chip("SECRET", Tokens.Tint.PINK)
    }

    /** The card's switch, or Open for a switchless card with a screen. */
    private fun KitBuilder.masterControl(c: FeatureCard): Node? {
        val m = c.master
        return if (m != null) {
            val on = m.get()
            toggle(on, c.name, m.set).enabled(on || c.blockedBy() == null)
        } else {
            c.openAction?.let { open -> button("Open") { action(open) }.label("Open ${c.name}") }
        }
    }

    // ---------------------------------------------------------------- drawer

    private fun KitBuilder.drawer(c: FeatureCard) {
        val on = c.master?.get() == true
        val pinned = c.id in cfg.menu.pins
        column(gap = 5) {
            row(gap = 8) {
                column(gap = 2) {
                    text(c.name, Tokens.Type.TITLE, Tokens.Text.STRONG, wrap = true)
                    text(ConfigRegistry.pathOf(c), Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true)
                }.grow().shrinks()
                button("Done", variant = ButtonVariant.GHOST, onClick = ::closeDrawer)
                    .key(DRAWER_DONE).label("Done with ${c.name}")
            }
            row(gap = 7) {
                masterControl(c)?.key(DRAWER_MASTER)
                if (c.master != null) text(if (on) "On" else "Off", Tokens.Type.LABEL, Tokens.Text.SECONDARY)
                spacer()
                val action = if (pinned) "Unpin" else "Pin"
                button(action, icon(if (pinned) "pushpin_on" else "pushpin")) {
                    MenuState.togglePin(c.id)
                    toast(if (pinned) "${c.name} unpinned" else "${c.name} pinned")
                }.key("drawer-pin").label("$action ${c.name}")
            }
        }.pad(12, 9, 12, 9)
        separator()
        scroll {
            column(gap = 10) {
                text(c.description, Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true)
                val chips = c.contexts.map { (Detector.of(it)?.label ?: it) to (it in now.active) } +
                    c.where.map { RightNow.areaLabel(it) to (it == now.area || it == now.subLocation) }
                if (chips.isNotEmpty()) {
                    column(gap = 5) {
                        caption("When it matters")
                        flow(gap = 5, rowGap = 5) {
                            for ((label, lit) in chips) {
                                chip(label, if (lit) Tokens.Tint.GREEN else OFF_TINT, dot = lit)
                                    .tooltip(if (lit) "Here now" else "Not here now")
                            }
                        }
                    }
                }
                val simple = c.simple.filter { it.visible() }
                val adv = c.advanced.filter { it.visible() }
                val blocked = c.blockedBy()
                val master = c.master
                if (blocked != null && !on) {
                    note("Needs Clean up inventory on with the crafting grid, recipe book and off-hand slot hidden.", "Hide all three") {
                        ConfigManager.update { copy(general = general.copy(cleanUpInventory = true, hideCraftingGrid = true, hideRecipeBook = true, hideOffhandSlot = true)) }
                        toast("Clean up inventory on: crafting grid, recipe book and off-hand slot hidden")
                        tree.requestFocus(DRAWER_DONE)
                    }
                } else if (master != null && !on && (simple.isNotEmpty() || adv.isNotEmpty())) {
                    note("Off while ${c.name} is off. These keep their values and apply once you switch it on.", "Turn on") {
                        master.set(true)
                        tree.requestFocus(DRAWER_MASTER)
                    }
                }
                if (simple.isNotEmpty()) {
                    rowsBox(simple)
                } else if (adv.isEmpty()) {
                    val message = if (master != null) "Nothing to set: the switch is all there is." else "No additional settings."
                    text(message, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
                }
                advancedFold(c.id, adv)
            }.pad(12, 9, 12, 12)
        }.grow().key("drawer-options:${c.id}")
    }

    private fun KitBuilder.note(text: String, button: String, onClick: () -> Unit) {
        surface(SurfaceStyle.FIELD, gap = 6) {
            text(text, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
            button(button, variant = ButtonVariant.ACCENT, onClick = onClick).alignSelf(Align.START)
        }.pad(8)
    }

    private fun KitBuilder.rowsBox(options: List<ConfigOption>) {
        column(gap = 6) { optionRows(options, this@SoulConfigScreen) }
    }

    /** "Advanced · n more settings": a fold, or always open while Advanced is on everywhere. */
    private fun KitBuilder.advancedFold(id: String, adv: List<ConfigOption>) {
        if (adv.isEmpty()) return
        val more = plural(adv.size, "more setting")
        if (cfg.menu.alwaysAdvanced) {
            row(gap = 8) {
                caption("Advanced")
                text(more, Tokens.Type.SMALL, Tokens.Text.DIM)
            }.pad(2, 4, 2, 0)
            rowsBox(adv)
        } else {
            val fold = folds.value[id] ?: Fold()
            collapsible(
                "Advanced", open = fold.open,
                onToggle = { open -> folds.update { it + (id to fold.copy(open = open)) } },
                trailing = { text(more, Tokens.Type.SMALL, Tokens.Text.DIM) },
            ) { rowsBox(adv) }.key("advanced:$id:${fold.reveal}")
        }
    }

    // ---------------------------------------------------------------- settings pages

    private fun KitBuilder.settingsPage(tab: SettingsTab) {
        val sub = if (tab.id == "about") "Version, updates and the software Soul builds on" else tab.sections.joinToString(" · ") { it.title }
        header(tab.name, sub, true)
        gap(h = 14)
        scroll {
            column(gap = 10) {
                if (tab.id == "about") aboutCard()
                grid(Track.repeat(2), gap = 8) {
                    for (sec in tab.sections) {
                        val rows = sec.simple.count { it.visible() } + sec.advanced.count { it.visible() }
                        if (rows == 0) continue
                        flash(flashOf("sec:${sec.id}"), Tokens.Radius.TILE) { sectionTile(sec) }
                            .span(cols = if (tab.id == "interface" || rows > 8) 2 else 1).key(sec.id)
                    }
                }
            }.pad(0, 0, 4, 6)
        }.grow().key("settings-page:${tab.id}")
    }

    private fun KitBuilder.sectionTile(sec: SettingsSection) {
        surface(SurfaceStyle.TILE, gap = 5) {
            caption(sec.title)
            sec.subtitle?.let { text(it, Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true) }
            optionRows(sec.simple, this@SoulConfigScreen, framed = false)
            advancedFold("set:${sec.id}", sec.advanced.filter { it.visible() })
        }.pad(10, 12, 10, 10).enter(Enter.RISE)
    }

    /** The Apply bar under the page while a slider that applies on Apply (UI Scale) holds a new value. */
    private fun KitBuilder.applyBar() {
        val p = pending.value
        if (p.isEmpty()) return
        val text = if (p.size == 1) {
            val (opt, v) = p.entries.first()
            val name = if (opt.label == ConfigRegistry.UI_SCALE) "Scale" else opt.label
            "$name changes to ${formatSlider(opt, v)} when you apply"
        } else {
            "${p.size} changes wait for Apply"
        }
        gap(h = 10)
        box(Tokens.Radius.CONTROL, alpha(Tokens.Accent.BASE, 0.12f), alpha(Tokens.Accent.BASE, 0.35f), gap = 8) {
            icon(icon("info"), 14, Tokens.Accent.LIGHT)
            text(text, Tokens.Type.LABEL, Tokens.Text.BODY).grow().shrinks()
            button("Undo", variant = ButtonVariant.GHOST) { finishPending(apply = false) }
            button("Apply", variant = ButtonVariant.ACCENT) { finishPending(apply = true) }
        }.pad(12, 7, 7, 7).label(text).enter(Enter(dy = 8f, durationMs = Tokens.Motion.FADE))
    }

    private fun finishPending(apply: Boolean) {
        val p = pending.peek()
        if (apply) for ((opt, v) in p) opt.set(v)
        pending.value = emptyMap()

        val current = page.peek()
        val tab = if (current.startsWith(SETTINGS)) {
            ConfigRegistry.visibleSettingsTabs().find { it.id == current.removePrefix(SETTINGS) }
        } else null
        val option = p.keys.firstOrNull { opt -> tab?.sections?.any { opt in it.simple } == true && opt.visible() && !opt.disabled() }
        tree.requestFocus(
            when {
                drawerTarget.peek() != null -> DRAWER_DONE
                option != null -> option
                else -> navKey(current)
            },
        )
    }

    // ---------------------------------------------------------------- About

    private fun KitBuilder.aboutCard() {
        val s = UpdateService.snapshot
        val (status, color) = updateStatus(s)
        val loader = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("fabricloader").map { it.metadata.version.friendlyString }.orElse("?")
        surface(SurfaceStyle.TILE, gap = 8) {
            row(gap = 14) {
                box(Tokens.Radius.ICON_BOX, alpha(Tokens.Accent.BASE, 0.18f)) { icon(icon("spark"), 20, Tokens.Accent.LIGHT) }.sized(40, 40).pad(10)
                column(gap = 2) {
                    text("Soul", Tokens.Type.HEADING, Tokens.Accent.LIGHT)
                    row {
                        add(VersionText("v${Soul.modVersion}") { onVersionClick() })
                        text(" · Minecraft ${net.minecraft.SharedConstants.getCurrentVersion().name()} · Fabric Loader $loader · GPL-3.0-or-later", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                    }
                    row(gap = 6) {
                        dot(color, pulse = false)
                        text(status, Tokens.Type.SMALL, Tokens.Text.SECONDARY).shrinks()
                    }.label(status)
                }.grow().shrinks()
                button("Discord") { WindowSystem.openUri(ConfigRegistry.DISCORD_URL) }
                button("GitHub") { WindowSystem.openUri(ConfigRegistry.GITHUB_URL) }
            }
            row {
                text("Please share problems and feedback on ", Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                link("Discord", Tokens.Type.SMALL) { WindowSystem.openUri(ConfigRegistry.DISCORD_URL) }
                text(" or ", Tokens.Type.SMALL, Tokens.Text.DIM)
                link("GitHub issues", Tokens.Type.SMALL) { WindowSystem.openUri(ConfigRegistry.GITHUB_ISSUES_URL) }
            }
        }.pad(14, 12, 14, 12).enter(Enter.RISE)
    }

    /**
     * The version text in About: plain text with no hover, focus, tooltip or narration hint. While developer access
     * is locked it counts clicks for the hidden unlock.
     */
    private class VersionText(private val text: String, private val click: () -> Unit) : Node() {
        override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
            size(kotlin.math.ceil(ctx.textWidth(text, Tokens.Type.SMALL)).toInt(), kotlin.math.ceil(Tokens.Type.SMALL.lineHeight).toInt())

        override fun drawSelf(d: KitDraw) {
            d.text(text, x.toFloat(), y.toFloat(), Tokens.Type.SMALL, Tokens.Text.DIM)
        }

        override val hoverable: Boolean get() = false
        override val focusable: Boolean get() = false
        override val pressable: Boolean get() = !DevAccess.unlocked

        init {
            onClick = click
        }

        override fun narration(): String = text
    }

    /** About's status line and its dot color. */
    private fun updateStatus(s: UpdateSnapshot): Pair<String, Int> {
        val r = s.release
        val urgent = s.urgent
        if (urgent != null) return (if (urgent.kind == UpdateNotice.REVOKED) "Withdrawn: please update" else "Below the minimum version: please update") to UPD_RED
        if (s.phase == UpdatePhase.READY_RESTART && r != null) return "Restart to update to v${r.version}" to Tokens.Accent.BASE
        if (s.phase == UpdatePhase.DOWNLOADING && r != null) return "Downloading v${r.version} · ${(s.progress * 100).toInt()} %" to Tokens.Accent.BASE
        if (s.phase == UpdatePhase.ERROR && r != null) return "Updating to v${r.version} failed" to UPD_RED
        if (s.phase == UpdatePhase.AVAILABLE && r != null && !s.skipped) return "v${r.version} available" to Tokens.Accent.BASE
        if (s.checking) return "Checking for updates…" to Tokens.Text.DIM
        val ago = if (s.lastCheckedAt == 0L) "" else " · checked ${agoText(s.lastCheckedAt)}"
        return "Up to date$ago" to UPD_GREEN
    }

    private fun agoText(at: Long): String {
        val min = (System.currentTimeMillis() - at) / 60_000
        return if (min < 1) "just now" else if (min < 60) "$min min ago" else "${min / 60} h ago"
    }

    /** About's rail dot: restart pending (accent) or withdrawn (red), with its tooltip. */
    private fun updateDot(s: UpdateSnapshot): Pair<Int, String>? {
        val urgent = s.urgent
        if (urgent != null) return UPD_RED to (if (urgent.kind == UpdateNotice.REVOKED) "This version was withdrawn" else "This version is below the minimum")
        val r = s.release
        if (s.phase == UpdatePhase.READY_RESTART && r != null) return Tokens.Accent.BASE to "Restart to update to v${r.version}"
        return null
    }

    // ---------------------------------------------------------------- Pinned page

    private fun KitBuilder.pinnedPage() {
        header("Pinned", "Your pinned features and what you changed last", false)
        gap(h = 9)
        val pins = cfg.menu.pins.mapNotNull(ConfigRegistry::card)
        val recent = cfg.menu.recent.mapNotNull(ConfigRegistry::card)
        scroll {
            column(gap = 10) {
                scope { tipCard() }
                row(gap = 8) {
                    caption("Pinned")
                    spacer()
                    if (pins.size > 1) text("Drag the handle or use its Up and Down keys", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                }.pad(2, 6, 2, 0)
                if (pins.isEmpty()) {
                    text("Pin features from their details to keep them here.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                } else {
                    sortableList(
                        pins, "Pinned features", height = 44, key = { it.id }, itemLabel = { it.name },
                        onMove = { from, to ->
                            val index = cfg.menu.pins.indexOf(pins[to].id)
                            if (index >= 0) MenuState.movePin(pins[from].id, index)
                        },
                    ) { miniControls(it, Origin.PINNED) }
                }
                caption("Recently changed").pad(2, 8, 2, 0)
                if (recent.isEmpty()) {
                    text("Features you change show up here.", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                } else {
                    column(gap = 4) {
                        for (c in recent) {
                            surface(SurfaceStyle.TILE) {
                                row(gap = 6) { miniControls(c, Origin.RECENT) }
                            }.pad(6, 2, 6, 2).key(c.id)
                        }
                    }
                }
            }.pad(0, 0, 4, 6)
        }.grow().key(START)
    }

    private fun KitBuilder.miniControls(c: FeatureCard, origin: Origin) {
        val target = DrawerTarget(c.id, origin)
        railItem(c.name, ic(c.icon), sub = ConfigRegistry.pathOf(c)) { openDrawer(target) }
            .grow().shrinks().key(target)
        masterControl(c)
    }

    private fun KitBuilder.tipCard() {
        val t = TIPS[tip.value % TIPS.size]
        surface(SurfaceStyle.TILE) {
            row(gap = 10) {
                column(gap = 2) {
                    caption(t.kind.uppercase(), Tokens.Accent.LIGHT)
                    text(t.text, Tokens.Type.DETAIL, Tokens.Text.BODY, wrap = true, maxLines = 2)
                }.grow().shrinks()
                button(t.button) { tipAction(t.action) }
                iconButton(icon("refresh"), "Next tip", spin = true) { tip.update { (it + 1) % TIPS.size } }
            }
        }.pad(14, 10, 10, 10).enter(Enter.RISE)
    }

    private fun tipAction(what: String) {
        if (what == "pal") openSearch()
        else if (what == "movegui") HudEditor.open(this)
        else if (what == "invbuttons") action("openInventoryButtons")
        else jump(what)
    }

    // ---------------------------------------------------------------- first start

    private fun KitBuilder.onboardingPage(winW: Int) {
        val chosen = picks.value
        val cardIds = ConfigRegistry.onboardingPicks.filter { it.id in chosen }.flatMap { it.cards }.distinct()
        val names = cardIds.mapNotNull { ConfigRegistry.card(it)?.name }
        val cols = 3
        val w = min(winW - 56, cols * PICK_W + (cols - 1) * 10)
        scroll {
            column(align = Align.CENTER) {
                column(gap = 12) {
                    row(gap = 10) {
                        icon(icon("spark"), 22, Tokens.Accent.LIGHT)
                        text("Welcome to Soul! What do you play?", Tokens.Type.PAGE_TITLE, Tokens.Text.STRONG).shrinks()
                    }.enter(Enter.SLIDE)
                    text(
                        "Pick everything that fits. We switch on a few features for each; everything else stays off. Change anything later.",
                        Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true,
                    )
                    grid(Track.repeat(cols), gap = 10) {
                        for (p in ConfigRegistry.onboardingPicks) {
                            val on = p.id in chosen
                            val flip = { picks.update { if (p.id in it) it - p.id else it + p.id } }
                            tile(
                                if (on) Tokens.Tint.BLUE else OFF_TINT, ic(p.icon), p.name, plural(p.cards.size, "feature"),
                                compact = true, arrow = false, selected = on, onClick = flip,
                            ).label("${p.name}, ${if (on) "picked" else "not picked"}").enter(Enter.RISE)
                        }
                    }
                    text(if (names.isEmpty()) "Nothing picked yet." else "Turns on: " + names.joinToString(", "), Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
                    row(gap = 8) {
                        button("Skip", variant = ButtonVariant.GHOST) { finishOnboarding(emptyList()) }
                        spacer()
                        button(if (cardIds.isEmpty()) "Turn them on" else "Turn on ${plural(cardIds.size, "feature")}", variant = ButtonVariant.ACCENT) {
                            finishOnboarding(cardIds)
                        }.enabled(cardIds.isNotEmpty())
                    }
                }.fixedWidth(w)
            }.pad(28, 28, 28, 22)
        }.grow()
    }

    private fun finishOnboarding(cardIds: List<String>) {
        var n = 0
        for (id in cardIds) {
            val master = ConfigRegistry.card(id)?.master ?: continue
            if (!master.get()) master.set(true)
            n++
        }
        MenuState.set { copy(onboardingDone = true) }
        onboarding.value = false
        picks.value = emptySet()
        openStart()
        openInitialTarget()
        if (cardIds.isNotEmpty()) toast("${plural(n, "feature")} on")
    }

    // ---------------------------------------------------------------- actions

    override fun action(opt: ActionOption) {
        val url = opt.url
        if (url != null) WindowSystem.openUri(url) else action(opt.actionId)
    }

    override fun pickSound(opt: SoundOption) {
        go(SoundPickerScreen(this, SoundPick(opt.purpose, opt.label, opt.get(), opt.allowNone, onPick = { opt.set(it) })))
    }

    private fun action(id: String) {
        if (id == "openMapConfig") {
            go(DungeonMapConfigScreen(this))
        } else if (id == ConfigRegistry.MOVE_GUI) {
            HudEditor.open(this)
        } else if (id == ConfigRegistry.CHAT_SETTINGS) {
            go(com.soulreturns.features.chat.ChatSettingsScreen.create(this))
        } else if (id == "openCommandKeybinds") {
            go(CommandKeybindScreen(this))
        } else if (id == "openInventoryButtons") {
            MenuState.markSeen("f:invbuttons")
            go(InventoryButtonsScreen(this))
        } else if (id == "openSearchEverywhere") {
            MenuState.markSeen("f:searcheverywhere")
            go(com.soulreturns.features.search.SearchEverywhere.screen(this))
        } else if (id == "openContests") {
            MenuState.markSeen("f:contests")
            com.soulreturns.features.contests.ContestsNav.openHome()
        } else if (id == "openMessages") {
            if (cfg.messages.window) com.soulreturns.features.messages.MessagesScreen.open(null, this) else toast("Turn on Messages window first")
        } else if (id == "messagesPinSet" || id == "messagesPinChange") {
            val change = id == "messagesPinChange"
            prompt(
                if (change) "Change your messages PIN" else "Set a messages PIN",
                if (change) "4 to 8 digits. Instances that entered the old PIN stay unlocked." else "4 to 8 digits. Every other instance needs it once before it loads your Soul messages.",
                if (change) "Change PIN" else "Set PIN",
            ) { p -> messagesPin(p) { pin, done -> com.soulreturns.features.messages.SoulMessages.setPin(pin, done) } }
        } else if (id == "messagesPinUnlock") {
            prompt("Enter your messages PIN", "Once on this instance, to load your Soul messages here.", "Unlock") { p ->
                messagesPin(p) { pin, done -> com.soulreturns.features.messages.SoulMessages.unlock(pin, done) }
            }
        } else if (id == "messagesPinRemove") {
            tree.confirm("Remove the messages PIN?", "Every instance loads your Soul messages without a PIN again.", "Remove") {
                com.soulreturns.features.messages.SoulMessages.removePin { error -> onClient { toast(error ?: "Messages PIN removed") } }
            }
        } else if (id == "openInventoryInfo") {
            go(InventoryInfoScreen(this))
        } else if (id == "openSoundLibrary") {
            go(SoundLibraryScreen(this))
        } else if (id == "openSoundReplacer") {
            go(SoundReplacerScreen(this))
        } else if (id == "openScoreboardSetup") {
            go(com.soulreturns.features.scoreboard.gui.ScoreboardSetupScreen(this))
        } else if (id == "openWardrobe") {
            go(com.soulreturns.features.cosmetics.wardrobe.WardrobeScreen(this))
        } else if (id == ConfigRegistry.AUTO_UI_SCALE) {
            pending.update { p -> p.filterKeys { it.label != ConfigRegistry.UI_SCALE } }
            AutoUiScale.applyPick()
            toast("UI size set to ${SoulUi.scale} for this monitor")
        } else if (id == "replayOnboarding") {
            picks.value = emptySet()
            onboarding.value = true
        } else if (id == "applyBackendUrl") {
            reconnectBackend()
        } else if (id == "updateCheck") {
            UpdateService.checkNow()
            toast("Checking for updates")
        } else if (id == "updateUnskip") {
            UpdateService.unskip()
        } else if (id == "updateCopyLink") {
            minecraft?.keyboardHandler?.setClipboard(UpdateNotices.DOWNLOAD_PAGE)
            toast("Download link copied")
        } else if (id == "lockDevAccess") {
            tree.confirm(
                "Lock developer mode?",
                "The Dev tab, /soul dev and the dev keybinds disappear from this client. Unlocking again needs the developer password.",
                "Lock",
            ) {
                DevAccess.lock()
                openSettings("about")
            }
        } else if (id == "resetFishingSession") {
            FishingTracker.resetSession()
            toast("Fishing session counters and the stopwatch are back to zero")
        } else if (id == "resetDragonSession") {
            DragonProfitTracker.resetSession()
            toast("Dragon session counters are back to zero")
        } else if (id == "resetDragonAllTime") {
            // Confirmed: the stats file is local and nothing anywhere holds a second copy of it.
            tree.confirm(
                "Reset all-time dragons?",
                "Every dragon, drop and Summoning Eye recorded on this SkyBlock profile is erased.\nThere is no copy of it anywhere else.",
                "Erase", danger = true,
            ) {
                DragonProfitTracker.resetAll()
                toast("All-time dragon counters cleared")
            }
        }
    }

    /** Runs [block] on the client thread while this menu is still the open screen. */
    private fun onClient(block: () -> Unit) {
        Minecraft.getInstance().execute { if (minecraft?.gui?.screen() === this) block() }
    }

    /** An open password prompt: its field, whether it is working, and the error shown under the field. */
    private class Prompt {
        val value = state("")
        val busy = state(false)
        val error = state<String?>(null)
        var dialog: com.soulreturns.soulkit.ui.KitDialog? = null
    }

    /** A masked prompt; [submit] runs on the primary button and closes the dialog itself (it may stay open on an error). */
    private fun prompt(title: String, text: String, button: String, submit: (Prompt) -> Unit) {
        val p = Prompt()
        p.dialog = tree.dialog(
            title, text, icon("lock"),
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction(button, DialogRole.PRIMARY, enabled = { !p.busy.value && p.value.value.isNotEmpty() }) {
                    p.error.value = null
                    submit(p)
                    false
                },
            ),
        ) {
            passwordField(p.value).label(title)
            scope {
                val err = p.error.value
                if (p.busy.value) {
                    row(gap = 6) {
                        spinner(12)
                        text("Working…", Tokens.Type.SMALL, Tokens.Text.DIM)
                    }
                } else if (err != null) {
                    text(err, Tokens.Type.SMALL, Tokens.State.DANGER, wrap = true)
                }
            }
        }
    }

    private fun success(p: Prompt, title: String, text: String) {
        p.dialog?.close()
        tree.alert(title, text, icon = icon("ok_circle"))
    }

    /** Runs a messages PIN [call]: checks the shape, shows progress, then the result or the error in place. */
    private fun messagesPin(p: Prompt, call: (String, (String?) -> Unit) -> Unit) {
        val pin = p.value.peek()
        if (pin.length !in 4..8 || pin.any { !it.isDigit() }) {
            p.error.value = "The PIN is 4 to 8 digits."
            return
        }
        p.busy.value = true
        call(pin) { error ->
            onClient {
                p.busy.value = false
                if (error == null) success(p, "Messages PIN", "Done. Your Soul messages load on this instance.") else p.error.value = error
            }
        }
    }

    private fun onVersionClick() {
        val nowMs = System.currentTimeMillis()
        versionClicks = if (nowMs - lastVersionClickAt > VERSION_CLICK_GAP_MS) 1 else versionClicks + 1
        lastVersionClickAt = nowMs
        if (versionClicks < VERSION_CLICKS) return
        versionClicks = 0
        prompt("Developer access", "Enter the developer password.", "Unlock") { p ->
            val password = p.value.peek()
            p.busy.value = true
            SoulScope.io.launch {
                val error = try {
                    DevAccess.unlock(password)
                } catch (t: Exception) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    "Something went wrong: ${t.message}"
                }
                onClient {
                    p.busy.value = false
                    if (error == null) {
                        success(p, "Developer mode unlocked", "Settings has a Dev tab now. /soul dev shows up in tab completion after you next join a server.")
                    } else {
                        p.error.value = error
                    }
                }
            }
        }
    }

    /**
     * Applies the Backend URL field and reconnects: the config field overrides any `-Dsoul.backendUrl` /
     * `SOUL_BACKEND_URL`, auth is cleared and redone against the new host, the live dungeon stream is dropped (it
     * reconnects to the new host), and a dialog reports the result.
     */
    private fun reconnectBackend() {
        SoulHttp.overrideEnvWithConfig = true
        val url = SoulHttp.backendBaseUrl()
        val busy = tree.dialog("Reconnecting…", "Authenticating with\n$url", icon("cloud"), actions = emptyList()) {
            row(gap = 6) { spinner(14) }
        }
        Thread({
            BackendAuth.clear()
            val token = try {
                BackendAuth.ensureAuthenticated(forceRefresh = true)
            } catch (_: Throwable) {
                null
            }
            try {
                BackendClient.reset()
                RealtimeClient.reconnect("backend URL changed")
                SoulBackendChannel.onDungeonEnd()
            } catch (_: Throwable) {
            }
            val ok = token != null
            onClient {
                busy.close()
                if (ok) {
                    tree.alert("Connected", "Authenticated with\n$url", icon = icon("ok_circle"))
                } else {
                    tree.alert("Connection failed", "Could not authenticate with\n$url\n\nCheck the URL and that you're online, then try again.", icon = icon("x_circle"))
                }
            }
        }, "soul-backend-reconnect").apply { isDaemon = true }.start()
    }
}
