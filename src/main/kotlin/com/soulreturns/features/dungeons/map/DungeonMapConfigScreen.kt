package com.soulreturns.features.dungeons.map

import com.soulreturns.config.cfg
import com.soulreturns.config.gui.ConfigScreenBase
import com.soulreturns.config.gui.Theme
import com.soulreturns.config.gui.model.ColorOption
import com.soulreturns.config.gui.model.ConfigOption
import com.soulreturns.config.gui.model.CycleOption
import com.soulreturns.config.gui.model.SliderOption
import com.soulreturns.config.gui.model.ToggleOption
import com.soulreturns.config.gui.render.MsdfFont
import com.soulreturns.config.gui.render.MsdfFonts
import com.soulreturns.config.gui.render.Shapes
import com.soulreturns.config.gui.render.SoulPanel
import com.soulreturns.config.gui.render.SoulText
import com.soulreturns.ui.SoulUi
import com.soulreturns.ui.hud.movable.HudMoveScreen
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The dungeon map's settings window (spec `mocks/dungeon-map/`, Settings screen scene), opened from the Dungeon map
 * card, the map HUD's cog and `/soul map`. Header with the map switch and Move map; a live preview on the left (scene
 * picker and a Turn slider that turns everyone, to check the look marks); on the right the simple settings (Rooms,
 * You, Teammates, During the run) and everything else tucked into Advanced. Every change shows in the preview at once.
 */
class DungeonMapConfigScreen(
    private val parent: Screen? = null,
) : ConfigScreenBase(Component.literal("Dungeon Map")) {
    private companion object {
        const val CARD_W = 940
        const val CARD_H = 600
        const val PAD_X = 20
        const val PAD_Y = 18
        const val HEADER_H = 36
        const val HEADER_GAP = 16
        const val PREVIEW = 372
        const val COL_GAP = 24
        const val ROW_H = 32
        const val SEC_PAD_X = 12
        const val SEC_PAD_Y = 8
        const val SEC_GAP = 6
        const val SEC_HEAD_H = 18
        const val TILE_GAP = 8
        const val TILE_H = 110
        const val SCROLL_STEP = 24
        const val MAP_SCALE = 2.6f

        /** A picture tile's marker: the 42×28 sample box drawn 96 px wide. */
        const val SAMPLE_SCALE = 96f / DungeonMapHud.SAMPLE_W
        const val FAINT = 0xFF7C7C86.toInt()
        const val SUBTLE = 0xFFC8C8D0.toInt()
        const val PREVIEW_BG = 0xFF15161B.toInt()
        const val PREVIEW_GLOW = 0xFF2A2D36.toInt()
        const val TILE_ON = 0x243B82F6
        const val TILE_OFF = 0x09FFFFFF
        const val TILE_HOVER = 0x12FFFFFF
        const val TILE_RING = 0x12FFFFFF
        const val TILE_RING_HOVER = 0x24FFFFFF
        const val OFF_SCRIM = 0x8C1A1A1A.toInt()
        const val NOTE = "Rooms and secret counts are always shared with teammates who use Soul, even with the map off."
        const val HINT = "Every change shows here at once. Drag the map on screen with "
    }

    override val rowDescriptions: Boolean = true

    private val m = DungeonMapConfigModel
    private val fTitleBig = 18f * MsdfFont.LEGACY_EM
    private val fLabel = 12f * MsdfFont.LEGACY_EM

    private var previewKind = DungeonMapPreview.MID_RUN
    private var turnDeg = 0.0
    private var advancedOpen = false
    private val list = ScrollState()
    private var listViewport = intArrayOf(0, 0, 0, 0)

    private var scene: DungeonMapHud.MapScene? = null
    private var sceneKind = -1
    private var sceneTurn = Double.NaN

    private val previewOption = CycleOption(
        "Preview", null, { previewKind }, { previewKind = it }, listOf("Mid-run", "Early", "Leap hover"), DungeonMapPreview.MID_RUN,
    )
    private val turnOption = SliderOption("Turn", null, { turnDeg }, { turnDeg = it }, 0.0, -180.0, 180.0, step = 5.0)

    // ---------------------------------------------------------------- list content

    /** One block of a section's body: its height at a content width, and how it draws. */
    private abstract inner class Item {
        open fun shown(): Boolean = true

        abstract fun height(x0: Int, x1: Int): Int

        abstract fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int)
    }

    /** A standard option row (label + hint left, control right); [x0]..[x1] is the section's content box. */
    private open inner class Row(val opt: ConfigOption) : Item() {
        override fun shown(): Boolean = opt.visible()

        override fun height(x0: Int, x1: Int): Int = optionRowHeight(opt, x0 - 8, x1 + 6, ROW_H)

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) =
            drawOptionRow(g, mx, my, x0 - 8, y, x1 + 6, y + h, opt, listViewport[1], listViewport[3])
    }

    /** A switch with its color swatch beside it while on (Background, Border). */
    private inner class SwatchRow(private val toggle: ToggleOption, private val color: ColorOption) : Row(toggle) {
        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            super.draw(g, mx, my, x0, y, x1, h)
            if (!toggle.get()) return
            val cy = y + h / 2
            val sx1 = x1 - resetW - 6 - toggleW - 8
            val sx0 = sx1 - 26
            drawSwatch(g, sx0, cy - 8, sx1, cy + 8, color.get().effective(), color.hasAlpha)
            clippedRegion(sx0, cy - 8, sx1, cy + 8, listViewport) { openColorPicker(color, sx0, cy - 8, sx1, cy + 8) }
        }
    }

    /** Picture tiles: one marker each, drawn by the map itself with that option applied. */
    private inner class Tiles(
        private val self: Boolean,
        private val choices: List<Triple<Int, String, String>>,
        private val top: Int,
        private val visibleIf: () -> Boolean = { true },
    ) : Item() {
        override fun shown(): Boolean = visibleIf()

        override fun height(x0: Int, x1: Int): Int = top + TILE_H + 4

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            val n = choices.size
            val w = (x1 - x0 - (n - 1) * TILE_GAP) / n.toFloat()
            val current = if (self) cfg.dungeons.mapSelfStyle else cfg.dungeons.mapLookMark
            for ((i, c) in choices.withIndex()) {
                val tx0 = (x0 + i * (w + TILE_GAP)).roundToInt()
                val tx1 = (x0 + i * (w + TILE_GAP) + w).roundToInt()
                val ty0 = y + top
                drawTile(g, mx, my, tx0, ty0, tx1, ty0 + TILE_H, c.first == current, c.second, c.third, self, c.first)
            }
        }
    }

    /** A dim note in caption size. */
    private inner class Note(private val text: String) : Item() {
        override fun height(x0: Int, x1: Int): Int = 6 + wrapText(text, x1 - x0, fCaption).size * 15 + 2

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            for ((i, line) in wrapText(text, x1 - x0, fCaption).withIndex()) drawTextV(g, line, x0, y + 6 + i * 15, y + 6 + (i + 1) * 15, FAINT, fCaption)
        }
    }

    /** A small uppercase sub-header inside Advanced. */
    private inner class Sub(private val title: String) : Item() {
        override fun height(x0: Int, x1: Int): Int = 12 + 14 + 4

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            val text = title.uppercase()
            val tracking = 0.06f * fBody
            val w = SoulText.widthTracked(text, fBody, MsdfFonts.menuRegular, tracking)
            SoulText.drawCenteredTracked(g, text, x0 + (w / 2f).roundToInt(), y + 12 + 7, fBody, FAINT, MsdfFonts.menuRegular, tracking, shadow = false, scissor = currentClip)
        }
    }

    /** Color rows two to a line. */
    private inner class Grid(private val opts: List<ColorOption>) : Item() {
        private fun colW(x0: Int, x1: Int) = (x1 - x0 - 18) / 2

        private fun rowH(i: Int, x0: Int, x1: Int): Int {
            val cw = colW(x0, x1)
            val a = optionRowHeight(opts[i], x0 - 8, x0 + cw + 6, ROW_H)
            val b = opts.getOrNull(i + 1)?.let { optionRowHeight(it, x1 - cw - 8, x1 + 6, ROW_H) } ?: 0
            return max(a, b)
        }

        override fun height(x0: Int, x1: Int): Int = (opts.indices step 2).sumOf { rowH(it, x0, x1) }

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            val cw = colW(x0, x1)
            var ry = y
            for (i in opts.indices step 2) {
                val rh = rowH(i, x0, x1)
                drawOptionRow(g, mx, my, x0 - 8, ry, x0 + cw + 6, ry + rh, opts[i], listViewport[1], listViewport[3])
                opts.getOrNull(i + 1)?.let { drawOptionRow(g, mx, my, x1 - cw - 8, ry, x1 + 6, ry + rh, it, listViewport[1], listViewport[3]) }
                ry += rh
            }
        }
    }

    private inner class ResetButton : Item() {
        override fun height(x0: Int, x1: Int): Int = 12 + 18 + 4

        override fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int, h: Int) {
            val label = "Reset map settings"
            val bw = textWidth(label, fBody) + 24
            clippedButton(g, mx, my, x1 - bw, y + 12, x1, y + 30, label, listViewport) {
                showConfirm("Reset map settings?", "Every map setting goes back to its default. The map stays on and where you put it.", "Reset") { m.resetAll() }
            }
        }
    }

    private class Section(val title: String, val items: List<Item>, val collapsible: Boolean = false, val summary: String? = null)

    private val sections: List<Section> by lazy {
        val heads = { cfg.dungeons.mapPlayerHeadsOthers }
        listOf(
            Section("Rooms", listOf(Row(m.roomNames), Row(m.secrets))),
            Section(
                "You",
                listOf(
                    Tiles(
                        self = true, top = 2,
                        choices = listOf(
                            Triple(DungeonMapHud.SELF_ARROW, "Arrow", "Plain"),
                            Triple(DungeonMapHud.SELF_OUTLINED, "Outlined", "Clear on any room"),
                            Triple(DungeonMapHud.SELF_GLOW, "Glow", "Soft highlight"),
                            Triple(DungeonMapHud.SELF_BEACON, "Beacon", "Pulses"),
                        ),
                    ),
                ),
            ),
            Section(
                "Teammates",
                listOf(
                    Row(m.teammatesAs),
                    Tiles(
                        self = false, top = 6, visibleIf = heads,
                        choices = listOf(
                            Triple(DungeonMapHud.LOOK_POINTER, "Pointer", "Easiest to read"),
                            Triple(DungeonMapHud.LOOK_NOTCH, "Notch", "Quiet"),
                            Triple(DungeonMapHud.LOOK_CONE, "View cone", "Biggest"),
                        ),
                    ),
                    Row(m.headsTurn),
                    Row(m.names),
                ),
            ),
            Section("During the run", listOf(Row(m.hideBoss), Note(NOTE))),
            Section(
                "Advanced",
                listOf(Sub("Sizes")) + m.sizes.map { Row(it) } +
                    Sub("Layering") + m.layering.map { Row(it) } +
                    listOf(Sub("Look"), Row(m.font), SwatchRow(m.background, m.backgroundColor), SwatchRow(m.border, m.borderColor)) +
                    listOf(Sub("Colors"), Grid(m.colors), ResetButton()),
                collapsible = true, summary = "Sizes, layering, font, colors",
            ),
        )
    }

    // ---------------------------------------------------------------- frame

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        regions.clear()
        scrollTargets.clear()
        val s = SoulUi.factor()
        val uiW = (width / s).toInt()
        val uiH = (height / s).toInt()
        val mx = (mouseX / s).toInt()
        val my = (mouseY / s).toInt()

        g.pose().pushMatrix()
        g.pose().scale(s, s)
        g.fill(0, 0, uiW, uiH, Theme.DIM)

        val w = min(CARD_W, uiW - 16)
        val h = min(CARD_H, uiH - 16)
        val x0 = (uiW - w) / 2
        val y0 = (uiH - h) / 2
        val x1 = x0 + w
        val y1 = y0 + h
        panel(g, x0 - 1, y0 - 1, x1 + 1, y1 + 1, Theme.PANEL, Theme.FIELD_BORDER, SoulPanel.outer(SoulPanel.MEDIUM, 1f))

        val top = y0 + PAD_Y + HEADER_H + HEADER_GAP
        val bottom = y1 - PAD_Y
        // The preview keeps its controls and hint below it; it gives way first when the window is small.
        val pw = min(PREVIEW, min(bottom - top - 66, ((w - 2 * PAD_X - COL_GAP) * 0.45f).toInt())).coerceAtLeast(120)
        drawPreview(g, mx, my, x0 + PAD_X, top, pw)
        drawList(g, mx, my, x0 + PAD_X + pw + COL_GAP, top, x1 - PAD_X, bottom)
        // After the list, so a row scrolled half out under the header never takes the header's clicks.
        drawHeader(g, mx, my, x0 + PAD_X, y0 + PAD_Y, x1 - PAD_X)

        drawColorPicker(g, uiW, uiH, mx, my)
        drawDropdown(g, uiW, uiH, mx, my)
        drawAlertModal(g, uiW, uiH, mx, my)
        g.pose().popMatrix()
    }

    private fun drawHeader(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y0: Int, x1: Int) {
        drawText(g, "Dungeon Map", x0, y0 + 2, 0xFFFFFFFF.toInt(), fTitleBig, MsdfFonts.menuSemibold)
        drawText(g, "Soul's Catacombs map: rooms, secrets and your party at a glance", x0, y0 + 24, FAINT, fBody)

        val cy = y0 + HEADER_H / 2
        val closeX0 = x1 - 16
        val overClose = mx in closeX0 - 2..x1 + 2 && my in cy - 10..cy + 10
        drawIcon(g, "close", closeX0, cy - 8, 16, if (overClose) Theme.TEXT else FAINT)
        region(closeX0 - 2, cy - 10, x1 + 2, cy + 10) { onClose() }

        val moveLabel = "Move map"
        val bx1 = closeX0 - 14
        val bx0 = bx1 - (textWidth(moveLabel, fBody) + 24)
        drawButton(g, mx, my, bx0, cy - 9, bx1, cy + 9, moveLabel) {
            commit()
            minecraft?.setScreenAndShow(HudMoveScreen(this))
        }

        val tx0 = bx0 - 14 - toggleW
        drawToggle(g, tx0, cy - toggleH / 2, m.enabled.get()) { m.enabled.toggle() }
        val label = "Show map"
        drawTextV(g, label, tx0 - 8 - textWidth(label, fLabel), cy - 8, cy + 8, SUBTLE, fLabel)
    }

    private fun previewScene(): DungeonMapHud.MapScene {
        val cached = scene
        if (cached != null && sceneKind == previewKind && sceneTurn == turnDeg) return cached
        val built = DungeonMapPreview.build(minecraft?.player?.gameProfile?.name, previewKind, Math.toRadians(turnDeg).toFloat())
        scene = built
        sceneKind = previewKind
        sceneTurn = turnDeg
        return built
    }

    private fun drawPreview(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y0: Int, pw: Int) {
        val x1 = x0 + pw
        val y1 = y0 + pw
        panel(g, x0, y0, x1, y1, PREVIEW_BG, 0, 8f)
        // A soft light behind the map (the mock's radial gradient), kept inside the box.
        beginClip(g, x0, y0, x1, y1)
        Shapes(1f / SoulUi.scale).also { it.glow(x0 + pw / 2f, y0 + pw * 0.4f, pw * 0.78f, PREVIEW_GLOW) }.submit(g, currentClip)
        endClip(g)
        val scale = pw / PREVIEW.toFloat() * MAP_SCALE
        val drawn = DungeonMapHud.SIZE * scale
        DungeonMapHud.renderPreview(g, previewScene(), x0 + (pw - drawn) / 2f, y0 + (pw - drawn) / 2f, scale)

        val cy = y1 + 10 + 9
        drawSegmented(g, mx, my, x0, cy - 9, cy + 9, previewOption)
        val trackX1 = x1 - 6
        val trackX0 = trackX1 - 90
        drawSlider(g, trackX0, cy, trackX1, turnOption)
        val readout = textWidth("-180", fBody) + 4
        val turnLabel = "Turn"
        drawTextV(g, turnLabel, trackX0 - 6 - readout - 8 - textWidth(turnLabel, fBody), cy - 7, cy + 7, Theme.TEXT_DIM, fBody)

        val hy = cy + 9 + 14
        val full = HINT + "Move map."
        if (textWidth(full, fBody) <= pw) {
            drawText(g, HINT, x0, hy, FAINT, fBody)
            val bx = x0 + textWidth(HINT, fBody)
            drawText(g, "Move map", bx, hy, 0xFFAAAAAA.toInt(), fBody, MsdfFonts.menuSemibold)
            drawText(g, ".", bx + textWidth("Move map", fBody, MsdfFonts.menuSemibold), hy, FAINT, fBody)
        } else {
            for ((i, line) in wrapText(full, pw, fBody).withIndex()) drawText(g, line, x0, hy + i * 15, FAINT, fBody)
        }
    }

    private fun drawList(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        listViewport = intArrayOf(x0, y0, x1, y1)
        list.view = y1 - y0
        list.clamp()
        beginClip(g, x0, y0, x1, y1)
        val cardX1 = x1 - 8 // room for the scrollbar
        var y = y0 - list.pos.roundToInt()
        for ((i, sec) in sections.withIndex()) {
            if (i > 0) y += SEC_GAP
            y = drawSection(g, mx, my, sec, x0, y, cardX1)
        }
        list.content = y + list.pos.roundToInt() - y0
        if (!m.enabled.get()) g.fill(x0, y0, x1, y1, OFF_SCRIM)
        endClip(g)
        drawScrollbar(g, mx, my, list, x0, y0, x1, y1)
    }

    /** One section card from [y]; returns its bottom. */
    private fun drawSection(g: GuiGraphicsExtractor, mx: Int, my: Int, sec: Section, x0: Int, y: Int, x1: Int): Int {
        val cx0 = x0 + SEC_PAD_X
        val cx1 = x1 - SEC_PAD_X
        val open = !sec.collapsible || advancedOpen
        val items = if (open) sec.items.filter { it.shown() } else emptyList()
        val heights = items.map { it.height(cx0, cx1) }
        val bodyH = if (open) 4 + heights.sum() else 0
        val bottom = y + SEC_PAD_Y + SEC_HEAD_H + bodyH + SEC_PAD_Y
        val vp = listViewport
        if (bottom <= vp[1] || y >= vp[3]) return bottom

        panel(g, x0, y, x1, bottom, Theme.SECTION, 0, SoulPanel.MEDIUM)
        val hy0 = y + SEC_PAD_Y
        val hy1 = hy0 + SEC_HEAD_H
        var tx = cx0
        if (sec.collapsible) {
            if (advancedOpen) caret(g, cx0 + 2, (hy0 + hy1) / 2 - 1) else caretRight(g, cx0 + 2, (hy0 + hy1) / 2, Theme.TEXT_DIM)
            tx += 10
            sec.summary?.let { drawTextV(g, it, cx1 - textWidth(it, fBody), hy0, hy1, Theme.TEXT_DIM, fBody) }
            clippedRegion(x0, y, x1, hy1 + 2, vp) { advancedOpen = !advancedOpen }
        }
        drawTextV(g, sec.title, tx, hy0, hy1, Theme.TEXT, fHeading, MsdfFonts.menuSemibold)

        var iy = hy1 + 4
        for ((i, item) in items.withIndex()) {
            val h = heights[i]
            if (iy + h > vp[1] && iy < vp[3]) item.draw(g, mx, my, cx0, iy, cx1, h)
            iy += h
        }
        return bottom
    }

    private fun drawTile(
        g: GuiGraphicsExtractor,
        mx: Int,
        my: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        on: Boolean,
        label: String,
        hint: String,
        self: Boolean,
        style: Int,
    ) {
        val vp = listViewport
        val hover = !on && mx in x0..x1 && my in y0..y1 && my in vp[1]..vp[3]
        val fill = if (on) TILE_ON else if (hover) TILE_HOVER else TILE_OFF
        val ring = if (on) Theme.ACCENT else if (hover) TILE_RING_HOVER else TILE_RING
        panel(g, x0, y0, x1, y1, fill, ring, SoulPanel.MEDIUM, if (on) 1.5f else 1f)
        val cx = (x0 + x1) / 2
        g.pose().pushMatrix()
        g.pose().translate(cx.toFloat(), y0 + 8 + 32f)
        g.pose().scale(SAMPLE_SCALE, SAMPLE_SCALE)
        DungeonMapHud.drawSample(g, self, style)
        g.pose().popMatrix()
        drawTextCentered(g, label, cx, y0 + 8 + 64 + 4, if (on) 0xFFFFFFFF.toInt() else SUBTLE, fLabel)
        drawTextCentered(g, hint, cx, y0 + 8 + 64 + 4 + 16, FAINT, fCaption)
        clippedRegion(x0, y0, x1, y1, vp) { if (self) m.setSelfStyle(style) else m.setLookMark(style) }
    }

    // ---------------------------------------------------------------- input

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val s = SoulUi.factor()
        val target = scrollTargetAt((mouseX / s).roundToInt(), (mouseY / s).roundToInt())
        if (target != null) {
            target.state.scrollBy(-scrollY.toFloat() * SCROLL_STEP)
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun onClose() {
        commit()
        val target = parent
        if (target != null) minecraft?.setScreenAndShow(target) else super.onClose()
    }
}
