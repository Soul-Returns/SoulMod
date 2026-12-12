package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.Flex
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.MoreFaces
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.span
import com.soulreturns.soulkit.ui.tooltip
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

// The literal content of mocks/dashboard (design a, scene "home").
private val TOOLS = listOf(
    Triple("layout", "Edit HUD", "Drag your HUDs into place"),
    Triple("grid", "Inventory Buttons", "12 buttons set up"),
    Triple("keys", "Keybinds", "7 commands on keys"),
    Triple("cape", "Wardrobe", "Cape, badge, name effect"),
    Triple("user", "Profile Viewer", "Look up any player"),
    Triple("list", "Scoreboard", "Your own sidebar"),
    Triple("sound", "Sounds", "Library and replacer"),
    Triple("chest", "Search everywhere", "Find any item you own"),
)
private val ACTS = listOf("skull" to "Dungeons", "pick" to "Mining", "leaf" to "Foraging", "fish" to "Fishing", "sword" to "Combat", "chest" to "Inventory & Items", "sun" to "Everyday")
private val NOW = listOf(Triple("pick", "Nucleus run tracker", true), Triple("pin", "Metal Detector solver", true), Triple("list", "Commissions HUD", false))
private val NEWS = listOf("Ghost Vision" to ": see the invisible ghosts in The Mist as a glowing model", "Dark Mist" to ": the bright floor of The Mist turns black")
private const val VERSION = "0.3.6-beta.1"

private val P11 = TypeStyle(11f, 400, 0f, false, 14f)
private val P11B = TypeStyle(11.5f, 600, 0f, false, 14f)
private val SUP = TypeStyle(14f, 600, 0f, false, 18f)
private val ROW_TEXT = TypeStyle(11f, 400, 0f, false, 14f)
private val TINY = TypeStyle(10f, 400, 0f, false, 12.5f)
private const val FR_TEXT = 0xFFD5D7DD.toInt()
private const val ACT_ICON = 0xFF9AA0AB.toInt()
private const val TOOLS_CAPTION = 0xFF666A73.toInt()

/** The Examples page: the Bento window at the page's width, and a button opening it at the mock's size. */
internal fun KitBuilder.examples(g: Gallery) {
    section("The dashboard's Bento window, composed from SoulKit components") {
        row(gap = 10) {
            button("Open at full size", icon("layout"), ButtonVariant.ACCENT) {
                val mc = Minecraft.getInstance()
                mc.setScreenAndShow(BentoExample(g))
            }
            text("Literal content of mocks/dashboard; it opens nothing. /soulkit bento opens it directly.", Tokens.Type.DETAIL)
        }
        if (g.roomForBento) {
            bento { }
        } else {
            text("The window needs about 1000 px; at this UI scale it opens at full size instead (it scrolls there).", Tokens.Type.BODY, wrap = true)
        }
    }
}

/** The Bento window (`.win.a`) of the dashboard mock. */
internal fun KitBuilder.bento(onClose: () -> Unit) {
    surface(SurfaceStyle.WINDOW) {
        row(gap = 10) {
            row(gap = 12) {
                add(Head(FACE_YOU, 40, ring = 0xFF121317.toInt(), online = Tokens.Tint.GREEN, statusSize = 9))
                column(gap = 2) {
                    rich(listOf(Run("Good evening, "), Run("SoulReturns", Tokens.Text.STRONG, bold = true)), Tokens.Type.HEADING, wrap = false)
                    row(gap = 5) {
                        icon(icon("pin"), 12)
                        text("Crystal Hollows · Jungle", P11, Tokens.Text.DIM)
                    }
                }
            }.grow().enter(Enter.SLIDE)
            box(10f, 0x0DFFFFFF, 0x12FFFFFF, hoverFill = 0x14FFFFFF, hoverRing = 0xA63B82F6.toInt(), halo = 0x293B82F6, gap = 8) {
                icon(icon("search"), 15)
                text("Search features, settings, players…", Tokens.Type.LABEL, Tokens.Text.DIM).grow()
                kbd("Ctrl K")
            }.sized(300, 34).also { it.padding = com.soulreturns.soulkit.ui.Insets(11, 0, 9, 0) }.onClickBox()
            iconButton(icon("close"), "Close", spin = true, onClick = onClose)
        }.fixedHeight(44)
        gap(h = 16)
        grid(listOf(Track.px(372), Track.fr(), Track.fr()), listOf(Track.px(112), Track.px(112)), gap = 10) {
            featuresTile()
            contestsTile()
            tile(Tokens.Tint.GREEN, icon("users"), "Friends", "3 online", subDot = Tokens.Tint.GREEN, chip = { chip("1 REQUEST", Tokens.Tint.GREEN) }, onClick = {}) {
                row(gap = 0) {
                    row(gap = -6) {
                        add(Head(FACE_KIBO, 26, ring = 0xFF1B1C21.toInt(), online = Tokens.Tint.GREEN))
                        add(Head(FACE_LUMI, 26, ring = 0xFF1B1C21.toInt(), online = Tokens.Tint.GREEN))
                        add(Head(FACE_TARN, 26, ring = 0xFF1B1C21.toInt(), online = Tokens.Tint.GREEN))
                        add(MoreFaces(2, 26, 26 * 0.22f, 0xFF1B1C21.toInt()))
                    }
                    gap(w = 14)
                    column {
                        text("2 in your contest", P11B, Tokens.Text.STRONG)
                        // The mock ellipsizes this line; it wraps instead so every name stays readable.
                        text("Kibo_, Lumiya · Tarnished in Dungeon Hub", TINY, wrap = true, maxLines = 2)
                    }.grow()
                }.pad(0, 10, 0, 0)
            }.enter(Enter.RISE)
            tile(Tokens.Tint.VIOLET, icon("chat"), "Messages", "Soul · encrypted", chip = { badge(2, Tokens.Tint.VIOLET) }, onClick = {}) {
                row(gap = 9) {
                    add(Head(FACE_LUMI, 22))
                    column {
                        text("Lumiya", P11B, Tokens.Text.STRONG)
                        text("nice run! one more after this?", TINY, 0xFFC9CCD3.toInt())
                    }.grow()
                    text("2 min", TINY, Tokens.Text.FAINT)
                }.fixedHeight(34).pad(0, 8, 0, 0)
            }.enter(Enter.RISE)
        }
        caption("Tools", TOOLS_CAPTION).pad(2, 14, 2, 6)
        grid(Track.repeat(4), gap = 10) {
            for ((ic, title, line) in TOOLS) tile(Tokens.Tint.BLUE, icon(ic), title, line, compact = true, onClick = {}).enter(Enter.RISE)
        }
        gap(h = 12)
        row(gap = 12) {
            chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT)
            add(Ticker()).grow()
            chip("Connected", Tokens.State.OK, dot = true, style = ChipStyle.PLAIN)
            text("Soul $VERSION", Tokens.Type.DETAIL)
            row(gap = 4) {
                kbd("Esc")
                text("close", Tokens.Type.DETAIL)
            }
        }.fixedHeight(28).enter(Enter.FADE)
    }.pad(22, 22, 22, 14).fixedWidth(1000).enter(Enter.WINDOW)
}

private fun TypeStyle.copyWeight(weight: Int): TypeStyle = TypeStyle(px, weight, tracking, uppercase, lineHeight)

/** The search pill is a hover target only in the example. */
private fun com.soulreturns.soulkit.ui.Box.onClickBox(): com.soulreturns.soulkit.ui.Box = also { it.label = "Search" }

private fun KitBuilder.featuresTile() {
    tile(Tokens.Tint.BLUE, icon("sliders"), "Features & Settings", "38 of 212 on", onClick = {}) {
        caption("Right now · Crystal Hollows").pad(0, 12, 0, 4)
        for ((ic, name, on) in NOW) {
            box(7f, 0, hoverFill = 0x0DFFFFFF, gap = 8) {
                icon(icon(ic), 14)
                text(name, Tokens.Type.BODY, FR_TEXT).grow()
                toggle(on, name) {}
            }.fixedHeight(28).padHV(6, 0)
        }
        spacer()
        row(gap = 5) {
            for ((ic, name) in ACTS) add(Act(icon(ic), name)).tooltip(name)
            spacer()
            text("All features", Tokens.Type.DETAIL, Tokens.Accent.LABEL)
            icon(icon("right"), 11, Tokens.Accent.LABEL)
        }.pad(0, 10, 0, 0)
    }.span(rows = 2).pad(16).enter(Enter.RISE)
}

private fun KitBuilder.contestsTile() {
    tile(Tokens.Tint.AMBER, icon("trophy"), "Contests", "Nucleus profit · 50 runs", chip = { chip("LIVE", Tokens.Tint.AMBER, dot = true) }, onClick = {}) {
        row(gap = 12) {
            row(gap = 1, align = Align.START) {
                text("2", Tokens.Type.DISPLAY)
                text("nd", SUP, Tokens.Tint.AMBER)
            }
            column(gap = 2) {
                text("of 5 players · 12/50 runs", Tokens.Type.BODY, FR_TEXT)
                text("742.3k · 458k behind Kibo_", Tokens.Type.DETAIL)
            }
        }.pad(0, 14, 0, 0)
        spacer()
        add(BoardRow(0, FACE_KIBO, "Kibo_", "1.2M", 1f, false))
        add(BoardRow(1, FACE_YOU, "You", "742.3k", 0.62f, true))
        add(BoardRow(2, FACE_LUMI, "Lumiya", "610.4k", 0.51f, false))
        row(gap = 5) {
            icon(icon("clock"), 12)
            text("Ends in", Tokens.Type.DETAIL)
            add(Countdown())
        }.pad(0, 8, 0, 0)
    }.span(rows = 2).pad(16).enter(Enter.RISE)
}

/** An activity square (`.act`): lifts and turns accent on hover. */
private class Act(private val ic: com.soulreturns.soulkit.icon.KitIcon, name: String) : Node() {
    init {
        width = 28
        height = 28
        label = name
        onClick = {}
    }

    override fun lift(now: Long): Float = 2f * state.hover.value(now)

    override fun drawSelf(d: KitDraw) {
        val h = state.hover.value(d.now)
        val t = d.theme
        d.panel(x, y, x + w, y + this.h, 8f, Lerp.color(0x0BFFFFFF, d.color(t.accent, 0.25f), h))
        d.icon(ic, x + 6.5f, y + 6.5f, 15f, Lerp.color(ACT_ICON, t.textStrong, h))
    }
}

/** One leaderboard row (`.br`): a bar that grows in, rank, head, name, total. */
private class BoardRow(private val index: Int, private val face: IntArray, private val name: String, private val total: String, private val fraction: Float, private val you: Boolean) :
    Flex(true, 7) {
    init {
        height = 24
        padding = com.soulreturns.soulkit.ui.Insets.of(6, 0)
        enter = Enter(durationMs = 800, delayMs = 520 + index * 90, fade = false)
        com.soulreturns.soulkit.ui.KitBuilder(kids).apply {
            text((index + 1).toString(), ROW_TEXT, 0xFF8A8D95.toInt()).fixedWidth(9)
            add(Head(face, 16))
            text(name, ROW_TEXT, if (you) Tokens.Text.STRONG else Tokens.Text.SECONDARY).grow()
            text(total, ROW_TEXT.copyWeight(600), 0xFFDDDDDD.toInt())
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

/** "2:14:07", counting down. */
private class Countdown : Node() {
    private val end = System.currentTimeMillis() + (2 * 3600 + 14 * 60 + 7) * 1000L
    private var shownSecond = -1L
    private var text = ""

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = (46L shl 32) or 13L

    override fun dynamic(now: Long): Boolean = true

    override fun drawSelf(d: KitDraw) {
        val s = ((end - System.currentTimeMillis()) / 1000L).coerceAtLeast(0)
        if (s != shownSecond) {
            shownSecond = s
            text = String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        }
        d.text(text, x.toFloat(), y.toFloat(), Tokens.Type.DETAIL, 0xFFDDDDDD.toInt())
    }
}

/** The footer's news ticker: two lines taking turns every 4.5 s, rising in and out. */
private class Ticker : Node() {
    init {
        height = 16
        shrink = true
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = (0L shl 32) or 16L

    override fun dynamic(now: Long): Boolean = true

    override fun drawSelf(d: KitDraw) {
        val cycle = 9000L
        val t = (d.now % cycle).toFloat() / cycle
        for (i in NEWS.indices) {
            // CSS keyframes `news`: in by 5 %, out from 45 to 50 %, second line half a cycle later.
            val local = ((t - i * 0.5f) % 1f + 1f) % 1f
            val a: Float
            val dy: Float
            if (local < 0.05f) { a = local / 0.05f; dy = 8f * (1 - a) }
            else if (local < 0.45f) { a = 1f; dy = 0f }
            else if (local < 0.5f) { val k = (local - 0.45f) / 0.05f; a = 1 - k; dy = -8f * k }
            else continue
            val (bold, rest) = NEWS[i]
            val pose = d.g.pose()
            pose.pushMatrix()
            pose.translate(0f, dy)
            val c = d.color(Tokens.Text.STRONG, a)
            d.text(bold, x.toFloat(), y + 1f, BOLD11, c)
            d.text(rest, x + d.textWidth(bold, BOLD11), y + 1f, P11, d.color(Tokens.Text.SECONDARY, a))
            pose.popMatrix()
        }
    }

    private companion object {
        val BOLD11 = TypeStyle(11f, 600, 0f, false, 14f)
    }
}

// Faces of the mock: hair, skin, eye.
internal val FACE_YOU = intArrayOf(0xFF20232B.toInt(), 0xFFD2A17C.toInt(), 0xFF3B82F6.toInt())
internal val FACE_KIBO = intArrayOf(0xFF7A4A22.toInt(), 0xFFE0B08A.toInt(), 0xFF2F9E44.toInt())
internal val FACE_LUMI = intArrayOf(0xFFE6D6FF.toInt(), 0xFFF0C4A8.toInt(), 0xFFA855F7.toInt())
internal val FACE_TARN = intArrayOf(0xFFB3261E.toInt(), 0xFFC68D67.toInt(), 0xFF222222.toInt())

/** A player head as the mock draws it (an 8x8 face, corners rounded 22 %), with an optional ring and online dot. */
internal class Head(private val face: IntArray, size: Int, private val ring: Int = 0, private val online: Int = 0, private val statusSize: Int = 7) : Node() {
    init {
        width = size
        height = size
    }

    override fun drawSelf(d: KitDraw) {
        val s = w / 8f
        val r = w * 0.22f
        if (ring != 0) d.panel(x - 2, y - 2, x + w + 2, y + h + 2, r + 2f, ring)
        val g = d.g
        fun px(v: Float) = x + Math.round(v * s)
        fun py(v: Float) = y + Math.round(v * s)
        SoulPanel.draw(g, x, y, x + w, y + h, r, d.color(face[1]), scissor = d.scissor)
        // hair: top rows and the sides, as slices of the head's rounded shape
        SoulPanel.slice(g, x, y, x + w, y + h, r, x, y, x + w, py(3f), d.color(face[0]), d.scissor)
        SoulPanel.slice(g, x, y, x + w, y + h, r, x, py(3f), px(1f), py(5f), d.color(face[0]), d.scissor)
        SoulPanel.slice(g, x, y, x + w, y + h, r, px(7f), py(3f), x + w, py(5f), d.color(face[0]), d.scissor)
        d.panel(px(1f), py(4f), px(3f), py(5f), 0f, 0xFFFFFFFF.toInt())
        d.panel(px(5f), py(4f), px(7f), py(5f), 0f, 0xFFFFFFFF.toInt())
        d.panel(px(2f), py(4f), px(3f), py(5f), 0f, face[2])
        d.panel(px(5f), py(4f), px(6f), py(5f), 0f, face[2])
        d.panel(px(3f), py(6f), px(5f), py(7f), 0f, 0x40000000)
        if (online != 0) {
            val o = statusSize
            val sx = x + w + 3 - o
            val sy = y + h + 3 - o
            d.panel(sx - 2, sy - 2, sx + o + 2, sy + o + 2, -1f, if (ring != 0) ring else 0xFF1B1C21.toInt())
            d.panel(sx, sy, sx + o, sy + o, -1f, online)
        }
    }
}

/**
 * The Bento window alone over the backdrop, at the mock's size: the example compared with `mock snap mocks/dashboard`.
 * [frozenAt] (ms, `/soulkit bento-80`) stops SoulKit's clock that long after the entrance began, for stills of it.
 */
internal class BentoExample(private val back: Gallery?, private val frozenAt: Long = -1) :
    KitScreen(Component.literal("SoulKit example")) {
    private val t0 = Motion.now()

    init {
        if (frozenAt >= 0) Motion.clock = { t0 }
    }

    override fun KitBuilder.build() {
        stack {
            // Smaller than the window (UI scale 2 on 1080p): it scrolls instead of squeezing.
            if (tree.height >= 560) {
                center { bento { onClose() } }
            } else {
                scroll { column(align = Align.CENTER) { bento { onClose() } }.pad(0, 10, 0, 10) }
            }
            if (frozenAt >= 0) custom(1, 1, Redraw.ON_CHANGE) { _, _ -> Motion.clock = { t0 + frozenAt } }
        }
    }

    override fun removed() {
        if (frozenAt >= 0) Motion.resetClock()
        super.removed()
    }

    override fun onClose() {
        val mc = Minecraft.getInstance()
        if (back != null) mc.setScreenAndShow(back) else super.onClose()
    }
}
