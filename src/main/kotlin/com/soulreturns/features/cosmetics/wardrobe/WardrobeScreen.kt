package com.soulreturns.features.cosmetics.wardrobe

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.api.HypixelNetwork
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.config.gui.Theme
import com.soulreturns.config.gui.render.MsdfFont
import com.soulreturns.config.gui.render.MsdfFonts
import com.soulreturns.config.gui.render.SoulPanel
import com.soulreturns.config.gui.render.SoulText
import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.CosmeticKinds
import com.soulreturns.features.cosmetics.CosmeticSlots
import com.soulreturns.features.cosmetics.Cosmetics
import com.soulreturns.features.cosmetics.CosmeticsSync
import com.soulreturns.features.cosmetics.Loadout
import com.soulreturns.features.cosmetics.name.BadgeGlyphs
import com.soulreturns.features.cosmetics.name.GlintParams
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.ui.SoulUi
import com.soulreturns.ui.screen.SoulScreenBase
import com.soulreturns.ui.screen.SoulTextField
import kotlinx.coroutines.launch
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import com.soulreturns.features.cosmetics.cape.CapeLab
import com.soulreturns.features.cosmetics.cape.CapeSpec
import com.soulreturns.features.cosmetics.cape.ClothKey
import com.soulreturns.features.cosmetics.cape.ClothParams
import com.soulreturns.platform.devaccess.DevAccess
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The cosmetics wardrobe (`/soul cosmetics`, the Show cosmetics card's "Open wardrobe"; spec `mocks/cosmetics-wardrobe/`,
 * design b): the loadout rail on the left, the live preview in the middle, the slot's cosmetics on the right.
 *
 * A click on a cosmetic previews it locally (the preview reads the screen's own [selectedId], never the store, so nothing
 * leaks into the world or to the backend); Equip asks the backend ([CosmeticsSync.equip]) and the screen follows its
 * answer and every realtime change, because it reads the store and the own state fresh each frame.
 */
class WardrobeScreen(private val parent: Screen?) : SoulScreenBase(Component.literal("Cosmetics")) {

    companion object {
        /** Deferred like every `/soul` screen: the chat screen closing after the command would replace it. */
        fun open(parent: Screen? = null, slot: String? = null) {
            val mc = Minecraft.getInstance()
            mc.execute {
                val screen = WardrobeScreen(parent)
                screen.slot = slot
                screen.yaw = screen.defaultYawFor(slot)
                screen.shownYaw = screen.yaw
                mc.setScreenAndShow(screen)
            }
        }

        private fun px(size: Float) = size * MsdfFont.LEGACY_EM

        private const val WIN_W = 1120
        private const val WIN_H = 640
        private const val HEAD_H = 44
        private const val FOOT_H = 34
        private const val PAD_X = 14
        private const val PAD_Y = 12
        private const val GAP = 12
        private const val CARD_H = 52
        private const val CARD_GAP = 8
        private const val TILE_W = 72
        private const val TILE_H = 40
        private const val RAIL_ROW_H = 40
        private const val SCROLL_STEP = 40f
        private const val DEG_PER_PX = 0.8f
        private const val TILT_PER_PX = 0.3f
        private const val TILT_MIN = -10f
        private const val TILT_MAX = 25f
        // The owner's chosen resting view (read off his screen): face a little to the viewer's right, Scatha in view,
        // seen slightly from above.
        private const val DEFAULT_YAW = -26.02f
        private const val DEFAULT_TILT = 9.98f

        private val WINDOW = 0xF0161616.toInt()
        private val EDGE = 0xFF333333.toInt()
        private val BAR = 0xFF111111.toInt()
        private val LINE = 0xFF2A2A2A.toInt()
        private val ROW = 0xFF1B1B1B.toInt()
        private val ROW_ON = 0xFF23324D.toInt()
        private val ICON_BG = 0xFF0F0F0F.toInt()
        private val CARD = 0xFF1E1E1E.toInt()
        private val CARD_HOVER = 0xFF242424.toInt()
        private val CARD_WORN = 0xFF1D2636.toInt()
        private val TILE = 0xFF101010.toInt()
        private val OK = 0xFF55D36B.toInt()
        private val BAD = 0xFFE05252.toInt()
        private val WAIT = 0xFFE0B040.toInt()
        private val LINK = 0xFF6EA8FF.toInt()
        private val CHIP = 0xFF2A2A2A.toInt()
        private val CHIP_TEXT = 0xFFCCCCCC.toInt()
        private val CHIP_ACC = 0x2E3B82F6
        private val CHIP_ACC_RING = 0x803B82F6.toInt()
        private val CHIP_ACC_TEXT = 0xFF9CC2FF.toInt()
        private val BTN_OFF = 0xFF262626.toInt()
        private val BTN_GHOST = 0xFF2A2A2A.toInt()
        private val BANNER = 0x1FE05252
        private val BANNER_RING = 0x73E05252
        private val BANNER_TEXT = 0xFFF0C0C0.toInt()
        private val SAMPLE_BOX = 0x8C000000.toInt()
        private val TAB_ROW = 0x1AFFFFFF
        private val SKY_TOP = 0x27354D
        private val SKY_BOTTOM = 0x3B5270
        private val GRASS_TOP = 0x4A6B3A
        private val GRASS_BOTTOM = 0x3C5A2E
    }

    /** The slot the rail has open (null = the first one). */
    private var slot: String? = null

    /** The cosmetic previewed by a click; local to this screen. */
    private var selectedId: String? = null

    private val search = SoulTextField()
    private var filter = WardrobeModel.FILTER_ALL
    private val listScroll = ScrollState()

    /** Equip requests in flight: slot → the id asked for (null = unequip). */
    private val pending = HashMap<String, String?>()

    /** The last refused change: the card it was asked from and what the backend said. */
    private var failure: Pair<String, String>? = null

    // Preview turntable: the drag sets [yaw]/[tilt] (degrees, 0/0 = facing the viewer head-on, positive tilt = from
    // above), the shown values ease toward them. Opens on the default view.
    private var yaw = DEFAULT_YAW
    private var tilt = DEFAULT_TILT
    private var shownYaw = DEFAULT_YAW
    private var shownTilt = DEFAULT_TILT
    private var easedAt = 0L
    private var turning = false
    private var turned = false
    private var pressDouble = false
    private var pressButton = InputConstants.MOUSE_BUTTON_LEFT
    private var dragX = 0.0
    private var dragY = 0.0

    /** The slot the rail showed last frame: the cape slot turns the default view round to the back. */
    private var shownSlot: String? = null
    private var framed = false

    /** The Cape lab slider being dragged, and each slider's track this frame (Soul px). */
    private var labDrag: ClothKey? = null
    private val trackX0 = IntArray(ClothKey.entries.size)
    private val trackX1 = IntArray(ClothKey.entries.size)
    private var labBase = ClothParams()
    private var labNote: String? = null
    private var labNoteAt = 0L

    /** One frame's data, read fresh every frame so realtime changes show at once. */
    private class Frame(
        val show: Boolean,
        val alpha: Boolean,
        val connected: Boolean,
        val connecting: Boolean,
        val catalog: List<Cosmetic>,
        val owned: Set<String>,
        val worn: Loadout,
        val slots: List<String>,
        val slot: String?,
        val selected: Cosmetic?,
        val look: Map<String, Cosmetic>,
    )

    override fun init() {
        if (CosmeticsSync.active) {
            CosmeticsSync.scheduleMe(0)
            if (Cosmetics.store.catalogEntries().isEmpty()) CosmeticsSync.scheduleCatalog("wardrobe", 0)
        }
    }

    override fun isPauseScreen(): Boolean = parent?.isPauseScreen ?: false

    override fun onClose() {
        // The tuning stays on the own cape; the preview's motion ends with the screen.
        CapeLab.open = false
        CapeLab.start(CapeLab.Motion.IDLE)
        if (parent != null) minecraft?.setScreenAndShow(parent) else super.onClose()
    }

    /** The Cape lab is shown: developer access, the Cape slot open, and the panel opened. */
    private fun labShown(f: Frame): Boolean = CapeLab.open && f.slot == CosmeticSlots.CAPE && f.show && DevAccess.unlocked

    private fun frame(): Frame {
        val show = cfg.cosmetics.enabled
        val alpha = HypixelNetwork.isAlpha
        val active = CosmeticsSync.active
        val state = CosmeticsSync.meState
        val catalog = Cosmetics.store.catalogEntries()
        val owned = CosmeticsSync.owned.toSet()
        val worn = CosmeticsSync.selfUuid()?.let { Cosmetics.store.loadout(it) } ?: emptyMap()
        val slots = WardrobeModel.slots(catalog)
        val open = slot?.takeIf { it in slots } ?: slots.firstOrNull()
        // Off (or on Alpha) the pane shows the plain player: no preview either.
        val selected = if (show && !alpha) selectedId?.let { Cosmetics.store.cosmetic(it) } else null
        // An equip in flight already shows what it puts on (any preview ended with the press).
        val look = WardrobeModel.look(WardrobeModel.wornWithPending(worn, pending), selected, show && !alpha) { Cosmetics.store.cosmetic(it) }
        return Frame(
            show = show,
            alpha = alpha,
            connected = active && state == "ok",
            connecting = show && !alpha && (!active || state == "unknown"),
            catalog = catalog,
            owned = owned,
            worn = worn,
            slots = slots,
            slot = open,
            selected = selected,
            look = look,
        )
    }

    // ---------------------------------------------------------------- render

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        regions.clear()
        scrollTargets.clear()
        val sc = SoulUi.factor()
        val uiW = (width / sc).toInt()
        val uiH = (height / sc).toInt()
        val mx = (mouseX / sc).toInt()
        val my = (mouseY / sc).toInt()
        g.pose().pushMatrix()
        g.pose().scale(sc, sc)

        g.fill(0, 0, uiW, uiH, Theme.DIM)
        val w = min(WIN_W, (uiW * 0.94f).toInt())
        val h = min(WIN_H, (uiH * 0.94f).toInt())
        val x0 = (uiW - w) / 2
        val y0 = (uiH - h) / 2
        val x1 = x0 + w
        val y1 = y0 + h
        panel(g, x0, y0, x1, y1, WINDOW, EDGE, 8f)
        region(x0, y0, x1, y1) {}

        val f = frame()
        // The opening slot can resolve late (catalog still loading): turn to its view once it does.
        val turnTo = framed && f.slot != shownSlot && !turning
        framed = true
        shownSlot = f.slot
        if (turnTo) resetView()
        header(g, mx, my, x0, y0, x1)
        footer(g, mx, my, f, x0, y1 - FOOT_H, x1, y1)

        val bx0 = x0 + PAD_X
        val bx1 = x1 - PAD_X
        val by0 = y0 + HEAD_H + 1 + PAD_Y
        val by1 = y1 - FOOT_H - 1 - PAD_Y
        val inner = bx1 - bx0
        val railW = (inner * 0.18f).toInt().coerceIn(140, 196)
        val rest = inner - railW - GAP * 2
        val pvW = (rest * 0.48f).toInt().coerceIn(200, 420)
        rail(g, mx, my, f, bx0, by0, bx0 + railW, by1)
        val px0 = bx0 + railW + GAP
        preview(g, mx, my, f, px0, by0, px0 + pvW, by1)
        side(g, mx, my, f, px0 + pvW + GAP, by0, bx1, by1)

        drawTooltip(g, uiW, uiH)
        g.pose().popMatrix()
    }

    private fun header(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y0: Int, x1: Int) {
        SoulPanel.slice(g, x0 + 1, y0 + 1, x1 - 1, y0 + HEAD_H + 8, 7f, x0 + 1, y0 + 1, x1 - 1, y0 + HEAD_H, BAR)
        g.fill(x0 + 1, y0 + HEAD_H, x1 - 1, y0 + HEAD_H + 1, LINE)
        val title = px(20f)
        val sub = px(11f)
        val titleW = textWidth("Cosmetics", title, MsdfFonts.menuSemibold)
        val titleTop = y0 + (HEAD_H - (title * 7f / 8f).roundToInt()) / 2
        val baseline = titleTop + title * 7f / 8f
        drawText(g, "Cosmetics", x0 + 16, titleTop, Theme.TEXT, title, MsdfFonts.menuSemibold)
        val closeSize = 20
        val closeX0 = x1 - 12 - closeSize
        val subX = x0 + 16 + titleW + 10
        val subtitle = ellipsize("Wear name effects, badges, capes and companions that every Soul user sees", closeX0 - 12 - subX, sub)
        drawText(g, subtitle, subX, (baseline - sub * 7f / 8f).roundToInt(), Theme.TEXT_DIM, sub)
        val closeY0 = y0 + (HEAD_H - closeSize) / 2
        val hovered = mx in closeX0..closeX0 + closeSize && my in closeY0..closeY0 + closeSize
        if (hovered) roundRect(g, closeX0, closeY0, closeX0 + closeSize, closeY0 + closeSize, Theme.PANEL_HOVER, com.soulreturns.config.gui.render.SoulRenderPipelines.ROUND_SMALL)
        drawIcon(g, "close", closeX0 + 4, closeY0 + 4, closeSize - 8, if (hovered) Theme.TEXT else Theme.TEXT_DIM)
        region(closeX0, closeY0, closeX0 + closeSize, closeY0 + closeSize) { onClose() }
    }

    private fun footer(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, x0: Int, y0: Int, x1: Int, y1: Int) {
        g.fill(x0 + 1, y0, x1 - 1, y0 + 1, LINE)
        SoulPanel.slice(g, x0 + 1, y0 - 8, x1 - 1, y1 - 1, 7f, x0 + 1, y0 + 1, x1 - 1, y1 - 1, BAR)
        val cy = (y0 + y1) / 2
        drawToggle(g, x0 + 16, cy - 8, f.show, w = 30, h = 16) { setShow(!f.show) }
        var x = x0 + 16 + 30 + 8
        drawTextV(g, "Show cosmetics", x, cy - 6, cy + 6, Theme.TEXT, px(11f))
        x += textWidth("Show cosmetics", px(11f)) + 8

        val (status, statusColor, note) = when {
            f.alpha -> Triple("Not available", BAD, "on the Hypixel Alpha network")
            !f.show -> Triple("Off", Theme.TEXT_DIM, "nothing is asked from the backend")
            f.connected -> Triple("Connected", OK, "changes show to other Soul users instantly")
            f.connecting -> Triple("Connecting", WAIT, "asking the Soul backend")
            else -> Triple("Not connected", BAD, "equipping is unavailable")
        }
        val small = px(10f)
        val noteW = textWidth(" · $note", small)
        val statusW = textWidth(status, px(11f))
        val right = x1 - 16
        val sx = right - noteW - statusW
        roundRect(g, sx - 10, cy - 3, sx - 4, cy + 3, statusColor, com.soulreturns.config.gui.render.SoulRenderPipelines.ROUND_PILL)
        drawTextV(g, status, sx, cy - 6, cy + 6, statusColor, px(11f))
        drawTextV(g, " · $note", sx + statusW, cy - 6, cy + 6, Theme.TEXT_DIM, small)

        val hint = ellipsize("Yours and other Soul users' · same switch as Everyday › Camera & view in /soul", sx - 24 - x, small)
        drawTextV(g, hint, x, cy - 6, cy + 6, Theme.TEXT_FAINT, small)
    }

    private fun setShow(on: Boolean) {
        ConfigManager.update { copy(cosmetics = cosmetics.copy(enabled = on)) }
    }

    // ---------------------------------------------------------------- rail

    private fun rail(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, x0: Int, y0: Int, x1: Int, y1: Int) {
        drawText(g, "Your loadout", x0 + 2, y0 + 2, Theme.TEXT_DIM, px(11f))
        var y = y0 + 18
        for (s in f.slots) {
            if (y + RAIL_ROW_H > y1) break
            val on = s == f.slot
            val hovered = mx in x0..x1 && my in y..y + RAIL_ROW_H
            panel(g, x0, y, x1, y + RAIL_ROW_H, if (on) ROW_ON else if (hovered) CARD_HOVER else ROW, 0, 6f)
            if (on) slice(g, x0, y, x1, y + RAIL_ROW_H, 6f, x0, y, x0 + 3, y + RAIL_ROW_H, Theme.ACCENT)
            val ix = x0 + 8
            val iy = y + 6
            panel(g, ix, iy, ix + 28, iy + 28, ICON_BG, 0, SoulPanel.nested(6f, 8f, 5f))
            val wornC = f.look[s].takeIf { f.worn[s] == it?.id } ?: f.worn[s]?.let { Cosmetics.store.cosmetic(it) }?.takeIf { f.show && !f.alpha }
            val iconC = wornC ?: WardrobeModel.entries(f.catalog, s, f.owned).firstOrNull() ?: f.catalog.firstOrNull { it.slot == s }
            if (iconC != null) sample(g, iconC, ix, iy, 28, 28, small = true, dim = wornC == null)
            val tx = ix + 28 + 8
            val (own, listed) = WardrobeModel.counts(f.catalog, s, f.owned)
            val label = CosmeticSlots.label(s)
            drawText(g, label, tx, y + 9, Theme.TEXT, px(11f))
            if (listed > 0) drawText(g, "$own/$listed", tx + textWidth(label, px(11f)) + 4, y + 9, Theme.TEXT_FAINT, px(11f))
            val sub = wornC?.name ?: "Nothing worn"
            drawText(g, ellipsize(sub, x1 - 8 - tx, px(10f)), tx, y + 23, Theme.TEXT_DIM, px(10f))
            region(x0, y, x1, y + RAIL_ROW_H) {
                if (slot != s) {
                    slot = s
                    shownSlot = s
                    listScroll.pos = 0f
                    search.set("")
                    filter = WardrobeModel.FILTER_ALL
                    // A cape is seen from behind, everything else from the front: turn to the slot's view.
                    if (!turning) resetView()
                }
            }
            y += RAIL_ROW_H + 3
        }
    }

    // ---------------------------------------------------------------- preview

    private fun preview(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, x0: Int, y0: Int, x1: Int, y1: Int) {
        val mc = Minecraft.getInstance()
        val player = mc.player
        val name = player?.gameProfile?.name() ?: mc.user.name
        val display: Component = player?.displayName ?: Component.literal(name)
        val glint = GlintParams.of(f.look[CosmeticSlots.NAME_EFFECT])
        val badge = BadgeGlyphs.font(f.look[CosmeticSlots.BADGE])

        // Top bar: what the pane shows, and the way back.
        val top = y0 + 12
        val selected = f.selected
        if (selected != null && WardrobeModel.previewing(f.worn, selected)) {
            var x = chip(g, x0, top, "Previewing ${selected.name}", accent = true) + 8
            val owned = selected.id in f.owned
            if (owned && f.connected) {
                val busy = selected.slot in pending
                x = smallButton(g, mx, my, x, top, if (busy) "Equipping…" else "Equip", primary = !busy, enabled = !busy) {
                    equip(selected.slot, selected.id, selected.id)
                } + 8
            } else {
                val note = if (owned) "not worn" else "preview only, not owned"
                drawTextV(g, note, x, top - 6, top + 6, Theme.TEXT_DIM, px(11f))
                x += textWidth(note, px(11f)) + 8
            }
            val link = "Show what I wear"
            val lw = textWidth(link, px(11f))
            if (x + lw <= x1) {
                val hovered = mx in x1 - lw..x1 && my in top - 7..top + 7
                drawTextV(g, link, x1 - lw, top - 6, top + 6, if (hovered) Theme.ACCENT_LIGHT else LINK, px(11f))
                region(x1 - lw, top - 7, x1, top + 7) { selectedId = null }
            }
        } else {
            chip(g, x0, top, "What other Soul users see on you", accent = false)
        }

        // Samples from the bottom up: tab list (dropped when the pane is short), then chat.
        val k = 1.5f
        val lineH = (9 * k).roundToInt()
        val tabRowH = lineH + 3
        val tabBoxH = 4 + tabRowH * 3 + 4 + 4
        val chatBoxH = lineH + 10
        val labelH = 14
        val stageTop = y0 + 30
        val showTab = y1 - stageTop - (labelH + chatBoxH + 6) - (labelH + tabBoxH + 6) >= 150
        var by = y1
        if (showTab) {
            val boxW = min(x1 - x0, 260)
            by -= tabBoxH
            panel(g, x0, by, x0 + boxW, y1, SAMPLE_BOX, 0, 3f)
            val rows = listOf(
                Component.literal("Minikloon").withStyle(ChatFormatting.GRAY),
                display,
                Component.literal("xMagmaCube").withStyle(ChatFormatting.GRAY),
            )
            var ry = by + 4
            for ((i, row) in rows.withIndex()) {
                g.fill(x0 + 4, ry, x0 + boxW - 4, ry + tabRowH, TAB_ROW)
                val seq = if (i == 1) WardrobeRender.decorated(row, name, glint, badge) else row.visualOrderText
                WardrobeRender.text(g, seq, x0 + 8f, ry + 2f, k)
                ry += tabRowH + 2
            }
            by -= labelH
            drawText(g, "In the tab list", x0, by + 2, Theme.TEXT_DIM, px(10f))
            by -= 6
        }
        by -= chatBoxH
        panel(g, x0, by, x1, by + chatBoxH, SAMPLE_BOX, 0, 3f)
        val chat = Component.empty().append(display).append(Component.literal(": Scatha grind?").withStyle(ChatFormatting.WHITE))
        // As in real chat: ChatBadges puts the badge before the name, ChatLineText adds the glint.
        WardrobeRender.text(g, WardrobeRender.decorated(chat, name, glint, badge), x0 + 6f, by + 5f, k)
        by -= labelH
        drawText(g, "In chat", x0, by + 2, Theme.TEXT_DIM, px(10f))
        by -= 6

        stage(g, mx, my, f, x0, stageTop, x1, by, display, name, glint, badge)
    }

    private fun stage(
        g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, x0: Int, y0: Int, x1: Int, y1: Int,
        display: Component, name: String, glint: GlintParams?, badge: com.soulreturns.features.cosmetics.name.BadgeFont?,
    ) {
        if (y1 - y0 < 40) return
        // The mock's sky-over-grass gradient: thin bands sliced out of the rounded stage, so the corners stay round.
        val horizon = y0 + ((y1 - y0) * 0.58f).toInt()
        bands(g, x0, y0, x1, y1, y0, horizon, SKY_TOP, SKY_BOTTOM)
        bands(g, x0, y0, x1, y1, horizon, y1, GRASS_TOP, GRASS_BOTTOM)
        panel(g, x0, y0, x1, y1, 0, EDGE, 6f)

        val player = Minecraft.getInstance().player
        if (player == null) {
            SoulText.drawCenteredOn(g, "Your preview shows once you are in a world", (x0 + x1) / 2, (y0 + y1) / 2, px(11f), Theme.TEXT_DIM, forceCustom = true)
            return
        }
        ease()
        val h = y1 - y0
        val feet = y1 - max(14, (h * 0.09f).toInt())
        val block = min(h * 0.5f, (x1 - x0) * 0.42f) / 1.8f
        val sc = SoulUi.factor()
        val gx0 = (x0 * sc).roundToInt()
        val gy0 = (y0 * sc).roundToInt()
        val gx1 = (x1 * sc).roundToInt()
        val gy1 = (y1 * sc).roundToInt()
        val cape = f.look[CosmeticSlots.CAPE]
        WardrobeRender.figure(
            g, player, gx0 + 1, gy0 + 1, gx1 - 1, gy1 - 1, block * sc, feet * sc - gy0 - 1, shownYaw, shownTilt,
            WardrobeRender.companion(f.look[CosmeticSlots.COMPANION]), cape,
        )
        // Press anywhere on the stage to turn the player; a double-click returns to the default view.
        region(x0, y0, x1, y1) {
            if (pressButton != InputConstants.MOUSE_BUTTON_LEFT) return@region
            if (pressDouble) {
                resetView()
            } else {
                turning = true
                turned = true
            }
        }
        val lab = labShown(f)
        if (cape != null && !player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.CAPE)) {
            // Vanilla's Skin Customization decides for everyone: no cape part, no cape (Soul's included).
            SoulText.drawCentered(g, "Your Cape skin part is off: nobody sees a cape on you", (x0 + x1) / 2, y1 - 12, px(10f), 0xFFF0C0C0.toInt(), MsdfFonts.menuRegular, forceCustom = true)
        } else if (!turned && !lab) {
            SoulText.drawCentered(g, "Drag to turn", (x0 + x1) / 2, y1 - 12, px(10f), 0x99FFFFFF.toInt(), MsdfFonts.menuRegular, forceCustom = true)
        }
        if (lab) {
            // Motion for the preview's feet only: the cloth shows how it moves without leaving the screen. As many rows
            // as the preview's width needs, the last one at the bottom.
            val size = px(11f)
            var rows = 1
            var rx = x0 + 6
            for (m in CapeLab.Motion.entries) {
                val w = textWidth(m.label, size) + 24
                if (rx + w > x1 - 6 && rx > x0 + 6) { rows++; rx = x0 + 6 }
                rx += w + 4
            }
            var by = y1 - 30 - (rows - 1) * 24
            var bx = x0 + 6
            for (m in CapeLab.Motion.entries) {
                val w = textWidth(m.label, size) + 24
                if (bx + w > x1 - 6 && bx > x0 + 6) { by += 24; bx = x0 + 6 }
                bx = smallButton(g, mx, my, bx, by, m.label, primary = CapeLab.motion == m, enabled = true) { CapeLab.start(m) } + 4
            }
        }
        if (CapeLab.tuning != null && DevAccess.unlocked) {
            val x = chip(g, x0 + 6, y0 + 16, "Local cape tuning active", accent = true) + 6
            smallButton(g, mx, my, x, y0 + 16, "Reset", primary = false, enabled = true) { CapeLab.reset() }
        }
        if (abs(wrap(shownYaw - defaultYaw())) > 0.5f || abs(shownTilt - DEFAULT_TILT) > 0.5f) {
            val bx1 = x1 - 6
            val by0 = y0 + 6
            val hovered = mx in bx1 - 20..bx1 && my in by0..by0 + 20
            panel(g, bx1 - 20, by0, bx1, by0 + 20, if (hovered) 0xE0303030.toInt() else 0xB0161616.toInt(), 0, SoulPanel.nested(6f, 6f, SoulPanel.SMALL))
            drawIcon(g, "refresh", bx1 - 16, by0 + 4, 12, if (hovered) Theme.TEXT else Theme.TEXT_DIM)
            region(bx1 - 20, by0, bx1, by0 + 20) { resetView() }
            if (hovered) tooltip(bx1 - 20, by0, bx1, by0 + 20, listOf("§fReset view", "§7Or double-click the preview"))
        }

        // The nametag other players see above you (vanilla never draws your own), with its badge and glint.
        val tag = WardrobeRender.decorated(display, name, glint, badge)
        // About a quarter block tall as in the world, in half steps so the pixel font stays crisp.
        val k = ((block / 36f * 2f).roundToInt() / 2f).coerceIn(1f, 2f)
        val tw = WardrobeRender.width(tag) * k
        val headTop = feet - 1.85f * block * cos(Math.toRadians(shownTilt.toDouble())).toFloat()
        val ty = headTop - 0.12f * block - 9 * k
        val tx = (x0 + x1) / 2f - tw / 2f
        g.pose().pushMatrix()
        g.pose().translate(tx, ty)
        g.pose().scale(k, k)
        g.fill(-1, -1, WardrobeRender.width(tag) + 1, 9, 0x40000000)
        g.pose().popMatrix()
        WardrobeRender.text(g, tag, tx, ty, k, shadow = false)
    }

    /** Moves the shown angles toward the targets: about 70 ms to close two thirds of the gap, at any frame rate. */
    private fun ease() {
        val now = Util.getMillis()
        val dt = (now - easedAt).coerceIn(0L, 100L)
        easedAt = now
        val a = 1f - exp(-dt / 70f)
        shownYaw += (yaw - shownYaw) * a
        shownTilt += (tilt - shownTilt) * a
        if (!turning && abs(yaw - shownYaw) < 0.01f && abs(yaw) >= 360f) {
            // Keep the numbers small once settled; a whole turn looks the same.
            val turns = (yaw / 360f).toInt() * 360f
            yaw -= turns
            shownYaw -= turns
        }
    }

    /** The resting view of the open slot: capes from behind, everything else from the front. */
    private fun defaultYaw(): Float = defaultYawFor(shownSlot)

    private fun defaultYawFor(slot: String?): Float = if (slot == CosmeticSlots.CAPE) DEFAULT_YAW + 180f else DEFAULT_YAW

    /** Back to the default view, the short way round. */
    private fun resetView() {
        turning = false
        val d = defaultYaw()
        yaw = ((yaw - d) / 360f).roundToInt() * 360f + d
        tilt = DEFAULT_TILT
    }

    /** [deg] in -180..180. */
    private fun wrap(deg: Float): Float = ((deg % 360f) + 540f) % 360f - 180f

    private fun bands(g: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int, from: Int, to: Int, c0: Int, c1: Int) {
        val n = max(1, (to - from) / 6)
        for (i in 0 until n) {
            val a = from + (to - from) * i / n
            val b = from + (to - from) * (i + 1) / n
            val t = (i + 0.5) / n
            slice(g, x0, y0, x1, y1, 6f, x0, a, x1, b, (0xFF shl 24) or lerp(c0, c1, t))
        }
    }

    private fun lerp(a: Int, b: Int, t: Double): Int {
        fun ch(s: Int): Int {
            val x = (a shr s) and 0xFF
            val y = (b shr s) and 0xFF
            return (x + (y - x) * t + 0.5).toInt() shl s
        }
        return ch(16) or ch(8) or ch(0)
    }

    /** A pill chip with its text at ([x], [cy]); returns its right edge. */
    private fun chip(g: GuiGraphicsExtractor, x: Int, cy: Int, text: String, accent: Boolean): Int {
        val size = px(11f)
        val w = textWidth(text, size) + 16
        panel(g, x, cy - 9, x + w, cy + 9, if (accent) CHIP_ACC else CHIP, if (accent) CHIP_ACC_RING else 0, SoulPanel.PILL)
        drawTextV(g, text, x + 8, cy - 6, cy + 6, if (accent) CHIP_ACC_TEXT else CHIP_TEXT, size)
        return x + w
    }

    /** The mock's `.btn` at ([x], [cy]); returns its right edge. [primary] = blue, else ghost; disabled = greyed, no click. */
    private fun smallButton(
        g: GuiGraphicsExtractor, mx: Int, my: Int, x: Int, cy: Int, label: String, primary: Boolean, enabled: Boolean,
        viewport: IntArray? = null, onClick: () -> Unit,
    ): Int {
        val size = px(11f)
        val w = textWidth(label, size) + 24
        val y0 = cy - 10
        val y1 = cy + 10
        val hovered = enabled && mx in x..x + w && my in y0..y1
        val bg = when {
            !enabled -> BTN_OFF
            primary -> if (hovered) Theme.ACCENT else Theme.ACCENT_DIM
            else -> if (hovered) Theme.CONTROL_HOVER else BTN_GHOST
        }
        panel(g, x, y0, x + w, y1, bg, 0, SoulPanel.SMALL)
        SoulText.drawCenteredOn(g, label, x + w / 2, cy, size, if (!enabled) Theme.TEXT_FAINT else if (primary) 0xFFFFFFFF.toInt() else 0xFFDDDDDD.toInt(), forceCustom = true, scissor = currentClip)
        if (enabled) {
            if (viewport != null) clippedRegion(x, y0, x + w, y1, viewport, onClick) else region(x, y0, x + w, y1, onClick)
        }
        return x + w
    }

    // ---------------------------------------------------------------- samples

    /**
     * A small live sample of [c] in the tile [x]..[x]+[w] × [y]..[y]+[h]: a glint on the player's name, the badge image,
     * the companion's heads; [small] = the rail's 28 px icon. [dim] fades it (locked, or nothing worn).
     */
    private fun sample(g: GuiGraphicsExtractor, c: Cosmetic, x: Int, y: Int, w: Int, h: Int, small: Boolean, dim: Boolean) {
        val alpha = if (dim) 0x73 else 0xFF
        val cx = x + w / 2f
        val cy = y + h / 2f
        if (c.kind == CosmeticKinds.NAME_GLINT) {
            val text = if (small) "Aa" else Minecraft.getInstance().player?.gameProfile?.name() ?: Minecraft.getInstance().user.name
            val seq = WardrobeRender.decorated(Component.literal(text), text, GlintParams.of(c), null)
            val tw = WardrobeRender.width(seq).coerceAtLeast(1)
            val k = min(if (small) 1.25f else 1.5f, (w - 8f) / tw)
            textAlpha(g, seq, cx - tw * k / 2f, cy - 4f * k, k, alpha)
            return
        }
        if (c.kind == CosmeticKinds.BADGE) {
            val font = BadgeGlyphs.font(c) ?: return
            val k = if (small) 2f else 3f
            textAlpha(g, WardrobeRender.badgeGlyph(font), cx - 4f * k, cy - 4f * k, k, alpha, shadow = false)
            return
        }
        if (c.kind == CosmeticKinds.CAPE_TEXTURE) {
            // The cape's back face, as everyone behind you sees it.
            val ch = if (small) 24f else 34f
            WardrobeRender.capeBack(g, c, cx - ch * 10f / 32f, cy - ch / 2f, ch, alpha)
            return
        }
        val spec = WardrobeRender.companion(c)
        if (spec != null) {
            val sizes = if (small) floatArrayOf(18f) else floatArrayOf(11f, 13f, 15f, 18f)
            val gap = 1f
            val total = sizes.sum() + gap * (sizes.size - 1)
            var hx = cx - total / 2f
            val now = Util.getMillis()
            for ((i, s) in sizes.withIndex()) {
                // Body segments first, the head last; each bobs on its own phase like the companion's sway.
                val segment = sizes.size - 1 - i
                val turn = (Math.floorMod(now, spec.periodMs).toDouble() / spec.periodMs) * 2 * PI
                val bob = if (small) 0f else (2.5 * sin(turn - segment * spec.phasePerSegment)).toFloat()
                val stack = WardrobeRender.head(if (segment == 0) spec.head else spec.body)
                g.pose().pushMatrix()
                g.pose().translate(hx, cy - s / 2f + bob)
                g.pose().scale(s / 16f, s / 16f)
                g.fakeItem(stack, 0, 0)
                g.pose().popMatrix()
                hx += s + gap
            }
            if (dim) g.fill(x, y, x + w, y + h, 0x8C101010.toInt())
            return
        }
        // A kind this build cannot draw: its slot's initial.
        SoulText.drawCenteredOn(g, CosmeticSlots.label(c.slot).take(1), cx.toInt(), cy.toInt(), px(if (small) 13f else 18f), (alpha shl 24) or 0xAAAAAA, forceCustom = true, scissor = currentClip)
    }

    private fun textAlpha(g: GuiGraphicsExtractor, seq: net.minecraft.util.FormattedCharSequence, x: Float, y: Float, k: Float, alpha: Int, shadow: Boolean = true) {
        g.pose().pushMatrix()
        g.pose().translate(x, y)
        g.pose().scale(k, k)
        g.text(Minecraft.getInstance().font, seq, 0, 0, (alpha shl 24) or 0xFFFFFF, shadow)
        g.pose().popMatrix()
    }

    // ---------------------------------------------------------------- side: the slot's cosmetics

    private fun side(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, x0: Int, y0: Int, x1: Int, y1: Int) {
        if (!f.show) {
            offNote(g, mx, my, x0, y0, x1)
            return
        }
        var y = y0
        if (f.slot == CosmeticSlots.CAPE && DevAccess.unlocked) {
            if (CapeLab.open) {
                lab(g, mx, my, f, x0, y0, x1, y1)
                return
            }
            // The developer's Cape lab, collapsed: the approved screen stays as it is otherwise.
            val label = "Tune"
            val bw = textWidth(label, px(11f)) + 24
            smallButton(g, mx, my, x1 - bw, y + 10, label, primary = false, enabled = true) { CapeLab.open = true }
            y += 28
        }
        val slotId = f.slot
        val all = if (slotId == null) emptyList() else WardrobeModel.entries(f.catalog, slotId, f.owned)
        if (slotId != null && WardrobeModel.showTools(all.size)) {
            y = tools(g, mx, my, f, all, x0, y, x1) + 8
        } else if (search.text.isNotEmpty() || filter != WardrobeModel.FILTER_ALL) {
            search.set("")
            filter = WardrobeModel.FILTER_ALL
        }
        if (!f.connected && !f.connecting) y = banner(g, mx, my, f, x0, y, x1) + 8

        val list = WardrobeModel.filter(all, f.owned, search.text, filter)
        if (all.none { it.id in f.owned }) {
            y = empty(g, f, slotId, x0, y, x1)
            if (list.isNotEmpty()) {
                drawText(g, "You can get", x0 + 2, y + 2, Theme.TEXT_DIM, px(11f))
                y += 18
            }
        } else if (list.isEmpty()) {
            drawTextV(g, "No cosmetic matches.", x0 + 2, y, y + 24, Theme.TEXT_DIM, px(11f))
            return
        }
        if (list.isEmpty()) return
        cards(g, mx, my, f, list, x0, y, x1, y1)
    }

    private fun tools(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, all: List<Cosmetic>, x0: Int, y: Int, x1: Int): Int {
        val h = 22
        val ownedN = all.count { it.id in f.owned }
        val options = listOf(WardrobeModel.FILTER_ALL to "All", WardrobeModel.FILTER_OWNED to "Owned $ownedN", WardrobeModel.FILTER_LOCKED to "Locked")
        val size = px(11f)
        val segW = options.sumOf { textWidth(it.second, size) + 20 } + 2
        val fieldW = min(200, x1 - x0 - segW - 8).coerceAtLeast(60)
        drawTextField(g, x0, y, x0 + fieldW, y + h, search, "Search ${all.size} cosmetics") { listScroll.pos = 0f }
        var sx = x0 + fieldW + 8
        for ((id, label) in options) {
            val w = textWidth(label, size) + 20
            val on = filter == id
            val hovered = mx in sx..sx + w && my in y..y + h
            panel(g, sx, y + 1, sx + w, y + h - 1, if (on) Theme.ACCENT else if (hovered) CARD_HOVER else 0, 0, SoulPanel.SMALL)
            SoulText.drawCenteredOn(g, label, sx + w / 2, y + h / 2, size, if (on) 0xFFFFFFFF.toInt() else 0xFFBBBBBB.toInt(), forceCustom = true)
            region(sx, y, sx + w, y + h) {
                filter = id
                listScroll.pos = 0f
            }
            sx += w + 1
        }
        return y + h
    }

    private fun banner(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, x0: Int, y: Int, x1: Int): Int {
        val size = px(11f)
        val (bold, rest) = when {
            f.alpha -> "Cosmetics are not available on the Hypixel Alpha network." to "Nothing about them is asked or sent there."
            CosmeticsSync.meState == "signed_out" -> "Not signed in to the Soul backend." to
                "Equipping needs it: the backend decides what other players see on you. Showing your last known loadout."
            else -> "Not connected to the Soul backend." to
                "Equipping needs it: the backend decides what other players see on you. Showing your last known loadout."
        }
        val spans = listOf(
            com.soulreturns.ui.screen.RichText.Span(bold, com.soulreturns.ui.screen.RichText.BOLD),
            com.soulreturns.ui.screen.RichText.Span(" $rest", com.soulreturns.ui.screen.RichText.PLAIN),
        )
        val tx0 = x0 + 10
        val tx1 = x1 - 10
        val textH = drawRich(null, spans, tx0, 0, tx1, size, BANNER_TEXT, 14)
        val retry = !f.alpha && CosmeticsSync.active
        val h = 8 + textH + (if (retry) 14 else 0) + 8
        panel(g, x0, y, x1, y + h, BANNER, BANNER_RING, SoulPanel.MEDIUM)
        drawRich(g, spans, tx0, y + 8, tx1, size, BANNER_TEXT, 14)
        if (retry) {
            val ly = y + 8 + textH
            val secs = ((CosmeticsSync.meRetryAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
            val wait = if (secs > 0) "Retrying in $secs s · " else "Retrying · "
            drawTextV(g, wait, tx0, ly, ly + 14, BANNER_TEXT, size)
            val lx = tx0 + textWidth(wait, size)
            val link = "Retry now"
            val lw = textWidth(link, size)
            val hovered = mx in lx..lx + lw && my in ly..ly + 14
            drawTextV(g, link, lx, ly, ly + 14, if (hovered) Theme.ACCENT_LIGHT else LINK, size)
            region(lx, ly, lx + lw, ly + 14) { retryNow() }
        }
        return y + h
    }

    private fun retryNow() {
        if (!CosmeticsSync.active) return
        CosmeticsSync.scheduleMe(0)
        if (Cosmetics.store.catalogEntries().isEmpty()) CosmeticsSync.scheduleCatalog("wardrobe retry", 0)
    }

    /** "No cosmetics yet" (nothing owned at all) or this slot's version of it; returns the bottom. */
    private fun empty(g: GuiGraphicsExtractor, f: Frame, slotId: String?, x0: Int, y: Int, x1: Int): Int {
        val title: String
        val lines: List<String>
        if (f.catalog.isEmpty()) {
            title = if (f.connected || f.connecting) "Loading cosmetics" else "No cosmetics to show"
            lines = listOf(if (f.connected || f.connecting) "Asking the Soul backend what there is." else "The list loads once the Soul backend is reachable.")
        } else if (f.owned.isEmpty()) {
            title = "No cosmetics yet"
            lines = listOf(
                "Cosmetics are granted by the Soul team for now; ones you earn by playing are on the way.",
                "Everything you own shows up here, ready to wear.",
            )
        } else {
            title = "Nothing here yet"
            lines = listOf("You do not own a ${CosmeticSlots.label(slotId ?: "").lowercase()} yet.", "Everything you own shows up here, ready to wear.")
        }
        val size = px(11f)
        val wrapped = lines.flatMap { wrapText(it, x1 - x0 - 36, size) }
        val h = 18 + 20 + wrapped.size * 14 + 18
        panel(g, x0, y, x1, y + h, ROW, 0, SoulPanel.MEDIUM)
        val cx = (x0 + x1) / 2
        SoulText.drawCentered(g, title, cx, y + 18, px(15f), Theme.TEXT, MsdfFonts.menuSemibold, forceCustom = true)
        var ly = y + 18 + 22
        for (line in wrapped) {
            SoulText.drawCentered(g, line, cx, ly, size, 0xFFAAAAAA.toInt(), MsdfFonts.menuRegular, forceCustom = true)
            ly += 14
        }
        return y + h + 10
    }

    private fun offNote(g: GuiGraphicsExtractor, mx: Int, my: Int, x0: Int, y: Int, x1: Int) {
        val size = px(11f)
        val lines = listOf("You see nobody's cosmetics, and nothing is asked from the backend.", "Other Soul users still see what you wear.")
            .flatMap { wrapText(it, x1 - x0 - 36, size) }
        val h = 18 + 22 + lines.size * 14 + 10 + 22 + 18
        panel(g, x0, y, x1, y + h, ROW, 0, SoulPanel.MEDIUM)
        val cx = (x0 + x1) / 2
        SoulText.drawCentered(g, "Cosmetics are off", cx, y + 18, px(15f), Theme.TEXT, MsdfFonts.menuSemibold, forceCustom = true)
        var ly = y + 18 + 22
        for (line in lines) {
            SoulText.drawCentered(g, line, cx, ly, size, 0xFFAAAAAA.toInt(), MsdfFonts.menuRegular, forceCustom = true)
            ly += 14
        }
        val bw = textWidth("Turn on", size) + 24
        smallButton(g, mx, my, cx - bw / 2, ly + 10 + 11, "Turn on", primary = true, enabled = true) { setShow(true) }
    }

    private fun cards(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, list: List<Cosmetic>, x0: Int, y0: Int, x1: Int, y1: Int) {
        if (y1 - y0 < CARD_H / 2) return
        listScroll.view = y1 - y0
        listScroll.content = list.size * (CARD_H + CARD_GAP) - CARD_GAP
        listScroll.clamp()
        val overflow = listScroll.content > listScroll.view
        val cx1 = if (overflow) x1 - 10 else x1
        val viewport = intArrayOf(x0, y0, x1, y1)
        beginClip(g, x0, y0, x1, y1)
        var y = y0 - listScroll.pos.roundToInt()
        for (c in list) {
            if (y + CARD_H >= y0 && y <= y1) card(g, mx, my, f, c, x0, y, cx1, viewport)
            y += CARD_H + CARD_GAP
        }
        endClip(g)
        drawScrollbar(g, mx, my, listScroll, x0, y0, x1, y1)
    }

    private fun card(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, c: Cosmetic, x0: Int, y: Int, x1: Int, viewport: IntArray) {
        val y1 = y + CARD_H
        val owned = c.id in f.owned
        val worn = f.worn[c.slot] == c.id
        val sel = f.selected?.id == c.id
        val hovered = mx in x0..x1 && my in y..y1 && my in viewport[1]..viewport[3]
        val fill = if (worn) CARD_WORN else if (hovered) CARD_HOVER else CARD
        panel(g, x0, y, x1, y1, fill, if (sel) Theme.ACCENT else LINE, SoulPanel.MEDIUM, if (sel) 2f else 1f)
        clippedRegion(x0, y, x1, y1, viewport) {
            selectedId = c.id
            failure = null
        }
        if (hovered) {
            val tip = ArrayList<String>()
            tip += "§f${c.name}"
            tip += if (worn) "§aWearing" else if (owned) "§7Owned" else "§7Not owned"
            if (!owned && !c.unlock.isNullOrBlank()) tip += "§7How to get it: §f${c.unlock}"
            if (c.description.isNotBlank()) tip += "§7${c.description}"
            tip += ""
            tip += if (owned) "§8Click to preview, Equip to wear" else "§8Click to preview"
            tooltip(x0, y, x1, y1, tip, key = "card:${c.id}")
        }

        val tx = x0 + 8
        val ty = y + (CARD_H - TILE_H) / 2
        panel(g, tx, ty, tx + TILE_W, ty + TILE_H, TILE, 0, SoulPanel.nested(6f, 8f, 5f))
        sample(g, c, tx, ty, TILE_W, TILE_H, small = false, dim = !owned)

        // Action on the right.
        val busy = c.slot in pending
        var right = x1 - 10
        if (owned) {
            val label = if (busy && pending[c.slot] == c.id) "Equipping…" else if (busy && worn) "Removing…" else if (worn) "Unequip" else "Equip"
            val enabled = f.connected && !busy
            val bw = textWidth(label, px(11f)) + 24
            right = x1 - 10 - bw
            smallButton(g, mx, my, right, (y + y1) / 2, label, primary = !worn, enabled = enabled, viewport = viewport) {
                if (worn) equip(c.slot, null, c.id) else equip(c.slot, c.id, c.id)
            }
            right -= 8
        }

        val nx = tx + TILE_W + 10
        val maxW = right - nx
        val nameSize = px(12f)
        drawText(g, ellipsize(c.name, maxW, nameSize, MsdfFonts.menuSemibold), nx, y + 14, if (owned) Theme.TEXT else 0x73EEEEEE, nameSize, MsdfFonts.menuSemibold)
        val small = px(10f)
        val fail = failure?.takeIf { it.first == c.id }?.second
        if (fail != null) {
            drawText(g, ellipsize(fail, maxW, small), nx, y + 30, BAD, small)
        } else if (worn) {
            drawText(g, "Wearing", nx, y + 30, OK, small)
        } else if (owned) {
            drawText(g, "Owned", nx, y + 30, Theme.TEXT_DIM, small)
        } else {
            drawIcon(g, "lock", nx, y + 29, 9, Theme.TEXT_DIM)
            drawText(g, ellipsize(c.unlock ?: "Not owned", maxW - 12, small), nx + 12, y + 30, Theme.TEXT_DIM, small)
        }
    }

    // ---------------------------------------------------------------- equip

    /**
     * Asks the backend; the store (and so this screen) changes only with its answer. Pressing ends any preview, in every
     * slot: until the answer the pane shows the item asked for ([pending]), then what is worn. [card] shows a refusal.
     */
    private fun equip(slotId: String, id: String?, card: String) {
        if (slotId in pending) return
        pending[slotId] = id
        selectedId = null
        failure = null
        val mc = Minecraft.getInstance()
        SoulScope.io.launch {
            val outcome = CosmeticsSync.equip(slotId, id)
            mc.execute {
                pending.remove(slotId)
                if (!outcome.ok) {
                    failure = card to outcome.message
                    // A refused or failed change may mean the backend is gone: refresh the connection state.
                    CosmeticsSync.scheduleMe(0)
                }
            }
        }
    }

    // ---------------------------------------------------------------- input

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val sc = SoulUi.factor()
        val target = scrollTargetAt((mouseX / sc).roundToInt(), (mouseY / sc).roundToInt())
        if (target != null) {
            target.state.scrollBy(-scrollY.toFloat() * SCROLL_STEP)
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun mouseClicked(click: net.minecraft.client.input.MouseButtonEvent, doubleClick: Boolean): Boolean {
        pressDouble = doubleClick
        pressButton = click.button()
        dragX = click.x()
        dragY = click.y()
        return super.mouseClicked(click, doubleClick)
    }

    // ---------------------------------------------------------------- Cape lab (developer access)

    /**
     * The Cape lab (rule://cosmetics, "Capes"): one slider per cloth key on the previewed cape's catalog values; the
     * result is [CapeLab.tuning], local to this client, on the preview and the own cape in the world.
     */
    private fun lab(g: GuiGraphicsExtractor, mx: Int, my: Int, f: Frame, x0: Int, y0: Int, x1: Int, y1: Int) {
        val cape = f.look[CosmeticSlots.CAPE]
        labBase = cape?.let { CapeSpec.parse(it.params)?.cloth } ?: ClothParams()
        val cur = CapeLab.tuning ?: labBase
        var y = y0
        drawTextV(g, "Cape lab", x0 + 2, y, y + 20, Theme.TEXT, px(13f))
        var bx = x0 + textWidth("Cape lab", px(13f)) + 14
        bx = smallButton(g, mx, my, bx, y + 10, "Copy params", primary = false, enabled = true) {
            val text = CapeLab.copyText(CapeLab.tuning ?: labBase)
            minecraft?.keyboardHandler?.setClipboard(text)
            note("Copied $text")
        } + 6
        bx = smallButton(g, mx, my, bx, y + 10, "Paste params", primary = false, enabled = true) {
            val parsed = CapeLab.parse(minecraft?.keyboardHandler?.clipboard ?: "")
            if (parsed == null) note("The clipboard holds no cloth params") else {
                CapeLab.tuning = parsed
                note("Pasted $parsed")
            }
        } + 6
        smallButton(g, mx, my, bx, y + 10, "Close", primary = false, enabled = true) {
            CapeLab.open = false
            CapeLab.start(CapeLab.Motion.IDLE)
        }
        y += 26
        val sub = if (cape == null) "No cape in the preview: pick one, or equip one" else
            "${cape.name}: on your own cape, on this client only. Double-click a slider: catalog value."
        drawTextV(g, sub, x0 + 2, y, y + 14, Theme.TEXT_DIM, px(10f))
        y += 18
        val note = labNote
        if (note != null && Util.getMillis() - labNoteAt < 4000L) {
            drawTextV(g, note, x0 + 2, y, y + 14, CHIP_ACC_TEXT, px(10f))
        }
        y += 18
        val rowH = ((y1 - y) / ClothKey.entries.size).coerceIn(18, 26)
        val size = px(11f)
        val labelW = 92
        val valueW = 44
        for (k in ClothKey.entries) {
            val cy = y + rowH / 2
            drawTextV(g, k.label, x0 + 2, cy - 7, cy + 7, Theme.TEXT, size)
            val tx0 = x0 + labelW
            val tx1 = x1 - valueW
            trackX0[k.ordinal] = tx0
            trackX1[k.ordinal] = tx1
            val v = cur[k]
            val t = (v - k.min) / (k.max - k.min)
            val kx = tx0 + ((tx1 - tx0) * t).roundToInt()
            val hovered = mx in tx0 - 4..tx1 + 4 && my in cy - rowH / 2..cy + rowH / 2
            g.fill(tx0, cy - 2, tx1, cy + 2, CHIP)
            g.fill(tx0, cy - 2, kx, cy + 2, if (v != labBase[k]) Theme.ACCENT else Theme.ACCENT_DIM)
            // The catalog's value, so a moved slider shows where it came from.
            val bxk = tx0 + ((tx1 - tx0) * (labBase[k] - k.min) / (k.max - k.min)).roundToInt()
            g.fill(bxk, cy - 5, bxk + 1, cy + 5, 0x99FFFFFF.toInt())
            panel(g, kx - 4, cy - 6, kx + 4, cy + 6, if (hovered || labDrag == k) 0xFFFFFFFF.toInt() else 0xFFD0D0D0.toInt(), 0, SoulPanel.SMALL)
            val text = String.format(java.util.Locale.ROOT, "%.2f", v)
            drawTextV(g, text, x1 - textWidth(text, size), cy - 7, cy + 7, if (v != labBase[k]) Theme.TEXT else Theme.TEXT_DIM, size)
            region(tx0 - 4, cy - rowH / 2, tx1 + 4, cy + rowH / 2) {
                if (pressDouble) {
                    setLab(k, labBase[k])
                } else {
                    labDrag = k
                    dragLab(k, dragX)
                }
            }
            if (hovered && labDrag == null) {
                tooltip(tx0, cy - rowH / 2, tx1, cy + rowH / 2, listOf("§f${k.label} §7(${k.json})", "§7${k.hint}",
                    String.format(java.util.Locale.ROOT, "§8%.2f to %.2f, catalog %.2f", k.min, k.max, labBase[k])), key = "lab:${k.json}")
            }
            y += rowH
        }
    }

    private fun note(text: String) {
        labNote = text
        labNoteAt = Util.getMillis()
    }

    /** Sets [key] from the pointer's raw x (screen pixels), snapped to 0.01. */
    private fun dragLab(key: ClothKey, rawX: Double) {
        val x = rawX / SoulUi.factor()
        val x0 = trackX0[key.ordinal]
        val x1 = trackX1[key.ordinal]
        if (x1 <= x0) return
        val t = ((x - x0) / (x1 - x0)).toFloat().coerceIn(0f, 1f)
        setLab(key, ((key.min + (key.max - key.min) * t) * 100f).roundToInt() / 100f)
    }

    private fun setLab(key: ClothKey, value: Float) {
        CapeLab.tuning = (CapeLab.tuning ?: labBase).with(key, value)
    }

    // Deltas from the pointer's own positions (the ones clicks use), so a drag turns by what the cursor visibly moved.
    // Like a grabbed object: dragging right moves the side facing the viewer to the right, dragging down shows more of
    // the top.
    override fun mouseDragged(click: net.minecraft.client.input.MouseButtonEvent, dx: Double, dy: Double): Boolean {
        labDrag?.let {
            dragLab(it, click.x())
            return true
        }
        if (!turning) return super.mouseDragged(click, dx, dy)
        val sc = SoulUi.factor()
        yaw -= ((click.x() - dragX) / sc).toFloat() * DEG_PER_PX
        tilt = (tilt + ((click.y() - dragY) / sc).toFloat() * TILT_PER_PX).coerceIn(TILT_MIN, TILT_MAX)
        dragX = click.x()
        dragY = click.y()
        return true
    }

    override fun mouseReleased(click: net.minecraft.client.input.MouseButtonEvent): Boolean {
        turning = false
        labDrag = null
        return super.mouseReleased(click)
    }

    /** Every click blurs the search field; a click on the field itself focuses it again through its region. */
    override fun interceptClick(click: net.minecraft.client.input.MouseButtonEvent): Boolean {
        search.focused = false
        return false
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (search.focused) {
            if (event.key() == InputConstants.KEY_ESCAPE) {
                search.focused = false
                return true
            }
            search.keyPressed(event, minecraft?.keyboardHandler)
            listScroll.pos = 0f
            return true
        }
        return super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        if (search.focused) {
            search.charTyped(event)
            listScroll.pos = 0f
            return true
        }
        return super.charTyped(event)
    }
}
