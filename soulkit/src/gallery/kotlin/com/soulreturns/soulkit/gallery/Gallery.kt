package com.soulreturns.soulkit.gallery

import com.mojang.brigadier.arguments.FloatArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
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
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.railGroup
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.split
import com.soulreturns.soulkit.ui.textField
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
import java.util.Locale

/** One gallery page: its id (for `/soulkit <id>`), rail label and icon, and its content. */
internal class Page(val id: String, val title: String, val icon: String, val group: String, val content: KitBuilder.(Gallery) -> Unit) {
    /** The docs guide page that explains this one ([guideFor]), shown under the title. */
    val guide: String get() = guideFor(id, group)
}

/**
 * `/soulkit`: every SoulKit token, part and component with examples and the code that makes each, plus an example
 * screen composed from them. The visual test of the library (the test client screenshots each page).
 */
internal class Gallery(startPage: String?) : KitScreen(Component.literal("SoulKit")) {
    val page = state(PAGES.indexOfFirst { it.id == startPage }.coerceAtLeast(0))
    val accent = state(0)

    /** The Toggle page's live switches. */
    val live = listOf(state(true), state(true), state(false))

    /** Presses of the Button page's live button. */
    val presses = state(0)

    /** Time the Motion page's demos were last replayed. */
    val motionStart = state(Motion.now())
    private val frameLog = FrameLog { PAGES[page.peek()].id }

    /** The rail's filter text. */
    val filter = state("")

    override fun KitBuilder.build() {
        val p = PAGES[page.value]
        val scale = SoulUi.scale
        center {
            surface(SurfaceStyle.WINDOW, gap = 12) {
                header(scale)
                split(railWidth = 184, filter = { filterField() }, rail = { scope { rail() } }) {
                    scroll {
                        column(gap = 18) {
                            column(gap = 2) {
                                text(p.title, Tokens.Type.PAGE_TITLE)
                                text(p.group, Tokens.Type.DETAIL)
                                text("Guide: " + p.guide, Tokens.Type.SMALL)
                            }.enter(Enter.SLIDE)
                            p.content(this, this@Gallery)
                        }.pad(0, 0, 14, 12)
                    }.key("page-" + p.id).grow()
                }.grow()
            }.pad(22, 22, 22, 14).sized(minOf(1180, width(0.94f)), minOf(700, height(0.92f))).enter(Enter.WINDOW)
        }
    }

    /** The pages whose title, id or group contain the filter (all when it is empty). */
    private fun shown(): List<Int> {
        val q = filter.value.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return PAGES.indices.toList()
        return PAGES.indices.filter { i ->
            val p = PAGES[i]
            p.title.lowercase(Locale.ROOT).contains(q) || p.id.contains(q) || p.group.lowercase(Locale.ROOT).contains(q)
        }
    }

    private fun go(i: Int) {
        if (page.value != i) {
            page.value = i
            tree.replayEntrance()
        }
    }

    private fun KitBuilder.filterField() {
        textField(filter, "Filter pages", icon("search"))
            .onSubmit { shown().firstOrNull()?.let { go(it) } }
            .key("filter")
    }

    private fun width(f: Float): Int = (width / SoulUi.factor() * f).toInt()

    private fun height(f: Float): Int = (height / SoulUi.factor() * f).toInt()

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
        val shown = shown()
        if (shown.isEmpty()) {
            text("No page matches.", Tokens.Type.DETAIL).pad(8, 4, 0, 0)
            return
        }
        var group = ""
        for (i in shown) {
            val p = PAGES[i]
            if (p.group != group) {
                railGroup(p.group, first = group.isEmpty())
                group = p.group
            }
            railItem(p.title, icon(p.icon), i == page.value) { go(i) }.key("nav-" + p.id)
        }
    }

    fun invalidateTree() = tree.invalidate()

    override fun tick() = frameLog.tick(this)

    companion object {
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
                            ClientCommands.literal("slowmo").then(
                                ClientCommands.argument("factor", FloatArgumentType.floatArg(1f, 100f)).executes { ctx ->
                                    Motion.timeScale = FloatArgumentType.getFloat(ctx, "factor")
                                    1
                                },
                            ),
                        )
                        .then(
                            ClientCommands.argument("page", StringArgumentType.word())
                                .suggests { _, b ->
                                    b.suggest("hud")
                                    PAGES.forEach { b.suggest(it.id) }
                                    EXAMPLES.forEach { b.suggest(it.id) }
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

        /** Opens the gallery at [page], or the example with that id (`bento-<ms>` freezes the dashboard's entrance). */
        private fun open(page: String?) {
            val mc = Minecraft.getInstance()
            val frozen = page?.substringAfter("bento-", "")?.toLongOrNull()
            if (page == "hud") {
                com.soulreturns.soulkit.hud.editor.HudEditor.open(null)
                return
            }
            val example = EXAMPLES.firstOrNull { it.id == page }
            mc.execute {
                mc.setScreenAndShow(
                    if (frozen != null) BentoExample(null, frozen) else example?.open?.invoke(null) ?: Gallery(page),
                )
            }
        }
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
