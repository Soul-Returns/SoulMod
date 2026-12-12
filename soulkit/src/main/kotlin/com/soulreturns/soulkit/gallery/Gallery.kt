package com.soulreturns.soulkit.gallery

import com.mojang.brigadier.arguments.StringArgumentType
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.Orb
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tooltip
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import org.slf4j.LoggerFactory
import java.util.Locale

/** One gallery page: its id (for `/soulkit <id>`), rail label and icon, and its content. */
internal class Page(val id: String, val title: String, val icon: String, val group: String, val content: KitBuilder.(Gallery) -> Unit)

/**
 * `/soulkit`: every SoulKit token, part and component with examples and the code that makes each, plus an example
 * screen composed from them. The visual test of the library (the test client screenshots each page).
 */
internal class Gallery(startPage: String?) : KitScreen(Component.literal("SoulKit")) {
    val page = state(PAGES.indexOfFirst { it.id == startPage }.coerceAtLeast(0))
    val accent = state(0)

    /** The Toggle page's live switches. */
    val live = listOf(state(true), state(true), state(false))

    /** Time the Motion page's demos were last replayed. */
    val motionStart = state(Motion.now())
    private var lastLog = Motion.now()

    override fun KitBuilder.build() {
        val p = PAGES[page.value]
        val scale = SoulUi.scale
        center {
            surface(SurfaceStyle.WINDOW, gap = 12) {
                header(scale)
                row(gap = 18, align = Align.STRETCH) {
                    rail()
                    scroll {
                        column(gap = 18) {
                            column(gap = 2) {
                                text(p.title, Tokens.Type.PAGE_TITLE)
                                text(p.group, Tokens.Type.DETAIL)
                            }.enter(Enter.SLIDE)
                            p.content(this, this@Gallery)
                        }.pad(0, 0, 14, 12)
                    }.key("page-" + p.id).grow()
                }.grow()
            }.pad(22, 22, 22, 14).sized(minOf(1180, width(0.94f)), minOf(700, height(0.92f))).enter(Enter.WINDOW)
        }
    }

    private fun width(f: Float): Int = (width / SoulUi.factor() * f).toInt()

    private fun height(f: Float): Int = (height / SoulUi.factor() * f).toInt()

    /** Whether the page column is wide enough for the Bento window inline (UI scale 1.5 on 1080p and below). */
    internal val roomForBento: Boolean get() = minOf(1180, width(0.94f)) >= 1040

    private fun KitBuilder.header(scale: Float) {
        // A narrow window (UI scale 2 on 1080p) keeps the controls and drops their labels.
        val narrow = minOf(1180, width(0.94f)) < 1000
        row(gap = 10) {
            custom(22, 22, if (Motion.reduced) Redraw.ON_CHANGE else Redraw.EVERY_FRAME) { d, n -> Orb.draw(d.g, n.x + 11f, n.y + 11f, 20f, d.theme.accent, Motion.pingPong(4000, d.now)) }
            text("SoulKit", Tokens.Type.TITLE)
            if (!narrow) text("gallery", Tokens.Type.DETAIL)
            spacer()
            if (!narrow) text("Scale", Tokens.Type.DETAIL)
            for (s in SCALES) {
                val on = kotlin.math.abs(scale - s) < 0.01f
                button(fmt(s), variant = if (on) ButtonVariant.ACCENT else ButtonVariant.GHOST) {
                    SoulKitSettings.update { it.copy(uiScale = s) }
                    invalidateTree()
                }.key("scale$s").fixedHeight(24).tooltip("UI scale $s")
            }
            gap(w = 8)
            if (!narrow) text("Accent", Tokens.Type.DETAIL)
            val tints = Tokens.Tint.ALL
            for (i in tints.indices) {
                add(Swatch(tints[i], accent.value == i) {
                    accent.value = i
                    tree.theme = KitTheme.DEFAULT.withAccent(tints[i])
                }).key("accent$i").tooltip(TINT_NAMES[i])
            }
            gap(w = 8)
            if (!narrow) text("Reduce motion", Tokens.Type.DETAIL)
            toggle(SoulKitSettings.current.reduceMotion, "Reduce motion") { v ->
                SoulKitSettings.update { it.copy(reduceMotion = v) }
                invalidateTree()
            }.tooltip("Reduce motion")
            if (narrow) {
                iconButton(icon("spark"), "Replay entrance") { tree.replayEntrance() }.tooltip("Replay entrance")
            } else {
                button("Replay entrance", icon("spark")) { tree.replayEntrance() }
            }
            iconButton(icon("close"), "Close", spin = true) { onClose() }
        }.fixedHeight(34)
    }

    private fun KitBuilder.rail() {
        scroll {
            column(gap = 2) {
                var group = ""
                for ((i, p) in PAGES.withIndex()) {
                    if (p.group != group) {
                        group = p.group
                        text(group, Tokens.Type.CAPTION, color = RAIL_CAPTION).pad(8, if (i == 0) 0 else 10, 0, 3)
                    }
                    add(NavItem(p.title, icon(p.icon), i == page.value) {
                        if (page.value != i) {
                            page.value = i
                            tree.replayEntrance()
                        }
                    }).key("nav-" + p.id)
                }
            }.pad(0, 0, 8, 0)
        }.fixedWidth(184)
    }

    fun invalidateTree() = tree.invalidate()

    override fun tick() {
        val now = Motion.now()
        val d = tree.drawer
        if (d.probe == null) d.probe = stats::allocated
        if (now - lastLog >= 5000 && stats.windowFrames >= 60) {
            lastLog = now
            LOG.info(
                String.format(
                    Locale.ROOT,
                    "[SoulKit/Frame] page=%s scale=%.2f avg %.3f ms (max %.3f) · %.0f B/frame avg · %d/%d frames allocated nothing" +
                        " · last frame: %d nodes drawn, %d replayed, %d B allocated while replaying",
                    PAGES[page.peek()].id, SoulUi.scale, stats.averageMs, stats.maxMs, stats.averageBytes, stats.zeroAllocFrames, stats.windowFrames,
                    d.recordedNodes, d.replayedNodes, d.replayBytes,
                ),
            )
        }
    }

    companion object {
        private val LOG = LoggerFactory.getLogger("SoulKit/Gallery")
        private val SCALES = floatArrayOf(1f, 1.5f, 2f, 2.5f, 3f)
        val TINT_NAMES = listOf("Blue", "Green", "Amber", "Violet", "Pink", "Cyan")
        private const val RAIL_CAPTION = 0xFF666A73.toInt()

        fun fmt(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else String.format(Locale.ROOT, "%.1f", v)

        /** Registers `/soulkit [page]`. */
        fun register() {
            ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
                dispatcher.register(
                    ClientCommands.literal("soulkit")
                        .executes {
                            open(null)
                            1
                        }
                        .then(
                            ClientCommands.argument("page", StringArgumentType.word())
                                .suggests { _, b ->
                                    PAGES.forEach { b.suggest(it.id) }
                                    b.buildFuture()
                                }
                                .executes { ctx ->
                                    open(StringArgumentType.getString(ctx, "page"))
                                    1
                                },
                        ),
                )
            }
        }

        private fun open(page: String?) {
            val mc = Minecraft.getInstance()
            val frozen = page?.substringAfter("bento-", "")?.toLongOrNull()
            mc.execute {
                mc.setScreenAndShow(
                    if (frozen != null) BentoExample(null, frozen) else if (page == "bento") BentoExample(null) else Gallery(page),
                )
            }
        }
    }
}

/** A rail entry (the mock's `.nav`): icon and title; hover brightens and nudges it right, the current page is marked. */
internal class NavItem(private val title: String, private val ic: com.soulreturns.soulkit.icon.KitIcon, private val current: Boolean, action: () -> Unit) : Node() {
    init {
        onClick = action
        label = title
    }

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun measureContent(maxW: Int, maxH: Int, ctx: com.soulreturns.soulkit.ui.LayoutContext): Long =
        (maxW.toLong() shl 32) or 26L

    /** The icon stays; the title can be cut by the rail's width. */
    override fun minContentWidth(natural: Int, ctx: com.soulreturns.soulkit.ui.LayoutContext): Int = 32

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = state.hover.value(d.now)
        val x1 = x + w
        val y1 = y + this.h
        if (current) {
            d.panel(x, y, x1, y1, radius, d.color(t.accent, 0.16f))
            d.glow(x - 10, y + 6, x - 7, y1 - 6, 2f, 10f, d.color(t.accent, 0.8f))
            d.panel(x - 10, y + 6, x - 7, y1 - 6, 2f, t.accent)
        } else if (h > 0.01f) {
            d.panel(x, y, x1, y1, radius, d.color(t.surfaceRowHover, h * 1.2f))
        }
        val shift = if (current) 0f else 4f * h
        val color = if (current) t.textStrong else Lerp.color(NAV_TEXT, t.textStrong, h)
        d.icon(ic, x + 8f + shift, y + 5.5f, 15f, color)
        d.text(title, x + 32f + shift, y + (this.h - 15) / 2f, Tokens.Type.LABEL, color)
    }

    private companion object {
        const val NAV_TEXT = 0xFFA9ADB6.toInt()
    }
}

/** An accent swatch in the header. */
internal class Swatch(private val color: Int, private val on: Boolean, action: () -> Unit) : Node() {
    init {
        onClick = action
        width = 18
        height = 18
    }

    override val radius: Float get() = 9f

    override fun drawSelf(d: KitDraw) {
        val h = state.hover.value(d.now)
        if (on) d.panel(x - 3, y - 3, x + w + 3, y + this.h + 3, 12f, 0, d.color(color, 0.7f), 1.5f)
        val inset = if (h > 0f) -h else 0f
        d.panel((x - inset).toInt(), (y - inset).toInt(), (x + w + inset).toInt(), (y + this.h + inset).toInt(), -1f, color)
    }
}
