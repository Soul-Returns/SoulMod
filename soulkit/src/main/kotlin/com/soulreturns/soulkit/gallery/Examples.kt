package com.soulreturns.soulkit.gallery

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.Flex
import com.soulreturns.soulkit.ui.GlowIcon
import com.soulreturns.soulkit.ui.Insets
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitNumbers
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.Presence
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.Wrap
import com.soulreturns.soulkit.ui.banner
import com.soulreturns.soulkit.ui.countNumber
import com.soulreturns.soulkit.ui.countdown
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.faceStack
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.keyHint
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.profileOf
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.span
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tooltip
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.component.ResolvableProfile

// The literal content of mocks/dashboard (design a).

/** A tool tile: id, icon, title, its line, its command and the line it shows on a first start (null: the same). */
private class Tool(val id: String, val icon: String, val title: String, val line: String, val cmd: String, val firstLine: String? = null)

private val TOOLS = listOf(
    Tool("hud", "layout", "Edit HUD", "Drag your HUDs into place", "/soul gui"),
    Tool("buttons", "grid", "Inventory Buttons", "12 buttons set up", "/soul buttons", "Shortcuts beside your inventory"),
    Tool("keys", "keys", "Keybinds", "7 commands on keys", "/soul keybinds", "Run any command with a key"),
    Tool("wardrobe", "cape", "Wardrobe", "Cape, badge, name effect", "/soul cosmetics", "Capes, badges, name effects"),
    Tool("sp", "user", "Profile Viewer", "Look up any player", "/sp"),
    Tool("scoreboard", "list", "Scoreboard", "Your own sidebar", "/soul scoreboard"),
    Tool("sounds", "sound", "Sounds", "Library and replacer", "/soul sounds"),
    Tool("search", "chest", "Search everywhere", "Find any item you own", "/soul search"),
)

/** Where a click on the dashboard leads: the stub of that screen (the mock's `.stub`). */
private class Dest(val id: String, val icon: String, val title: String, val tint: Int, val cmd: String?)

private val DESTS: List<Dest> = listOf(
    Dest("features", "sliders", "Features & Settings", Tokens.Tint.BLUE, "/soul config"),
    Dest("contests", "trophy", "Contests", Tokens.Tint.AMBER, "/soul contests"),
    Dest("friends", "users", "Friends", Tokens.Tint.GREEN, "/soul friends"),
    Dest("messages", "chat", "Messages", Tokens.Tint.VIOLET, "/soul messages"),
) + TOOLS.map { Dest(it.id, it.icon, it.title, Tokens.Tint.BLUE, it.cmd) } + listOf(
    Dest("news", "spark", "What's new", Tokens.Tint.BLUE, null),
    Dest("update", "download", "Update", Tokens.Tint.BLUE, null),
)

private val ACTS = listOf("skull" to "Dungeons", "pick" to "Mining", "leaf" to "Foraging", "fish" to "Fishing", "sword" to "Combat", "chest" to "Inventory & Items", "sun" to "Everyday")
private val NOW = listOf("pick" to "Nucleus run tracker", "pin" to "Metal Detector solver", "list" to "Commissions HUD")
private val STEPS = listOf("Pick what you play" to "Turns on the basics for it", "Place your HUDs" to "Drag them where you like", "Add a friend" to "Race them in a contest")
private val NEWS = listOf("Ghost Vision" to ": see the invisible ghosts in The Mist as a glowing model", "Dark Mist" to ": the bright floor of The Mist turns black")
private const val VERSION = "0.3.6-beta.1"
private const val RETRY_S = 12

/** Kibo_, Lumiya, Tarnished online, then the two offline friends the "+2" counts (looked up by name). */
private val FRIENDS: List<ResolvableProfile> by lazy { listOf("Kibo_", "Lumiya", "Tarnished", "Mirabel", "Odo").map { ResolvableProfile.createUnresolved(it) } }

private val P11 = TypeStyle(11f, 400, 0f, false, 14f)
private val P11B = TypeStyle(11.5f, 600, 0f, false, 14f)
private val BOLD11 = TypeStyle(11f, 600, 0f, false, 14f)
private val SUP = TypeStyle(14f, 600, 0f, false, 18f)
private val TINY = TypeStyle(10f, 400, 0f, false, 12.5f)
private val NOTE = TypeStyle(11f, 400, 0f, false, 15.5f)
private val STATUS = TypeStyle(10f, 600, 0f, false, 12f)
private const val FR_TEXT = Tokens.Text.BODY
private const val ACT_ICON = 0xFF9AA0AB.toInt()
private const val TOOLS_CAPTION = 0xFF666A73.toInt()
private const val UNREAD = 0xFFC9CCD3.toInt()
private const val VALUE = 0xFFDDDDDD.toInt()
private const val RANK = 0xFF8A8D95.toInt()

/** The Bento window's natural width (`.win` 1000 px); narrower, it reflows into two columns. */
private const val WIDE = 1000

/** Space a gallery page column loses to the window's padding, the rail, the gap and the scroll's padding. */
private const val PAGE_CHROME = 260

/** The narrowest page column the reflowed window fits without squeezing its tiles. */
private const val INLINE_MIN = 760

/** The four scenes of the dashboard mock. */
internal enum class BentoScene { HOME, FIRST, UPDATE, OFFLINE }

/** The Bento dashboard's examples (one per mock scene). */
internal val BENTO_EXAMPLES: List<Example> = listOf(
    Example("bento", "Dashboard", "Everyday: contests, friends, messages", "home", Tokens.Tint.BLUE) { back -> BentoExample(back, BentoScene.HOME) },
    Example("bento-first", "Dashboard · first start", "A fresh player: empty states", "spark", Tokens.Tint.GREEN) { back -> BentoExample(back, BentoScene.FIRST) },
    Example("bento-update", "Dashboard · update ready", "The update banner over the tiles", "download", Tokens.Tint.VIOLET) { back -> BentoExample(back, BentoScene.UPDATE) },
    Example("bento-offline", "Dashboard · offline", "Soul unreachable: away states", "offline", Tokens.Tint.AMBER) { back -> BentoExample(back, BentoScene.OFFLINE) },
)

/** What one dashboard shows and remembers: its scene, the opened stub, the switches, the retry countdown. */
internal class BentoModel(val scene: BentoScene) {
    /** The id of the opened destination ([DESTS]), or null for home. */
    val open: KitState<String?> = state(null)
    val toggles: List<KitState<Boolean>> = listOf(state(true), state(true), state(false))

    /** Seconds until the next reconnect attempt (offline scene), 12 down to 1. */
    val retry: KitState<Int> = state(RETRY_S)
    val contestEnd: Long = System.currentTimeMillis() + (2 * 3600 + 14 * 60 + 7) * 1000L
    private val t0 = System.currentTimeMillis()
    val you: ResolvableProfile by lazy { profileOf(Minecraft.getInstance().gameProfile) }
    val name: String by lazy { Minecraft.getInstance().gameProfile.name() }

    val fresh: Boolean get() = scene == BentoScene.FIRST
    val off: Boolean get() = scene == BentoScene.OFFLINE
    val quiet: Boolean get() = fresh || off

    fun go(id: String?) {
        open.value = id
    }

    /** Counts the retry down once a second (the mock's `data-rt`); the write rebuilds the window then. */
    fun tick() {
        if (!off) return
        retry.value = RETRY_S - ((System.currentTimeMillis() - t0) / 1000L % RETRY_S).toInt()
    }
}

/** What the dashboard's host does: its tree (for the palette), closing, and opening a gallery page or an example. */
internal class BentoNav(val tree: KitTree, val close: () -> Unit, val openPage: (Page) -> Unit, val openExample: (Example) -> Unit)

private val INLINE: BentoModel by lazy { BentoModel(BentoScene.HOME) }

/** The Examples page: a tile per example (opening it at full size), then the dashboard inline when the column has room. */
internal fun KitBuilder.examples(g: Gallery) {
    val col = minOf(1180, (g.tree.width * 0.94f).toInt()) - PAGE_CHROME
    section("Full screens composed from SoulKit components") {
        grid(Track.repeat(if (col >= 700) 3 else 2), gap = 10) {
            for (ex in EXAMPLES) {
                tile(ex.tint, icon(ex.icon), ex.title, ex.sub, onClick = { Minecraft.getInstance().setScreenAndShow(ex.open(g)) }).key("ex-" + ex.id)
            }
        }
        text("/soulkit <id> opens one directly: " + EXAMPLES.joinToString(", ") { it.id } + ". Esc returns here.", Tokens.Type.DETAIL, wrap = true)
    }
    section("The dashboard inline") {
        if (col >= INLINE_MIN) {
            val nav = BentoNav(
                g.tree,
                close = { g.onClose() },
                openPage = { p ->
                    val i = PAGES.indexOf(p)
                    if (i >= 0 && g.page.peek() != i) {
                        g.page.value = i
                        g.tree.replayEntrance()
                    }
                },
                openExample = { ex -> Minecraft.getInstance().setScreenAndShow(ex.open(g)) },
            )
            bento(INLINE, nav, col)
        } else {
            text("The window needs a column of about $INLINE_MIN px; at this UI scale open it at full size above (it scrolls there).", Tokens.Type.BODY, wrap = true)
        }
    }
}

/**
 * The Bento window (`.win.a`) of the dashboard mock in [model]'s scene, [width] px wide at most: the mock's layout from
 * 1000 px, two columns of tiles below that.
 */
internal fun KitBuilder.bento(model: BentoModel, nav: BentoNav, width: Int) {
    val wide = width >= WIDE
    val winW = if (wide) WIDE else width
    val opened = model.open.value
    val dest = DESTS.firstOrNull { it.id == opened }
    surface(SurfaceStyle.WINDOW) {
        top(model, nav, wide)
        if (dest != null) stub(model, dest) else view(model, wide, winW - 44)
        footer(model)
    }.pad(22, 22, 22, 14).fixedWidth(winW).enter(Enter.WINDOW)
}

/** Opens the search palette over [nav]'s tree: the dashboard's destinations, the examples and the gallery's pages. */
private fun openSearch(model: BentoModel, nav: BentoNav) {
    val items = ArrayList<PaletteItem>()
    // The "Right now" switches: Enter flips one, as a feature search would.
    for ((i, item) in NOW.withIndex()) {
        val on = model.toggles[i]
        items.add(PaletteItem(item.second, "Features", (if (on.peek()) "On" else "Off") + " · Crystal Hollows", icon(item.first)) { on.value = !on.peek() })
    }
    for (d in DESTS) {
        if (d.id == "update") continue
        items.add(PaletteItem(d.title, "Jump to", d.cmd, icon(d.icon)) { model.go(d.id) })
    }
    for (ex in EXAMPLES) items.add(PaletteItem(ex.title, "Examples", ex.sub, icon(ex.icon), keywords = ex.id) { nav.openExample(ex) })
    for (p in PAGES) items.add(PaletteItem(p.title, "Gallery", p.group, icon(p.icon), keywords = p.id) { nav.openPage(p) })
    nav.tree.openPalette(items, "Search features, pages, examples…")
}

/** The top row (`.top`): greeting, search pill, close. */
private fun KitBuilder.top(model: BentoModel, nav: BentoNav, wide: Boolean) {
    row(gap = 10) {
        row(gap = 12) {
            face(model.you, 40, presence = if (model.off) Presence.AWAY else Presence.ONLINE)
            column(gap = 2) {
                rich(listOf(Run(if (model.fresh) "Welcome to Soul, " else "Good evening, "), Run(model.name, Tokens.Text.STRONG, bold = true)), Tokens.Type.HEADING, wrap = false)
                if (model.fresh) {
                    text("Everything Soul can do starts here. Begin with what you play.", P11, Tokens.Text.DIM, wrap = true, maxLines = 2)
                } else if (model.off) {
                    text("Features and tools work as usual. Friends, contests and messages wait for the connection.", P11, Tokens.Text.DIM, wrap = true, maxLines = 2)
                } else {
                    row(gap = 5) {
                        icon(icon("pin"), 12)
                        text("Crystal Hollows · Jungle", P11, Tokens.Text.DIM).shrinks()
                    }
                }
            }.grow().shrinks()
        }.grow().shrinks().enter(Enter.SLIDE)
        box(
            Tokens.Radius.ICON_BOX, Tokens.Surface.ROW_HOVER, Tokens.Border.CONTROL,
            hoverFill = Tokens.Surface.CONTROL, hoverRing = alpha(Tokens.Accent.BASE, 0.65f), halo = alpha(Tokens.Accent.BASE, 0.16f), gap = 8,
        ) {
            icon(icon("search"), 15)
            text("Search features, settings, players…", Tokens.Type.LABEL, Tokens.Text.DIM).grow().shrinks()
            kbd("Ctrl K")
        }.sized(if (wide) 300 else 240, 34).also { it.padding = Insets(11, 0, 9, 0) }.label("Search").onClick { openSearch(model, nav) }
        iconButton(icon("close"), "Close", spin = true, onClick = nav.close)
    }.limits(minH = 44)
}

/** The home view: update banner (update scene), the four tiles, the tools. */
private fun KitBuilder.view(model: BentoModel, wide: Boolean, inner: Int) {
    column {
        if (model.scene == BentoScene.UPDATE) {
            gap(h = 14)
            banner("Soul 0.3.6 is ready", "Ghost Vision, Dark Mist and 4 fixes · you are on $VERSION", icon("download")) {
                button("What's new") { model.go("news") }
                button("Update now", variant = ButtonVariant.ACCENT) { model.go("update") }
            }.enter(Enter(dy = 14f, scale = 0.98f, durationMs = 500, delayMs = 100))
        }
        gap(h = 16)
        val bentoGrid = if (wide) {
            grid(listOf(Track.px(372), Track.fr(), Track.fr()), listOf(Track.px(112), Track.px(112)), gap = 10) { tiles(model) }
        } else {
            grid(Track.repeat(2), List(3) { Track.px(112) }, gap = 10) { tiles(model) }
        }
        bentoGrid.key("tiles")
        caption("Tools", TOOLS_CAPTION).pad(2, 14, 2, 6)
        val cols = if (wide || (inner - 30) / 4 >= 200) 4 else 2
        grid(Track.repeat(cols), gap = 10) {
            for (t in TOOLS) {
                val line = if (model.fresh && t.firstLine != null) t.firstLine else t.line
                tile(Tokens.Tint.BLUE, icon(t.icon), t.title, line, compact = true, onClick = { model.go(t.id) }).enter(Enter.RISE)
            }
        }
    }.key("view")
}

private fun KitBuilder.tiles(model: BentoModel) {
    featuresTile(model)
    contestsTile(model)
    friendsTile(model)
    messagesTile(model)
}

private fun KitBuilder.featuresTile(model: BentoModel) {
    tile(Tokens.Tint.BLUE, icon("sliders"), "Features & Settings", if (model.fresh) "Nothing on yet" else "38 of 212 on", onClick = { model.go("features") }) {
        if (model.fresh) {
            caption("Start here").pad(0, 12, 0, 4)
            for ((i, step) in STEPS.withIndex()) {
                listRow(
                    step.first, step.second,
                    leading = { badge(i + 1, Tokens.Accent.BASE, solid = false) },
                    trailing = { icon(icon("right"), 12) },
                    onClick = { model.go("features") },
                ).limits(minH = 34)
            }
        } else {
            caption("Right now · Crystal Hollows").pad(0, 12, 0, 4)
            for ((i, item) in NOW.withIndex()) {
                val on = model.toggles[i]
                listRow(item.second, icon = icon(item.first), trailing = { toggle(on.value, item.second) { on.value = it } }, onClick = { on.value = !on.peek() })
            }
        }
        spacer()
        row(gap = 5) {
            for ((ic, name) in ACTS) add(Act(icon(ic), name) { model.go("features") }).tooltip(name)
            spacer()
            row(gap = 3) {
                text("All features", Tokens.Type.DETAIL, Tokens.Accent.LABEL)
                icon(icon("right"), 11, Tokens.Accent.LABEL)
            }
        }.pad(0, 10, 0, 0)
    }.span(rows = 2).pad(16).enter(Enter.RISE)
}

private val LIVE_CHIP: KitBuilder.() -> Unit = { chip("LIVE", Tokens.Tint.AMBER, dot = true) }
private val REQUEST_CHIP: KitBuilder.() -> Unit = { chip("1 REQUEST", Tokens.Tint.GREEN) }
private val UNREAD_BADGE: KitBuilder.() -> Unit = { badge(2, Tokens.Tint.VIOLET) }

private fun KitBuilder.contestsTile(model: BentoModel) {
    val sub = if (model.quiet) "Race your Soul friends" else "Nucleus profit · 50 runs"
    tile(Tokens.Tint.AMBER, icon("trophy"), "Contests", sub, chip = if (model.quiet) null else LIVE_CHIP, onClick = { model.go("contests") }) {
        if (model.off) {
            away(model, "Contests", Tokens.Tint.AMBER)
        } else if (model.fresh) {
            emptyState(
                icon("trophy"), "No contest running.", "Race your friends for the most loot value from Crystal Nucleus runs.", Tokens.Tint.AMBER,
                "New contest", icon("plus"),
            ) { model.go("contests") }.grow()
        } else {
            row(gap = 12) {
                row(gap = 1, align = Align.START) {
                    text("2", Tokens.Type.DISPLAY)
                    text("nd", SUP, Tokens.Tint.AMBER)
                }
                column(gap = 2) {
                    text("of 5 players · 12/50 runs", Tokens.Type.BODY, FR_TEXT)
                    text("742.3k · 458k behind Kibo_", Tokens.Type.DETAIL)
                }.shrinks()
            }.pad(0, 14, 0, 0)
            spacer()
            add(BoardRow(0, FRIENDS[0], "Kibo_", 1_200_000L, 1f, false))
            add(BoardRow(1, model.you, "You", 742_300L, 0.62f, true))
            add(BoardRow(2, FRIENDS[1], "Lumiya", 610_400L, 0.51f, false))
            row(gap = 5) {
                icon(icon("clock"), 12)
                text("Ends in", Tokens.Type.DETAIL)
                countdown(model.contestEnd, color = VALUE)
            }.pad(0, 8, 0, 0)
        }
    }.span(rows = 2).pad(16).enter(Enter.RISE)
}

private fun KitBuilder.friendsTile(model: BentoModel) {
    val sub = if (model.off) "Offline" else if (model.fresh) "Soul friends, not Hypixel friends" else "3 online"
    tile(
        Tokens.Tint.GREEN, icon("users"), "Friends", sub, subDot = if (model.quiet) 0 else Tokens.Tint.GREEN,
        chip = if (model.quiet) null else REQUEST_CHIP, onClick = { model.go("friends") },
    ) {
        if (model.off) {
            note("Friends show again once Soul is reachable.")
        } else if (model.fresh) {
            note("No Soul friends yet. Add one by Minecraft name and race them in a contest.")
        } else {
            row(gap = 10) {
                faceStack(FRIENDS, 26, max = 4, presenceOf = { if (it < 3) Presence.ONLINE else null })
                column {
                    text("2 in your contest", P11B, Tokens.Text.STRONG)
                    // The mock ellipsizes this line; it wraps instead so every name stays readable.
                    text("Kibo_, Lumiya · Tarnished in Dungeon Hub", TINY, Tokens.Text.DIM, wrap = true, maxLines = 2)
                }.grow().shrinks()
            }.pad(0, 8, 0, 0)
        }
    }.enter(Enter.RISE)
}

private fun KitBuilder.messagesTile(model: BentoModel) {
    val sub = if (model.off) "Paused" else if (model.fresh) "Soul and Hypixel /msg in one place" else "Soul · encrypted"
    tile(Tokens.Tint.VIOLET, icon("chat"), "Messages", sub, chip = if (model.quiet) null else UNREAD_BADGE, onClick = { model.go("messages") }) {
        if (model.off) {
            note("Soul messages are paused until the connection is back.")
        } else if (model.fresh) {
            note("No messages yet. /msg a player to start.")
        } else {
            row(gap = 9) {
                face(FRIENDS[1], 22)
                column {
                    text("Lumiya", P11B, Tokens.Text.STRONG)
                    text("nice run! one more after this?", TINY, UNREAD).shrinks()
                }.grow().shrinks()
                text("2 min", TINY, Tokens.Text.FAINT)
            }.fixedHeight(34).pad(0, 8, 0, 0)
        }
    }.enter(Enter.RISE)
}

/** A tile's note (`.note`): a dim paragraph under the header. */
private fun KitBuilder.note(text: String) {
    text(text, NOTE, Tokens.Text.DIM, wrap = true).pad(0, 10, 0, 0)
}

/** The mock's `away()`: Soul is unreachable, with the retry counting down. */
private fun KitBuilder.away(model: BentoModel, what: String, tint: Int) {
    emptyState(icon("offline"), "Can't reach Soul", "$what come back by themselves. Retrying in ${model.retry.value} s.", tint).grow()
}

/** The opened screen's stand-in (`.stub`): what the click would open, and the way back home. */
private fun KitBuilder.stub(model: BentoModel, d: Dest) {
    stack {
        column(gap = 6, align = Align.CENTER, justify = Justify.CENTER) {
            add(GlowIcon(icon(d.icon), d.tint, 64, float = false))
            gap(h = 2)
            text(d.title, Tokens.Type.PAGE_TITLE)
            val runs = if (d.cmd == null) {
                listOf(Run("The existing ${d.title} screen opens here."))
            } else {
                listOf(Run("The existing ${d.title} screen opens here ("), Run(d.cmd, Tokens.Accent.LIGHT), Run(")."))
            }
            rich(runs, Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = false)
            text("Opened from the dashboard, Esc or Home comes back here.", Tokens.Type.DETAIL)
            gap(h = 4)
            chip("Example only", Tokens.Tint.VIOLET)
        }
        column(align = Align.START) {
            button("Home", icon("left")) { model.go(null) }
        }.pad(0, 14, 0, 0)
    }.fixedHeight(403).key("stub-" + d.id).enter(Enter(scale = 0.94f, durationMs = 380))
}

/** The footer (`.foot`): news ticker, connection, version, Esc. */
private fun KitBuilder.footer(model: BentoModel) {
    gap(h = 12)
    row(gap = 12) {
        chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT)
        add(Ticker(NEWS) { model.go("news") }).grow()
        if (model.off) {
            box(SoulPanel.PILL, alpha(Tokens.State.WARN, 0.15f), gap = 5) {
                icon(icon("offline"), 11, Tokens.State.WARN)
                text("Offline · retrying in ${model.retry.value} s", STATUS, Tokens.State.WARN)
            }.padHV(7, 0).fixedHeight(18)
        } else {
            chip("Connected", Tokens.State.OK, dot = true, style = ChipStyle.PLAIN)
        }
        text("Soul $VERSION", Tokens.Type.DETAIL)
        keyHint("Esc", action = "close")
    }.fixedHeight(28).enter(Enter.FADE)
}

private fun alpha(c: Int, a: Float): Int = ((a * 255f + 0.5f).toInt() shl 24) or (c and 0xFFFFFF)

/** An activity square (`.act`): lifts and turns accent on hover. Nothing in the library has this look. */
private class Act(private val ic: KitIcon, name: String, action: () -> Unit) : Node() {
    init {
        width = 28
        height = 28
        label = name
        onClick = action
    }

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun lift(now: Long): Float = 2f * state.hover.value(now)

    override fun drawSelf(d: KitDraw) {
        val h = state.hover.value(d.now)
        val t = d.theme
        d.panel(x, y, x + w, y + this.h, radius, Lerp.color(0x0BFFFFFF, d.color(t.accent, 0.25f), h))
        d.icon(ic, x + 6.5f, y + 6.5f, 15f, Lerp.color(ACT_ICON, t.textStrong, h))
    }
}

/** One leaderboard row (`.br`): a bar that grows in behind rank, face, name and a counting total. */
private class BoardRow(index: Int, profile: ResolvableProfile, name: String, total: Long, private val fraction: Float, private val you: Boolean) :
    Flex(true, 7) {
    init {
        height = 24
        padding = Insets.of(6, 0)
        enter = Enter(durationMs = 800, delayMs = 520 + index * 90, fade = false)
        KitBuilder(kids).apply {
            text((index + 1).toString(), P11, RANK).fixedWidth(9)
            face(profile, 16)
            text(name, P11, if (you) Tokens.Text.STRONG else Tokens.Text.SECONDARY).grow().shrinks()
            countNumber(total, BOLD11, VALUE, format = KitNumbers::compact)
        }
    }

    override fun drawSelf(d: KitDraw) {
        val p = state.enter.value(d.now).coerceIn(0f, 1f)
        val bw = (w * fraction * p).toInt()
        if (bw <= 0) return
        val tint = Tokens.Tint.AMBER
        if (you) {
            d.panel(x, y + 2, x + bw, y + h - 2, 6f, d.color(tint, 0.2f), d.color(tint, 0.35f))
        } else {
            d.panel(x, y + 2, x + bw, y + h - 2, 6f, d.color(tint, 0.09f))
        }
    }
}

/**
 * The footer's news ticker (`.news`): the lines take turns every 4.5 s, rising in and out (swapping in place when
 * motion is reduced), each cut with an ellipsis to the width; brightens on hover, a click opens What's new. The
 * library has no rotating-text component.
 */
private class Ticker(private val lines: List<Pair<String, String>>, action: () -> Unit) : Node() {
    private val shown = Array(lines.size) { lines[it].second }
    private val boldW = FloatArray(lines.size)
    private var drawnTurn = -1L

    init {
        height = 16
        shrink = true
        onClick = action
        label = "What's new: " + lines.joinToString(". ") { it.first + it.second }
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(0, 16)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) {
        for (i in lines.indices) {
            boldW[i] = ctx.textWidth(lines[i].first, BOLD11)
            shown[i] = Wrap.ellipsize(lines[i].second, (contentW - boldW[i]).toInt().coerceAtLeast(0), P11, ctx)
        }
    }

    override fun dynamic(now: Long): Boolean = !Motion.reduced || now / TURN != drawnTurn

    override fun drawSelf(d: KitDraw) {
        val hover = state.hover.value(d.now)
        val rest = Lerp.color(Tokens.Text.SECONDARY, Tokens.Text.STRONG, hover)
        if (Motion.reduced) {
            drawnTurn = d.now / TURN
            val i = (drawnTurn % lines.size).toInt()
            line(d, i, 1f, 0f, rest)
            return
        }
        val cycle = TURN * lines.size
        val t = (d.now % cycle).toFloat() / cycle
        for (i in lines.indices) {
            // CSS keyframes `news`: in by 5 %, out from 45 to 50 %, the second line half a cycle later.
            val local = ((t - i * 0.5f) % 1f + 1f) % 1f
            val a: Float
            val dy: Float
            if (local < 0.05f) {
                a = local / 0.05f
                dy = 8f * (1 - a)
            } else if (local < 0.45f) {
                a = 1f
                dy = 0f
            } else if (local < 0.5f) {
                val k = (local - 0.45f) / 0.05f
                a = 1 - k
                dy = -8f * k
            } else {
                continue
            }
            line(d, i, a, dy, rest)
        }
    }

    private fun line(d: KitDraw, i: Int, a: Float, dy: Float, rest: Int) {
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(0f, dy)
        d.text(lines[i].first, x.toFloat(), y + 1f, BOLD11, d.color(Tokens.Text.STRONG, a))
        d.text(shown[i], x + boldW[i], y + 1f, P11, d.color(rest, a))
        pose.popMatrix()
    }

    private companion object {
        const val TURN = 4500L
    }
}

/**
 * The Bento window alone over the backdrop in [scene], at the mock's size (two columns when the screen is narrower; it
 * scrolls when lower). Compare with `mock snap mocks/dashboard --design a --scene <scene>`. Esc returns home from an
 * opened stub, then to [back]; Ctrl K opens the search palette. [frozenAt] (ms, `/soulkit bento-80`) stops SoulKit's
 * clock that long after the entrance began, for stills of it.
 */
internal class BentoExample(private val back: Screen?, scene: BentoScene, private val frozenAt: Long = -1) :
    KitScreen(Component.literal("SoulKit example")) {
    /** The everyday scene with the entrance frozen [frozenAt] ms in (`/soulkit bento-<ms>`). */
    constructor(back: Gallery?, frozenAt: Long) : this(back, BentoScene.HOME, frozenAt)

    private val t0 = Motion.now()
    private val frameLog = FrameLog { "bento-" + scene.name.lowercase(java.util.Locale.ROOT) }
    private val model = BentoModel(scene)
    private val nav = BentoNav(
        tree,
        close = { leave() },
        openPage = { p -> Minecraft.getInstance().setScreenAndShow(Gallery(p.id)) },
        openExample = { ex -> Minecraft.getInstance().setScreenAndShow(ex.open(back)) },
    )

    init {
        if (frozenAt >= 0) Motion.clock = { t0 }
        // A stub opening or home coming back plays its entrance.
        tree.replayIfFresh = true
    }

    override fun KitBuilder.build() {
        val w = tree.width
        val winW = if (w >= WIDE + 2 * MARGIN) WIDE else (w - 2 * MARGIN).coerceAtLeast(320)
        stack {
            scroll {
                column(align = Align.CENTER, justify = Justify.CENTER) {
                    bento(model, nav, winW)
                }.pad(MARGIN, 12, MARGIN, 12).limits(minH = tree.height)
            }
            if (frozenAt >= 0) custom(1, 1, Redraw.ON_CHANGE) { _, _ -> Motion.clock = { t0 + frozenAt } }
        }
    }

    override fun tick() {
        model.tick()
        frameLog.tick(this)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val mods = event.modifiers()
        val ctrl = mods and InputConstants.MOD_CONTROL != 0 || mods and InputConstants.MOD_SUPER != 0
        if (ctrl && event.key() == InputConstants.KEY_K && !tree.hasOverlay) {
            openSearch(model, nav)
            return true
        }
        return super.keyPressed(event)
    }

    override fun removed() {
        if (frozenAt >= 0) Motion.resetClock()
        super.removed()
    }

    /** Esc: back home from an opened stub, else [leave]. */
    override fun onClose() {
        if (model.open.peek() != null) model.go(null) else leave()
    }

    private fun leave() {
        if (back != null) Minecraft.getInstance().setScreenAndShow(back) else super.onClose()
    }

    private companion object {
        const val MARGIN = 12
    }
}
