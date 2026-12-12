package com.soulreturns.features.dashboard

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.Soul
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.config.gui.menu.MenuSearch
import com.soulreturns.config.gui.menu.MenuState
import com.soulreturns.config.gui.menu.Releases
import com.soulreturns.config.gui.menu.RightNow
import com.soulreturns.features.chat.ChatSettingsScreen
import com.soulreturns.features.contests.ContestsStore
import com.soulreturns.features.contests.gui.ContestsFormat
import com.soulreturns.features.contests.gui.ContestsNavState
import com.soulreturns.features.contests.gui.ContestsScreen
import com.soulreturns.features.cosmetics.wardrobe.WardrobeScreen
import com.soulreturns.features.dungeons.map.DungeonMapConfigScreen
import com.soulreturns.features.inventorybuttons.InventoryButtonsScreen
import com.soulreturns.features.keybinds.CommandKeybindScreen
import com.soulreturns.features.messages.MessagesScreen
import com.soulreturns.features.profileviewer.gui.ProfileFigure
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
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.Insets
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitNumbers
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.PaletteRanker
import com.soulreturns.soulkit.ui.Presence
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.TickerLine
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.banner
import com.soulreturns.soulkit.ui.countNumber
import com.soulreturns.soulkit.ui.countdown
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.faceStack
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.iconSquare
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.keyHint
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.openMenu
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.profileOf
import com.soulreturns.soulkit.ui.rankRow
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.skeleton
import com.soulreturns.soulkit.ui.skeletonCircle
import com.soulreturns.soulkit.ui.span
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.ticker
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.sound.gui.SoundLibraryScreen
import com.soulreturns.sound.gui.SoundReplacerScreen
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.component.ResolvableProfile
import java.time.LocalTime
import java.util.IdentityHashMap

/**
 * What `/soul` opens (spec `mocks/dashboard/`, design a, the Bento window): a greeting, the Features tile with what
 * matters right now, Contests, Friends and Messages from Soul's backend, the tools, the update banner and the What's-new
 * ticker. Every tile has a loading, empty, offline and error state ([DashboardRules]); the data comes from
 * [DashboardData]. Screens it opens come back here on Esc, without replaying the entrance; Esc here returns to [back]
 * (the menu it was opened over, or the game). Ctrl K or the search pill opens the palette ([DashboardSearch]).
 */
class DashboardScreen private constructor(private val back: Screen?) : KitScreen(Component.literal("Soul")) {
    companion object {
        /** The dashboard over [back] (a menu it returns to on Esc; null = the game). */
        fun screen(back: Screen?): Screen = DashboardScreen(back)

        /** Opens it from a command, once the chat screen the command was typed into has closed. */
        fun open() {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(DashboardScreen(null)) }
        }

        /** The window's natural width (`.win` 1000 px); narrower, it reflows. */
        private const val WIDE = 1000
        private const val MID = 600
        private const val MARGIN = 12
        private const val PILL_W = 300
        private const val PILL_NARROW_W = 240

        /** Below this Features-tile width the activity squares and "All features" no longer fit one row. */
        private const val NARROW_TILE = 340

        private val P11 = TypeStyle(11f, 400, 0f, false, 14f)
        private val P11B = TypeStyle(11.5f, 600, 0f, false, 14f)
        private val SUP = TypeStyle(14f, 600, 0f, false, 18f)
        private val TINY = TypeStyle(10f, 400, 0f, false, 12.5f)
        private val NOTE = TypeStyle(11f, 400, 0f, false, 15.5f)
        private val STATUS = TypeStyle(10f, 600, 0f, false, 12f)
        private const val TOOLS_CAPTION = 0xFF666A73.toInt()
        private const val UNREAD = 0xFFC9CCD3.toInt()
        private const val VALUE = 0xFFDDDDDD.toInt()
        private val URGENT = 0xFFE05252.toInt()

        private const val CONTEST_PITCH = "Race your friends for the most loot value from Crystal Nucleus runs."

        private fun alpha(c: Int, a: Float): Int = ((a * 255f + 0.5f).toInt() shl 24) or (c and 0xFFFFFF)

        private fun ic(name: String): KitIcon = KitIcons.find(name) ?: icon("sliders")
        private val LOG = com.soulreturns.util.SoulLogger("Soul/Dashboard")
    }

    /** The Features tile is too narrow for the full activity row (set by each build from the window width). */
    private var narrow = false

    private val data = DashboardData(back)
    private val snap get() = data.snap

    /** The welcome scene: decided once, so the first visit keeps it while the player goes in and out of its screens. */
    private val fresh = DashboardRules.fresh(cfg.menu.onboardingDone, cfg.menu.dashboardUsed)
    private val name: String = Minecraft.getInstance().gameProfile.name()
    private val you: ResolvableProfile = profileOf(Minecraft.getInstance().gameProfile)
    private val profiles = HashMap<String, ResolvableProfile>()
    private var started = false

    override fun init() {
        super.init()
        // Back from a screen it opened: the same tree, so nothing replays.
        if (started) return
        started = true
        data.opened()
        if (!cfg.menu.dashboardUsed) MenuState.set { copy(dashboardUsed = true) }
    }

    override fun tick() {
        data.tick()
        if (cfg.dev.debugMode) logFrameCost()
    }

    private var lastFrameLog = 0L

    /** With `dev.debugMode`: the library frame cost every 5 s, for checking the idle cost. */
    private fun logFrameCost() {
        val now = System.currentTimeMillis()
        if (now - lastFrameLog < 5000 || stats.windowFrames < 60) return
        lastFrameLog = now
        LOG.info(
            String.format(
                java.util.Locale.ROOT, "frame avg %.3f ms (max %.3f) · %.0f B/frame avg · %d of %d frames allocation-free",
                stats.averageMs, stats.maxMs, stats.averageBytes, stats.zeroAllocFrames, stats.windowFrames,
            ),
        )
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val mods = event.modifiers()
        val ctrl = mods and InputConstants.MOD_CONTROL != 0 || mods and InputConstants.MOD_SUPER != 0
        if (ctrl && event.key() == InputConstants.KEY_K && !tree.hasOverlay) {
            openSearch()
            return true
        }
        return super.keyPressed(event)
    }

    override fun onClose() {
        val target = back
        if (target != null) minecraft?.setScreenAndShow(target) else super.onClose()
    }

    private fun go(screen: Screen) {
        minecraft?.setScreenAndShow(screen)
    }

    private fun profile(uuid: String?, name: String): ResolvableProfile =
        if (uuid == null) profiles.getOrPut("n:$name") { ResolvableProfile.createUnresolved(name) } else profiles.getOrPut(uuid) { ProfileFigure.profile(uuid) }

    // ------------------------------------------------------------------ layout

    override fun KitBuilder.build() {
        val w = tree.width
        val winW = if (w >= WIDE + 2 * MARGIN) WIDE else (w - 2 * MARGIN).coerceAtLeast(260)
        scroll {
            column(align = Align.CENTER, justify = Justify.CENTER) {
                window(winW)
            }.pad(MARGIN, 12, MARGIN, 12).limits(minH = tree.height)
        }
    }

    /** The window (`.win.a`): top row, update banner, the four tiles, the tools, the footer. */
    private fun KitBuilder.window(winW: Int) {
        val inner = winW - 44
        val cols = if (winW >= WIDE) 3 else if (inner >= MID - 44) 2 else 1
        val featuresW = if (cols == 3) 372 else if (cols == 2) (inner - 10) / 2 else inner
        narrow = featuresW < NARROW_TILE
        surface {
            top(cols)
            scope {
                val b = snap.select { it.update }
                if (b != null) {
                    gap(h = 14)
                    updateBanner(b)
                }
            }.key("banner")
            gap(h = 16)
            tiles(cols).key("tiles")
            caption("Tools", TOOLS_CAPTION).pad(2, 14, 2, 6)
            scope { tools(if (cols == 3 || (inner - 30) / 4 >= 200) 4 else if (cols == 2) 2 else 1) }.key("tools")
            footer(cols)
        }.pad(22, 22, 22, 14).fixedWidth(winW).enter(Enter.WINDOW)
    }

    // ------------------------------------------------------------------ top

    private fun KitBuilder.top(cols: Int) {
        row(gap = 10) {
            row(gap = 12) {
                scope {
                    val link = snap.select { it.link }
                    face(you, 40, presence = if (link == Link.OFFLINE) Presence.AWAY else if (link == Link.LIVE) Presence.ONLINE else null).label(name)
                }
                column(gap = 2) {
                    val hello = if (fresh) "Welcome to Soul, " else DashboardRules.greeting(LocalTime.now().hour) + ", "
                    // Narrow: only the name fits beside the search and close buttons.
                    val runs = if (narrow) listOf(Run(name, Tokens.Text.STRONG, bold = true)) else listOf(Run(hello), Run(name, Tokens.Text.STRONG, bold = true))
                    rich(runs, Tokens.Type.HEADING, wrap = false).shrinks()
                    scope {
                        val off = snap.select { it.link == Link.OFFLINE }
                        if (fresh) {
                            text("Everything Soul can do starts here. Begin with what you play.", P11, Tokens.Text.DIM, wrap = true, maxLines = 2)
                        } else if (off) {
                            text("Features and tools work as usual. Friends, contests and messages wait for the connection.", P11, Tokens.Text.DIM, wrap = true, maxLines = 2)
                        } else {
                            val where = snap.select { it.location }
                            row(gap = 5) {
                                icon(icon("pin"), 12)
                                text(where, P11, Tokens.Text.DIM).shrinks()
                            }.label(where)
                        }
                    }
                }.grow().shrinks()
            }.grow().shrinks().enter(Enter.SLIDE)
            if (cols == 1) {
                iconButton(icon("search"), "Search (Ctrl K)") { openSearch() }
            } else {
                box(
                    Tokens.Radius.ICON_BOX, Tokens.Surface.ROW_HOVER, Tokens.Border.CONTROL,
                    hoverFill = Tokens.Surface.CONTROL, hoverRing = alpha(Tokens.Accent.BASE, 0.65f), halo = alpha(Tokens.Accent.BASE, 0.16f), gap = 8,
                ) {
                    icon(icon("search"), 15)
                    text("Search features, settings, players…", Tokens.Type.LABEL, Tokens.Text.DIM).grow().shrinks()
                    kbd("Ctrl K")
                }.sized(if (cols == 3) PILL_W else PILL_NARROW_W, 34).also { it.padding = Insets(11, 0, 9, 0) }.label("Search features, settings, players (Ctrl K)").onClick { openSearch() }
            }
            iconButton(icon("close"), "Close", spin = true) { onClose() }
        }.limits(minH = 44)
    }

    // ------------------------------------------------------------------ update banner

    private fun KitBuilder.updateBanner(b: UpdateBanner) {
        val s = UpdateService.snapshot
        val urgent = b.kind == UpdateBannerKind.URGENT
        val tint = if (urgent) URGENT else 0
        val iconName = if (b.kind == UpdateBannerKind.RESTART) "restart" else if (b.kind == UpdateBannerKind.FAILED || b.kind == UpdateBannerKind.CANT_INSTALL || urgent) "warn" else if (b.kind == UpdateBannerKind.UPDATED) "spark" else "download"
        val dismiss: (() -> Unit)? = if (b.kind == UpdateBannerKind.UPDATED) ({ UpdateService.dismissUpdated() }) else null
        banner(b.title, b.text, icon(iconName), tint = tint, tint2 = if (urgent) Tokens.State.WARN else 0, onDismiss = dismiss) {
            val install = {
                if (s.canInstall) UpdateService.install() else go(UpdateScreen(this@DashboardScreen, UpdateScreen.OFFER))
            }
            if (b.kind == UpdateBannerKind.AVAILABLE || urgent) {
                button("What's new") { go(UpdateScreen(this@DashboardScreen, UpdateScreen.OFFER)) }
                button("Update now", variant = ButtonVariant.ACCENT) { install() }
            } else if (b.kind == UpdateBannerKind.DOWNLOADING) {
                button("Details") { go(UpdateScreen(this@DashboardScreen, UpdateScreen.PROGRESS)) }
            } else if (b.kind == UpdateBannerKind.RESTART) {
                button("Close game now", variant = ButtonVariant.ACCENT) { UpdateService.closeGame() }
            } else if (b.kind == UpdateBannerKind.FAILED) {
                button("Details") { go(UpdateScreen(this@DashboardScreen, UpdateScreen.PROGRESS)) }
                button("Try again", variant = ButtonVariant.ACCENT) { install() }
            } else if (b.kind == UpdateBannerKind.CANT_INSTALL) {
                button("Details") { go(UpdateScreen(this@DashboardScreen, UpdateScreen.OFFER)) }
            } else if (b.kind == UpdateBannerKind.UPDATED) {
                button("What's new") { go(UpdateScreen(this@DashboardScreen, UpdateScreen.WHATS_NEW)) }
            }
        }.label(b.title + ". " + b.text).enter(Enter(dy = 14f, scale = 0.98f, durationMs = 500, delayMs = 100))
    }

    // ------------------------------------------------------------------ tiles

    private fun KitBuilder.tiles(cols: Int): com.soulreturns.soulkit.ui.Node {
        val rows = if (cols == 3) listOf(Track.px(112), Track.px(112)) else if (cols == 2) List(3) { Track.px(112) } else listOf(Track.px(224), Track.px(224), Track.px(112), Track.px(112))
        val columns = if (cols == 3) listOf(Track.px(372), Track.fr(), Track.fr()) else Track.repeat(cols)
        return grid(columns, rows, gap = 10) {
            scope { featuresTile() }.span(rows = if (cols == 1) 1 else 2).enter(Enter.RISE)
            scope { contestsTile() }.span(rows = if (cols == 1) 1 else 2).enter(Enter.RISE)
            scope { friendsTile() }.enter(Enter.RISE)
            scope { messagesTile() }.enter(Enter.RISE)
        }
    }

    private data class FeaturesPart(val on: Int, val total: Int, val label: String?, val now: List<NowRow>, val pins: List<NowRow>, val onSkyblock: Boolean)

    private fun KitBuilder.featuresTile() {
        val f = snap.select { FeaturesPart(it.featuresOn, it.featuresTotal, it.nowLabel, it.now, it.pins, it.location != "Not on SkyBlock") }
        val sub = DashboardRules.featuresSub(f.on, f.total)
        tile(Tokens.Tint.BLUE, icon("sliders"), "Features & Settings", sub, onClick = { go(SoulConfigScreen(this@DashboardScreen)) }) {
            if (fresh) {
                caption("Start here").pad(0, 12, 0, 4)
                val steps = listOf(
                    Triple("Pick what you play", "Turns on the basics for it") { go(SoulConfigScreen(this@DashboardScreen)) },
                    Triple("Place your HUDs", "Drag them where you like") { HudEditor.open(this@DashboardScreen) },
                    Triple("Add a friend", "Race them in a contest") { ContestsScreen.open(ContestsNavState.FRIENDS, parent = this@DashboardScreen) },
                )
                for ((i, step) in steps.withIndex()) {
                    listRow(
                        step.first, step.second,
                        leading = { badge(i + 1, Tokens.Accent.BASE, solid = false) },
                        trailing = { icon(icon("right"), 12) },
                        onClick = step.third,
                    ).limits(minH = 34).label("Step ${i + 1}: ${step.first}. ${step.second}")
                }
            } else {
                val rows = if (f.now.isNotEmpty()) f.now else f.pins
                val caption = if (f.now.isNotEmpty()) f.label ?: "Right now" else if (f.pins.isNotEmpty()) "Pinned" else "Right now"
                caption(caption).pad(0, 12, 0, 4)
                if (rows.isEmpty()) {
                    val hint = if (f.onSkyblock) "Nothing here needs a switch. Features for where you play show up as you go." else "On SkyBlock, the features for where you are show here."
                    text(hint, NOTE, Tokens.Text.DIM, wrap = true).pad(2, 4, 2, 0)
                }
                for (r in rows) {
                    listRow(
                        r.name, icon = ic(r.icon),
                        trailing = { toggle(r.on, r.name) { v -> flip(r.cardId, v) }.enabled(r.blocked == null) },
                        onClick = { if (r.blocked == null) flip(r.cardId, !r.on) else go(SoulConfigScreen.forFeature(this@DashboardScreen, r.cardId)) },
                    ).label(r.name + if (r.blocked != null) ", needs ${r.blocked}" else if (r.on) ", on" else ", off").also { if (r.blocked != null) it.tooltip("Needs ${r.blocked}") }
                }
            }
            spacer()
            row(gap = 5) {
                // Narrow: smaller squares and no "All features" link (the tile itself opens Features & Settings).
                for (a in ConfigRegistry.activities) {
                    iconSquare(ic(a.icon), a.name, size = if (narrow) 24 else 28) { go(SoulConfigScreen(this@DashboardScreen, "a:${a.id}")) }.tooltip(a.name)
                }
                if (!narrow) {
                    spacer()
                    row(gap = 3) {
                        text("All features", Tokens.Type.DETAIL, Tokens.Accent.LABEL)
                        icon(icon("right"), 11, Tokens.Accent.LABEL)
                    }.onClick { go(SoulConfigScreen(this@DashboardScreen)) }.label("All features")
                }
            }.pad(0, 10, 0, 0)
        }.label("Features and Settings, $sub").grow().pad(16)
    }

    private fun flip(cardId: String, on: Boolean) {
        val card = ConfigRegistry.card(cardId) ?: return
        val master = card.master ?: return
        if (card.blockedBy() != null) return
        master.set(on)
        MenuState.touch(card.id)
        data.read()
    }

    private fun KitBuilder.contestsTile() {
        val c = snap.select { it.contests }
        val chip: (KitBuilder.() -> Unit)? = if (c.kind == TileKind.READY && c.live) {
            { chip("LIVE", Tokens.Tint.AMBER, dot = true) }
        } else if (c.kind == TileKind.EMPTY && c.invites > 0) {
            { chip(if (c.invites == 1) "1 INVITE" else "${c.invites} INVITES", Tokens.Tint.AMBER) }
        } else {
            null
        }
        val open = { ContestsScreen.open(if (c.id != null) ContestsNavState.CONTEST else ContestsNavState.HOME, c.id, this@DashboardScreen) }
        tile(Tokens.Tint.AMBER, icon("trophy"), "Contests", c.sub, chip = chip, onClick = open) {
            if (c.kind == TileKind.LOADING) {
                row(gap = 12) {
                    skeleton(30, 30)
                    column(gap = 6) {
                        skeleton(h = 9, fraction = 0.8f)
                        skeleton(h = 8, fraction = 0.6f)
                    }.grow()
                }.pad(0, 14, 0, 0)
                spacer()
                column(gap = 8) { repeat(3) { skeleton(h = 14, fraction = 1f - it * 0.15f) } }.pad(0, 6, 0, 0)
            } else if (c.kind == TileKind.AWAY) {
                away(c.message, "Contests", Tokens.Tint.AMBER)
            } else if (c.kind == TileKind.ERROR) {
                emptyState(icon("warn"), "Couldn't load contests", c.message, Tokens.Tint.AMBER, "Try again", icon("refresh")) { ContestsStore.refreshContests() }.grow()
            } else if (c.kind == TileKind.EMPTY) {
                emptyState(icon("trophy"), "No contest running.", CONTEST_PITCH, Tokens.Tint.AMBER, "New contest", icon("plus")) {
                    ContestsScreen.open(ContestsNavState.CREATE, parent = this@DashboardScreen)
                }.grow()
            } else {
                running(c)
            }
        }.label(contestLabel(c)).grow().pad(16)
    }

    private fun contestLabel(c: ContestView): String {
        if (c.kind != TileKind.READY) return "Contests, ${c.sub}"
        val place = if (c.place > 0) ContestsFormat.ord(c.place) else if (c.watching) "watching" else "not placed yet"
        return "Contests, ${c.sub}: $place, ${c.line1}, ${c.line2}"
    }

    private fun KitBuilder.running(c: ContestView) {
        val type = ContestsStore.contests.value?.active?.firstOrNull { it.id == c.id }?.type
        val descriptor = ContestsStore.types.value?.firstOrNull { it.id == type }
        val fmt: (Long) -> String = { v -> if (descriptor != null) ContestsFormat.metric(descriptor, v) else KitNumbers.compact(v) }
        row(gap = 12) {
            row(gap = 1, align = Align.START) {
                if (c.place > 0) {
                    countNumber(c.place.toLong(), Tokens.Type.DISPLAY, format = { it.toString() })
                    text(ContestsFormat.ord(c.place).removePrefix(c.place.toString()), SUP, Tokens.Tint.AMBER)
                } else if (c.watching) {
                    icon(icon("eye"), 30, Tokens.Tint.AMBER)
                } else {
                    text("–", Tokens.Type.DISPLAY)
                }
            }
            column(gap = 2) {
                text(c.line1, Tokens.Type.BODY, Tokens.Text.BODY).shrinks()
                text(c.line2, Tokens.Type.DETAIL).shrinks()
            }.shrinks()
        }.pad(0, 14, 0, 0)
        spacer()
        for ((i, r) in c.board.withIndex()) {
            rankRow(i, r.rank, if (r.you) you else profile(r.uuid, r.name), r.name, r.total, r.fraction, highlight = r.you, format = fmt).key("rank-${r.uuid}")
        }
        val ends = c.endsAt
        if (ends != null) {
            row(gap = 5) {
                icon(icon("clock"), 12)
                text("Ends in", Tokens.Type.DETAIL)
                countdown(ends, color = VALUE)
            }.pad(0, 8, 0, 0)
        }
    }

    private fun KitBuilder.friendsTile() {
        val f = snap.select { it.friends }
        val chip: (KitBuilder.() -> Unit)? = if (f.requests > 0) ({ chip(if (f.requests == 1) "1 REQUEST" else "${f.requests} REQUESTS", Tokens.Tint.GREEN) }) else null
        tile(
            Tokens.Tint.GREEN, icon("users"), "Friends", f.sub, subDot = if (f.online > 0) Tokens.Tint.GREEN else 0, chip = chip,
            onClick = { ContestsScreen.open(ContestsNavState.FRIENDS, parent = this@DashboardScreen) },
        ) {
            if (f.kind == TileKind.LOADING) {
                row(gap = 10) {
                    row(gap = -6) { repeat(3) { skeletonCircle(26) } }
                    column(gap = 6) {
                        skeleton(h = 9, fraction = 0.7f)
                        skeleton(h = 8, fraction = 0.5f)
                    }.grow()
                }.pad(0, 8, 0, 0)
            } else if (f.kind == TileKind.READY) {
                row(gap = 10) {
                    faceStack(f.faces.map { profile(it.uuid, it.name) }, 26, max = 4, presenceOf = { if (f.faces.getOrNull(it)?.online == true) Presence.ONLINE else null })
                    column {
                        text(f.headline, P11B, Tokens.Text.STRONG).shrinks()
                        if (f.line.isNotEmpty()) text(f.line, TINY, Tokens.Text.DIM, wrap = true, maxLines = 2)
                    }.grow().shrinks()
                }.pad(0, 8, 0, 0)
            } else if (f.kind == TileKind.ERROR) {
                note("Couldn't load your friends: ${f.message}")
            } else {
                note(f.message)
            }
        }.label("Friends, ${f.sub}" + (if (f.headline.isNotEmpty()) ", ${f.headline}" else "") + (if (f.requests > 0) ", ${f.requests} requests" else "")).grow()
    }

    private fun KitBuilder.messagesTile() {
        val m = snap.select { it.messages }
        val chip: (KitBuilder.() -> Unit)? = if (m.unread > 0) ({ badge(m.unread, Tokens.Tint.VIOLET) }) else null
        val open = {
            if (m.state == MessagesView.OFF) {
                go(SoulConfigScreen.forFeature(this@DashboardScreen, "messages"))
            } else if (m.state == MessagesView.LOCKED) {
                MessagesScreen.openUnlock(this@DashboardScreen)
            } else {
                MessagesScreen.open(m.name.ifEmpty { null }, this@DashboardScreen)
            }
        }
        tile(Tokens.Tint.VIOLET, icon("chat"), "Messages", m.sub, chip = chip, onClick = open) {
            if (m.kind == TileKind.LOADING) {
                row(gap = 9) {
                    skeleton(22, 22)
                    column(gap = 6) {
                        skeleton(h = 9, fraction = 0.5f)
                        skeleton(h = 8, fraction = 0.8f)
                    }.grow()
                }.pad(0, 8, 0, 0)
            } else if (m.kind == TileKind.READY) {
                row(gap = 9) {
                    face(profile(m.uuid, m.name), 22)
                    column {
                        text(m.name, P11B, Tokens.Text.STRONG).shrinks()
                        text(m.preview, TINY, if (m.unread > 0) UNREAD else Tokens.Text.DIM).shrinks()
                    }.grow().shrinks()
                    if (m.ago.isNotEmpty()) text(m.ago, TINY, Tokens.Text.FAINT)
                }.fixedHeight(34).pad(0, 8, 0, 0)
            } else if (m.state == MessagesView.OFF) {
                note("The Messages window is off. Turn it on to read Soul and Hypixel messages here.")
            } else if (m.state == MessagesView.LOCKED) {
                note("Locked with your PIN. Enter it once on this computer to read them here.")
            } else {
                note(m.message)
            }
        }.label("Messages, ${m.sub}" + (if (m.kind == TileKind.READY) ", newest from ${m.name}: ${m.preview}" else ", ${m.message}")).grow()
    }

    /** A tile's note (`.note`): a dim paragraph under the header. */
    private fun KitBuilder.note(text: String) {
        text(text, NOTE, Tokens.Text.DIM, wrap = true).pad(0, 10, 0, 0)
    }

    /** The mock's `away()`: Soul is unreachable (with the dashboard's own retry counting down), or not connected here. */
    private fun KitBuilder.away(message: String, what: String, tint: Int) {
        if (message.isNotEmpty()) {
            emptyState(icon("offline"), "Not connected here", message, tint).grow()
            return
        }
        scope {
            val retry = snap.select { it.retryIn }
            emptyState(icon("offline"), "Can't reach Soul", "$what come back by themselves. Retrying in $retry s.", tint).grow()
        }.grow()
    }

    // ------------------------------------------------------------------ tools

    private fun KitBuilder.tools(cols: Int) {
        val lines = snap.select { it.tools }
        val ids = DashboardSearch.TOOL_IDS
        // Wide: two rows, the rest behind "More tools", so the window fits a 1708x960 screen at UI scale 1.5 with the
        // update banner. Narrower layouts scroll anyway and list every tool.
        val shown = if (cols == 4 && ids.size > 2 * cols) ids.take(2 * cols - 1) else ids
        grid(Track.repeat(cols), gap = 10) {
            for (id in shown) {
                val d = DashboardSearch.destination(id)
                val line = toolLine(id, lines)
                tile(Tokens.Tint.BLUE, ic(d.icon), d.title, line, compact = true, onClick = { openDestination(id) })
                    .label("${d.title}, $line").enter(Enter.RISE)
            }
            if (shown.size < ids.size) {
                val rest = ids.drop(shown.size).map(DashboardSearch::destination)
                val names = rest.joinToString(", ") { it.title }
                var more: Node? = null
                more = tile(Tokens.Tint.BLUE, icon("grid"), "More tools", names, compact = true, onClick = {
                    more?.let { anchor -> tree.openMenu(anchor, "tools") { for (d in rest) item(d.title, ic(d.icon)) { openDestination(d.id) } } }
                }).label("More tools: $names").enter(Enter.RISE)
            }
        }
    }

    private fun toolLine(id: String, t: ToolLines): String = when (id) {
        "hud" -> "Drag your HUDs into place"
        "buttons" -> if (t.buttons > 0) DashboardRules.plural(t.buttons, "button") + " set up" else "Shortcuts beside your inventory"
        "keys" -> if (t.keys > 0) DashboardRules.plural(t.keys, "command") + " on keys" else "Run any command with a key"
        "wardrobe" -> "Capes, badges, name effects"
        "sp" -> "Look up any player"
        "scoreboard" -> "Your own sidebar"
        "sounds" -> "Browse and play every sound"
        "replacer" -> "Swap any game sound"
        "search" -> "Find any item you own"
        "map" -> "Dungeon map look and settings"
        "dragons" -> "Dragon loot and profit"
        "chat" -> "Tabs, timestamps, hiders"
        else -> ""
    }

    /** Opens what [id] ([DashboardSearch.DESTINATIONS]) names, with this dashboard as the way back. */
    private fun openDestination(id: String) {
        val me: Screen = this
        when (id) {
            "features" -> go(SoulConfigScreen(me))
            "contests" -> ContestsScreen.open(ContestsNavState.HOME, parent = me)
            "friends" -> ContestsScreen.open(ContestsNavState.FRIENDS, parent = me)
            "messages" -> if (cfg.messages.window) MessagesScreen.open(null, me) else go(SoulConfigScreen.forFeature(me, "messages"))
            "hud" -> HudEditor.open(me)
            "buttons" -> InventoryButtonsScreen.open(me)
            "keys" -> CommandKeybindScreen.open(me)
            "wardrobe" -> WardrobeScreen.open(me)
            "sp" -> lookupPrompt()
            "scoreboard" -> ScoreboardSetupScreen.open(me)
            "sounds" -> SoundLibraryScreen.open(me)
            "replacer" -> SoundReplacerScreen.open(me)
            "search" -> SearchEverywhere.open(me)
            "map" -> go(DungeonMapConfigScreen(me))
            "dragons" -> DragonSessionScreen.open(me)
            "chat" -> go(ChatSettingsScreen.create(me))
            "news" -> openNews()
            "update" -> {
                UpdateService.checkNow()
                go(UpdateScreen(me, UpdateScreen.AUTO))
            }
            "reload" -> command("soul reload")
            "dev" -> command("soul dev")
            "devbackend" -> command("soul dev backend")
        }
    }

    /** Runs a Soul chat command as typed (Fabric handles client commands before anything goes to the server). */
    private fun command(cmd: String) {
        onClose()
        Minecraft.getInstance().player?.connection?.sendCommand(cmd)
    }

    /** The Profile Viewer tile: whose profile (the own name by default). */
    private fun lookupPrompt() {
        val who = state("")
        tree.dialog(
            "Look up a player", "Their SkyBlock profile in the Profile Viewer. Leave it empty for your own.", icon("user"),
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction("Look up", DialogRole.PRIMARY, enabled = { DashboardSearch.lookupName(who.value.ifBlank { name }) != null }) {
                    ProfileViewerScreen.lookup(who.peek().trim(), this)
                    true
                },
            ),
        ) {
            textField(who, name, icon("user")).label("Player name")
        }
    }

    // ------------------------------------------------------------------ what's new

    private fun openNews() {
        val version = Releases.shownVersion(Soul.modVersion)
        tree.dialog(
            "New in Soul $version", null, icon("spark"), width = 420, key = "news",
            actions = listOf(DialogAction("Close", DialogRole.CANCEL)),
        ) {
            val lines = snap.select { it.news }
            if (lines.isEmpty()) text("No notes for this version.", Tokens.Type.BODY, Tokens.Text.DIM)
            for (n in lines) {
                listRow(
                    if (n.lead.isEmpty()) n.rest else n.lead,
                    if (n.lead.isEmpty()) null else n.rest.removePrefix(": ").replaceFirstChar { it.uppercaseChar() },
                    icon = icon(if (n.fresh) "spark" else "check"),
                    trailing = { if (n.fresh) chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT) },
                    onClick = {
                        tree.close("news")
                        MenuState.markSeen(n.target)
                        go(SoulConfigScreen(this@DashboardScreen, n.target))
                    },
                ).label((if (n.fresh) "New: " else "") + n.lead + n.rest)
            }
        }
    }

    // ------------------------------------------------------------------ footer

    private fun KitBuilder.footer(cols: Int) {
        gap(h = 12)
        row(gap = 12) {
            scope {
                val news = snap.select { it.news }
                if (news.isNotEmpty()) {
                    row(gap = 12) {
                        chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT)
                        ticker(news.map { TickerLine(it.lead, it.rest) }) { openNews() }
                            .label("What's new: " + news.joinToString(". ") { it.lead + it.rest }).grow()
                    }
                }
            }.grow()
            scope {
                val link = snap.select { it.link }
                val retry = snap.select { it.retryIn }
                if (link == Link.OFFLINE) {
                    box(SoulPanel.PILL, alpha(Tokens.State.WARN, 0.15f), gap = 5) {
                        icon(icon("offline"), 11, Tokens.State.WARN)
                        text("Offline · retrying in $retry s", STATUS, Tokens.State.WARN)
                    }.padHV(7, 0).fixedHeight(18)
                } else if (link == Link.LIVE) {
                    chip("Connected", Tokens.State.OK, dot = true, style = ChipStyle.PLAIN)
                } else if (link == Link.STALE) {
                    chip("Reconnecting", Tokens.State.WARN, dot = true, style = ChipStyle.PLAIN)
                } else if (link == Link.CONNECTING) {
                    chip("Connecting", Tokens.Text.DIM, style = ChipStyle.PLAIN)
                } else {
                    chip("Connects on Hypixel", Tokens.Text.DIM, style = ChipStyle.PLAIN)
                }
            }
            if (cols > 1) text("Soul ${Soul.modVersion}", Tokens.Type.DETAIL)
            keyHint("Esc", action = "close")
        }.fixedHeight(28).enter(Enter.FADE)
    }

    // ------------------------------------------------------------------ palette

    private fun openSearch() {
        val index = MenuSearch.index(ConfigRegistry.cards, ConfigRegistry.visibleSettingsTabs(), ConfigRegistry.optionSynonyms)
        val rightNow = RightNow.cards(ConfigRegistry.cards, RightNow.live(back))
        val entries = IdentityHashMap<PaletteItem, SearchEntry>()
        val order = IdentityHashMap<PaletteItem, Int>()
        tree.openPalette(
            "Search features, settings, players…",
            ranker = PaletteRanker { _, item -> order[item] ?: -1 },
            keepOpen = { entries[it]?.kind == SearchEntry.FLIP },
        ) { q ->
            val rows = DashboardSearch.entries(q, index, rightNow, DevAccess.unlocked, { it.master?.get() == true }, ConfigRegistry::pathOf)
            entries.clear()
            order.clear()
            rows.mapIndexed { i, e ->
                PaletteItem(e.title, e.group, e.sub, ic(e.icon)) { run(e) }.also {
                    entries[it] = e
                    order[it] = rows.size - i
                }
            }
        }
    }

    private fun run(e: SearchEntry) {
        val card = e.card
        if (e.kind == SearchEntry.FLIP && card != null) {
            if (card.blockedBy() == null) flip(card.id, card.master?.get() != true) else go(SoulConfigScreen.forFeature(this, card.id))
        } else if (e.kind == SearchEntry.JUMP) {
            val item = e.item ?: return
            go(SoulConfigScreen.forSearch(this, item))
        } else if (e.kind == SearchEntry.LOOKUP) {
            ProfileViewerScreen.lookup(e.player ?: return, this)
        } else {
            openDestination(e.destination?.id ?: return)
        }
    }
}
