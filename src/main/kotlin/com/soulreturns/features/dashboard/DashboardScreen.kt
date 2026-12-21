package com.soulreturns.features.dashboard

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.Soul
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.config.gui.SoulConfigScreen
import com.soulreturns.config.gui.menu.MenuRules
import com.soulreturns.config.gui.menu.MenuState
import com.soulreturns.config.gui.menu.Releases
import com.soulreturns.features.profileviewer.gui.ProfileFigure
import com.soulreturns.features.profileviewer.gui.ProfileViewerScreen
import com.soulreturns.features.updater.UpdateScreen
import com.soulreturns.platform.updater.UpdateService
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import com.soulreturns.util.SoulLogger
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.component.ResolvableProfile
import java.time.LocalTime
import java.util.Locale

/** A single desktop canvas. Child screens return to the same tree, including the open More tools dialog. */
class DashboardScreen private constructor(private val back: Screen?) : KitScreen(Component.literal("Soul")) {
    companion object {
        fun screen(back: Screen?): Screen = DashboardScreen(back)

        fun open() {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(DashboardScreen(null)) }
        }

        private const val WIDTH = 1060
        private const val HEIGHT = 552
        private val LOG = SoulLogger("Soul/Dashboard")
    }

    override val minLayoutWidth get() = WIDTH + 32
    override val minLayoutHeight get() = HEIGHT + 32
    private val data = DashboardData(back)
    internal val snapshot get() = data.snap
    internal fun previewed(chat: ChatRow) = data.previewed(chat)
    private val fresh = DashboardRules.fresh(cfg.menu.onboardingDone, cfg.menu.dashboardUsed)
    private val name = Minecraft.getInstance().gameProfile.name()
    private val you = profileOf(Minecraft.getInstance().gameProfile)
    private val profiles = HashMap<String, ResolvableProfile>()
    private var lastFrameLog = 0L

    override fun init() {
        super.init()
        data.read()
        if (!cfg.menu.dashboardUsed) MenuState.set { copy(dashboardUsed = true) }
    }

    override fun beforeFrame() = data.beforeFrame()

    override fun tick() {
        data.tick()
        if (!cfg.dev.debugMode) return
        val now = System.currentTimeMillis()
        if (now - lastFrameLog < 5000 || stats.windowFrames < 60) return
        lastFrameLog = now
        LOG.info(
            String.format(
                Locale.ROOT, "frame avg %.3f ms (max %.3f) · %.0f B/frame avg · %d of %d frames allocation-free",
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
        if (back != null) go(back) else super.onClose()
    }

    private fun go(screen: Screen) {
        minecraft?.setScreenAndShow(screen)
    }

    private fun profile(uuid: String?, name: String): ResolvableProfile =
        if (uuid == null) profiles.getOrPut("n:$name") { ResolvableProfile.createUnresolved(name) }
        else profiles.getOrPut(uuid) { ProfileFigure.profile(uuid) }

    override fun KitBuilder.build() {
        center {
            surface(gap = 10) {
                top()
                column(gap = 12) {
                    row(gap = 14, align = Align.STRETCH) {
                        scope { featuresTile(snapshot.select { it.features }) }.fixedWidth(328).enter(Enter.RISE)
                        column(gap = 10) {
                            scope { friendsTile(this@DashboardScreen, snapshot.select { it.friends }, ::profile) }.fixedHeight(132)
                            row(gap = 12, align = Align.STRETCH) {
                                scope { messagesTile(this@DashboardScreen, snapshot.select { it.messages }, ::profile) }.grow()
                                scope { wardrobeTile(this@DashboardScreen, snapshot.select { it.wardrobe }, snapshot.select { it.link }) }.fixedWidth(282)
                            }.grow()
                        }.grow().enter(Enter.RISE)
                    }.grow()
                    grid(Track.repeat(6), gap = 8) {
                        for (tool in DashboardSearch.DOCK) {
                            button(tool.title, SoulSearch.ic(tool.icon)) { openDestination(tool.id) }.key(tool.id).fixedHeight(38)
                        }
                    }
                }.grow()
                separator()
                footer()
            }.sized(WIDTH, HEIGHT).pad(18, 16, 18, 10).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.top() {
        row(gap = 12) {
            scope {
                val link = snapshot.select { it.link }
                face(you, 38, presence = if (link == Link.LIVE) Presence.ONLINE else if (link == Link.OFFLINE) Presence.AWAY else null).label(name)
            }
            column {
                val hello = if (fresh) "Welcome to Soul" else DashboardRules.greeting(LocalTime.now().hour)
                text("$hello, $name", Tokens.Type.HEADING, Tokens.Text.STRONG)
                scope {
                    text(if (fresh) "Start with what you play." else snapshot.select { it.location }, Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                }
            }.grow()
            box(Tokens.Radius.ICON_BOX, Tokens.Surface.CONTROL, hoverFill = Tokens.Surface.ROW_HOVER, hoverRing = Tokens.Border.CONTROL, gap = 10) {
                icon(icon("search"), 15)
                text("Search features, settings, players…", Tokens.Type.LABEL, Tokens.Text.SECONDARY).grow()
                kbd("Ctrl K")
            }.sized(316, 34).padHV(11, 0).label("Search features, settings, players (Ctrl K)").onClick { openSearch() }
            iconButton(icon("close"), "Close", spin = true) { onClose() }
        }.fixedHeight(42)
    }

    private fun KitBuilder.featuresTile(view: FeaturesView) {
        tile(Tokens.Tint.BLUE, icon("sliders"), "Features & Settings", view.sub, arrow = false, chip = {
            button("All features", variant = ButtonVariant.ACCENT) { openDestination("features") }
        }) {
            column(gap = 4) {
                caption(if (fresh) "Start here" else view.caption, Tokens.Text.SECONDARY)
                if (fresh) {
                    step(1, "Pick what you play", "features")
                    step(2, "Place your HUDs", "hud")
                    step(3, "Set up your shortcuts", "keys")
                } else if (view.rows.isEmpty()) {
                    text("Features for where you play appear here. Pin favorites in settings to keep them handy.", Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true).pad(2, 6, 2, 0)
                } else for (r in view.rows) {
                    listRow(
                        r.name, icon = SoulSearch.ic(r.icon),
                        trailing = { toggle(r.on, r.name) { value -> flip(r.cardId, value) }.enabled(r.blocked == null) },
                        onClick = {
                            if (r.blocked == null) flip(r.cardId, !r.on)
                            else go(SoulConfigScreen.forFeature(this@DashboardScreen, r.cardId))
                        },
                    ).key(r.cardId).fixedHeight(32)
                        .label(r.name + if (r.blocked != null) ", needs ${r.blocked}" else if (r.on) ", on" else ", off")
                        .also { if (r.blocked != null) it.tooltip("Needs ${r.blocked}") }
                }
            }.fixedHeight(122)
            separator()
            column(gap = 6) {
                caption("Activities", Tokens.Text.SECONDARY)
                grid(Track.repeat(2), gap = 4) {
                    for (activity in ConfigRegistry.activities) {
                        listRow(activity.name, icon = SoulSearch.ic(activity.icon), onClick = {
                            go(SoulConfigScreen(this@DashboardScreen, "a:${activity.id}"))
                        }).padHV(4, 0).fixedHeight(28)
                    }
                }
            }
        }.grow().pad(16).also { it.justify = Justify.SPACE_BETWEEN }
    }

    private fun KitBuilder.step(number: Int, title: String, destination: String) {
        listRow(title, leading = { badge(number, solid = false) }, onClick = { openDestination(destination) })
            .fixedHeight(32).label("Step $number: $title")
    }

    private fun flip(cardId: String, on: Boolean) {
        val card = ConfigRegistry.card(cardId) ?: return
        val master = card.master ?: return
        if (card.blockedBy() != null) return
        master.set(on)
        MenuState.touch(card.id)
        data.read()
    }

    private fun KitBuilder.footer() {
        row(gap = 10) {
            button("What's new", icon("spark"), ButtonVariant.GHOST) { openNews() }
            scope {
                val update = snapshot.select { it.update }
                if (update != null) updateActions(update) else {
                    val offline = snapshot.select { it.link == Link.OFFLINE }
                    text(if (offline) "Features and tools still work offline." else "Soul ${Soul.modVersion}", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                }
            }.grow()
            scope {
                when (snapshot.select { it.link }) {
                    Link.LIVE -> chip("Connected", Tokens.State.OK, dot = true, style = ChipStyle.PLAIN)
                    Link.OFFLINE -> {
                        val retry = snapshot.select { it.retryIn }
                        chip(if (retry > 0) "Offline · retrying in $retry s" else "Offline", Tokens.State.WARN, style = ChipStyle.PLAIN)
                    }
                    Link.STALE -> chip("Reconnecting", Tokens.State.WARN, style = ChipStyle.PLAIN)
                    Link.CONNECTING -> chip("Connecting", Tokens.Text.SECONDARY, style = ChipStyle.PLAIN)
                    else -> chip("Connects on Hypixel", Tokens.Text.SECONDARY, style = ChipStyle.PLAIN)
                }
            }
            keyHint("Esc", action = "Close")
        }.fixedHeight(30)
    }

    private fun KitBuilder.updateActions(b: UpdateBanner) {
        val urgent = b.kind == UpdateBannerKind.URGENT
        row(gap = 10) {
            if (urgent) icon(icon("warn"), 15, Tokens.State.DANGER)
            text(b.title, Tokens.Type.LABEL, if (urgent) Tokens.State.DANGER else Tokens.Accent.LIGHT).shrinks().tooltip(b.text)
            if (b.kind == UpdateBannerKind.DOWNLOADING) progressBar(b.progress, showValue = true).fixedWidth(112)
            if (b.kind == UpdateBannerKind.RESTART) {
                button("Close game…") {
                    tree.confirm("Close Minecraft?", "Soul is ready to update when you restart Minecraft.",
                        confirm = "Close game now", danger = true, icon = icon("restart")) { UpdateService.closeGame() }
                }.key("restart")
            } else {
                val mode = when (b.kind) {
                    UpdateBannerKind.DOWNLOADING, UpdateBannerKind.FAILED -> UpdateScreen.PROGRESS
                    UpdateBannerKind.UPDATED -> UpdateScreen.WHATS_NEW
                    else -> UpdateScreen.OFFER
                }
                button("Details") { go(UpdateScreen(this@DashboardScreen, mode)) }.key("update-details")
                if (b.kind == UpdateBannerKind.AVAILABLE || b.kind == UpdateBannerKind.FAILED || urgent) {
                    button(if (b.kind == UpdateBannerKind.FAILED) "Try again" else "Update now", variant = ButtonVariant.ACCENT) {
                        if (UpdateService.snapshot.canInstall) UpdateService.install() else go(UpdateScreen(this@DashboardScreen, UpdateScreen.OFFER))
                    }.key("update-install")
                } else if (b.kind == UpdateBannerKind.UPDATED) {
                    iconButton(icon("close"), "Dismiss update notice") { UpdateService.dismissUpdated() }
                }
            }
        }.label("${b.title}. ${b.text}")
    }

    private fun openDestination(id: String) {
        if (id == "features") go(SoulConfigScreen(this))
        else if (id == "news") openNews()
        else SoulSearch.openDestination(id, this, tree)
    }

    private fun openNews() {
        val version = Releases.shownVersion(Soul.modVersion)
        tree.dialog("New in Soul $version", icon = icon("spark"), width = 432, key = "news",
            actions = listOf(DialogAction("Close", DialogRole.CANCEL))) {
            val notes = Releases.of(version)
            if (notes.isEmpty()) text("No notes for this version.", Tokens.Type.BODY, Tokens.Text.SECONDARY)
            for (note in notes) {
                val (lead, rest) = DashboardRules.noteParts(note.text)
                val target = MenuRules.noteTarget(cfg.menu, version, note)
                val unread = MenuRules.isNoteNew(cfg.menu, version, note)
                listRow(
                    lead.ifEmpty { rest }, if (lead.isEmpty()) null else rest.removePrefix(": ").replaceFirstChar { it.uppercaseChar() },
                    icon = icon(if (unread) "spark" else "check"), wrap = true,
                    trailing = { if (unread) chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT) },
                    onClick = {
                        tree.close("news")
                        MenuState.markSeen(target)
                        go(SoulConfigScreen(this@DashboardScreen, target))
                    },
                ).label((if (unread) "New: " else "") + note.text)
            }
        }
    }

    private fun openSearch() {
        SoulSearch.open(tree, back, ::run)
    }

    private fun run(e: SearchEntry) {
        val card = e.card
        if (e.kind == SearchEntry.FEATURE && card != null) go(SoulConfigScreen.forFeature(this, card.id))
        else if (e.kind == SearchEntry.JUMP) go(SoulConfigScreen.forSearch(this, e.item ?: return))
        else if (e.kind == SearchEntry.LOOKUP) ProfileViewerScreen.lookup(e.player ?: return, this)
        else openDestination(e.destination?.id ?: return)
    }
}
