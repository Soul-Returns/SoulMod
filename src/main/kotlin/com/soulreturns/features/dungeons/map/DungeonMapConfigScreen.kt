package com.soulreturns.features.dungeons.map

import com.soulreturns.config.cfg
import com.soulreturns.config.gui.CHROMA_NOTE
import com.soulreturns.config.gui.model.ColorOption
import com.soulreturns.config.gui.model.ConfigOption
import com.soulreturns.config.gui.model.CycleOption
import com.soulreturns.config.gui.model.ToggleOption
import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

class DungeonMapConfigScreen(private val parent: Screen? = null) : KitScreen(Component.literal("Dungeon Map")) {
    override val minLayoutWidth get() = 940
    override val minLayoutHeight get() = 530

    private val m = DungeonMapConfigModel
    private var seen = cfg.dungeons
    private val settings = state(seen)
    private val refresh = mutableMapOf<ConfigOption, () -> Unit>()
    private val kind = state(DungeonMapPreview.MID_RUN)
    private val turn = state(0.0)

    override fun beforeFrame() {
        val current = cfg.dungeons
        if (seen === current) return
        seen = current
        settings.value = current
        for (update in refresh.values) update()
    }

    override fun onClose() {
        val back = parent
        if (back != null) minecraft?.setScreenAndShow(back) else super.onClose()
    }

    override fun KitBuilder.build() {
        val winW = (tree.width - 24).coerceIn(1, 1024)
        val winH = (tree.height - 24).coerceIn(1, 666)
        center {
            surface(SurfaceStyle.WINDOW, gap = 14) {
                row(gap = 12) {
                    icon(icon("map"), 24, Tokens.Accent.LIGHT)
                    column(gap = 2) {
                        text("Dungeon Map", Tokens.Type.PAGE_TITLE)
                        text("Rooms, secrets and your party in the Catacombs", Tokens.Type.BODY, Tokens.Text.SECONDARY)
                    }.grow()
                    row(gap = 7) {
                        text(m.enabled.label, Tokens.Type.LABEL)
                        scope { toggle(settings.select { it.mapEnabled }, m.enabled.label, m.enabled.set) }
                    }
                    button("Move map", icon("move")) { HudEditor.open(this@DungeonMapConfigScreen) }
                        .tooltip("Drag or resize the map in the HUD editor")
                    iconButton(icon("close"), "Close", spin = true, onClick = ::onClose)
                }
                separator()
                row(gap = 20, align = Align.STRETCH) {
                    column(gap = 10) { preview() }.fixedWidth(winW * 39 / 100)
                    scroll {
                        column(gap = 8) { options() }.pad(4, 4, 14, 6)
                    }.grow()
                }.grow()
            }.pad(18).sized(winW, winH).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.preview() {
        row {
            text("Live preview", Tokens.Type.TITLE)
            spacer()
            scope {
                if (!settings.select { it.mapEnabled }) chip("Map off", Tokens.Tint.AMBER)
            }
        }.fixedHeight(24)
        add(MapPreview()).grow()
        scope {
            segmented(SCENES, kind.value, "Preview scene") { kind.value = it }
        }
        row(gap = 10) {
            text("Turn (°)", Tokens.Type.LABEL)
            slider(turn, -180.0, 180.0, 5.0, "Preview direction", ticks = true).grow().apply {
                showValue = false
                resetValue = 0.0
            }
            scope {
                numberField(turn.value, -180.0, 180.0, 5.0) { turn.value = it }
                    .fixedWidth(88).label("Preview direction in degrees")
            }
        }
        text("Use Move map to drag or resize the map on your HUD.", Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true)
    }

    private fun KitBuilder.options() {
        separator("Rooms")
        switch(m.roomNames)
        switch(m.secrets)
        separator("You")
        scope { markers(SELF, settings.select { it.mapSelfStyle }, true, m::setSelfStyle) }
        separator("Teammates")
        choice(m.teammatesAs)
        scope(gap = 8) {
            if (settings.select { it.mapPlayerHeadsOthers }) {
                scope { markers(LOOK, settings.select { it.mapLookMark }, false, m::setLookMark) }
                switch(m.headsTurn)
            }
        }
        choice(m.names)
        separator("During the run")
        switch(m.hideBoss)
        text(
            "Rooms and secret counts are always shared with teammates who use Soul, even with the map off.",
            Tokens.Type.BODY, Tokens.Text.SECONDARY, wrap = true,
        ).padHV(6, 2)
        collapsible("Advanced", initiallyOpen = false, trailing = {
            text("Sizes, layering, font and colors", Tokens.Type.BODY, Tokens.Text.SECONDARY)
        }) {
            column(gap = 8) { advanced() }
        }
        button("Reset map settings", icon("restart"), ButtonVariant.GHOST) {
            tree.confirm(
                "Reset map settings?",
                "All map settings will return to their defaults. Visibility and placement will stay as they are.",
                confirm = "Reset", danger = true, onConfirm = m::resetAll,
            )
        }.alignSelf(Align.END)
    }

    private fun KitBuilder.advanced() {
        separator("Sizes")
        scope(gap = 6) {
            settings.select { if (it.mapPlayerHeadsOthers) it.mapLookMark else null }
            for (opt in m.sizes) if (opt.visible()) {
                setting(opt, opt.get) { value ->
                    slider(value, opt.min, opt.max, opt.step, opt.label, ticks = true, onChange = opt.set)
                        .key(opt).fixedWidth(162).apply {
                            showValue = false
                            resetValue = opt.default
                        }
                    numberField(value, opt.min, opt.max, opt.step, decimals = 2, onChange = opt.set)
                        .fixedWidth(88).label(opt.label)
                }
            }
        }
        separator("Layering")
        scope(gap = 6) {
            settings.select { it.mapPlayerHeadsOthers }
            for (opt in m.layering) if (opt.visible()) switch(opt)
        }
        separator("Look")
        val font = m.font
        setting(font, font.get) {
            dropdown(font.display, font.labels, font.label) { font.set(font.labels.indexOf(it)) }.key(font)
        }
        switch(m.background, m.backgroundColor)
        switch(m.border, m.borderColor)
        separator("Colors")
        grid(Track.repeat(2), gap = 12, rowGap = 6) {
            for (opt in m.colors) setting(opt, opt.get) { swatch(opt, it) }
        }
    }

    private fun KitBuilder.switch(opt: ToggleOption, color: ColorOption? = null) {
        setting(opt, opt.get) { on ->
            if (on && color != null) {
                val value = observe(color, color.get)
                scope {
                    row(gap = 6) {
                        swatch(color, value.value)
                        reset(color)
                    }
                }
            }
            toggle(on, opt.label, opt.set).key(opt)
        }
    }

    private fun KitBuilder.swatch(opt: ColorOption, value: ChromaColor) {
        colorButton(value, alpha = opt.hasAlpha, note = CHROMA_NOTE, onChange = opt.set).label(opt.label).key(opt)
    }

    private fun KitBuilder.choice(opt: CycleOption) {
        setting(opt, opt.get) { selected -> segmented(opt.labels, selected, opt.label, opt.set).key(opt) }
    }

    // A drag changes the live config every frame. Rebuild only the affected row, not the whole palette.
    private fun <T> observe(opt: ConfigOption, get: () -> T): KitState<T> {
        val value = state(get())
        refresh[opt] = { value.value = get() }
        return value
    }

    private fun <T> KitBuilder.setting(opt: ConfigOption, get: () -> T, control: KitBuilder.(T) -> Unit) {
        val value = observe(opt, get)
        scope {
            listRow(opt.label, opt.description, wrap = true, trailing = {
                row(gap = 6) {
                    control(value.value)
                    reset(opt)
                }
            }).padHV(4, 2)
        }.key(opt)
    }

    private fun KitBuilder.reset(opt: ConfigOption) {
        if (opt.isModified) {
            iconButton(icon("restart"), "Reset ${opt.label} to default") {
                opt.reset()
                tree.requestFocus(opt)
            }.sized(24, 24)
        } else {
            gap(w = 24)
        }
    }

    private fun KitBuilder.markers(choices: List<Marker>, selected: Int, self: Boolean, choose: (Int) -> Unit) {
        grid(Track.repeat(choices.size), gap = 8) {
            for (marker in choices) {
                val active = marker.id == selected
                box(
                    Tokens.Radius.CONTROL, if (active) Tokens.Surface.CONTROL else Tokens.Surface.TILE,
                    if (active) Tokens.Accent.BASE else Tokens.Border.CONTROL,
                    hoverFill = Tokens.Surface.CONTROL_HOVER, hoverRing = Tokens.Accent.LIGHT,
                    horizontal = false, gap = 3,
                ) {
                    add(MarkerPreview(self, marker.id)).fixedHeight(48).alignSelf(Align.STRETCH)
                    row(gap = 4, justify = Justify.CENTER) {
                        if (active) icon(icon("check"), 12, Tokens.Accent.LIGHT)
                        text(marker.title, Tokens.Type.TOOL_TITLE, if (active) Tokens.Accent.LIGHT else Tokens.Text.PRIMARY)
                    }
                    text(marker.detail, Tokens.Type.DETAIL, Tokens.Text.SECONDARY).alignSelf(Align.CENTER)
                }.pad(8).key(marker.id).label("${marker.title}, ${marker.detail}" + if (active) ", selected" else "")
                    .onClick { choose(marker.id) }
            }
        }
    }

    private inner class MapPreview : Node() {
        private var scene: DungeonMapHud.MapScene? = null
        private var sceneKind = -1
        private var sceneTurn = Double.NaN

        override fun dynamic(now: Long) = true

        override fun drawSelf(d: KitDraw) {
            val k = kind.peek()
            val degrees = turn.peek()
            if (sceneKind != k || sceneTurn != degrees) {
                scene = DungeonMapPreview.build(minecraft?.player?.gameProfile?.name, k, Math.toRadians(degrees).toFloat())
                sceneKind = k
                sceneTurn = degrees
            }
            d.surface(
                x, y, x + w, y + h, Tokens.Radius.TILE, Tokens.Surface.FIELD, Tokens.Border.TILE,
                tint = Tokens.Tint.BLUE, light = 0.4f, lightX = w * 0.5f, lightY = h * 0.4f,
            )
            val side = minOf(w, h) * 0.89f
            DungeonMapHud.renderPreview(d.g, checkNotNull(scene), x + (w - side) / 2f, y + (h - side) / 2f, side / DungeonMapHud.SIZE)
        }
    }

    private class MarkerPreview(private val self: Boolean, private val style: Int) : Node() {
        private var drawn = cfg.dungeons

        override fun dynamic(now: Long) = !self || drawn !== cfg.dungeons || drawn.colors.markerSelf.chroma ||
            (style == DungeonMapHud.SELF_BEACON && !Motion.reduced)

        override fun drawSelf(d: KitDraw) {
            drawn = cfg.dungeons
            // Leave room for the expanding beacon at the largest arrow scale.
            val scale = minOf(w.toFloat() / DungeonMapHud.SAMPLE_W, h.toFloat() / (DungeonMapHud.SAMPLE_H + 8))
            val pose = d.g.pose()
            pose.pushMatrix()
            pose.translate(x + w * 0.5f, y + h * 0.5f)
            pose.scale(scale, scale)
            DungeonMapHud.drawSample(d.g, self, style, d.scissor)
            pose.popMatrix()
        }
    }

    private class Marker(val id: Int, val title: String, val detail: String)

    private companion object {
        val SCENES = listOf("Mid-run", "Early", "Leap hover")
        val SELF = listOf(
            Marker(DungeonMapHud.SELF_ARROW, "Arrow", "Plain"),
            Marker(DungeonMapHud.SELF_OUTLINED, "Outlined", "High contrast"),
            Marker(DungeonMapHud.SELF_GLOW, "Glow", "Soft highlight"),
            Marker(DungeonMapHud.SELF_BEACON, "Beacon", "Pulses"),
        )
        val LOOK = listOf(
            Marker(DungeonMapHud.LOOK_POINTER, "Pointer", "Easiest to read"),
            Marker(DungeonMapHud.LOOK_NOTCH, "Notch", "Quiet"),
            Marker(DungeonMapHud.LOOK_CONE, "View cone", "Biggest"),
        )
    }
}
