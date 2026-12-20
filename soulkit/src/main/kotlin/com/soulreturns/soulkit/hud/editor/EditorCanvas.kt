package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.hud.HudBox
import com.soulreturns.soulkit.hud.HudTargets
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.render.Shapes
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** HUD preview and its overlay; chrome is in sibling nodes above it, so it only receives uncovered presses. */
internal class EditorCanvas(private val screen: HudEditorScreen) : Node() {
    private class Badge(val id: String, val rect: IntArray, val detach: Boolean) {
        fun contains(x: Float, y: Float): Boolean = x >= rect[0] && x <= rect[2] && y >= rect[1] && y <= rect[3]
    }

    private val badges = ArrayList<Badge>()

    override val hoverable: Boolean get() = false
    override val pressable: Boolean get() = true
    override fun acceptsButton(button: Int): Boolean = true
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(maxW, maxH)
    override fun dynamic(now: Long): Boolean = true

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (screen.free(px, py)) {
            for (i in badges.indices.reversed()) {
                val b = badges[i]
                if (!b.contains(px, py) || (b.detach && button != Keys.MOUSE_LEFT) || (!b.detach && button !in Keys.MOUSE_LEFT..Keys.MOUSE_RIGHT)) continue
                if (b.detach) {
                    screen.select(b.id)
                    screen.askDetach(b.id)
                } else screen.toggleInsp(b.id)
                return false
            }
        }
        screen.tree.setFocus(null, false)
        return screen.canvasDown(px, py, button)
    }

    override fun pointerDrag(px: Float, py: Float) {
        screen.canvasDrag(px, py)
    }

    override fun pointerUp(px: Float, py: Float) {
        screen.canvasUp()
    }

    override fun scroll(dx: Float, dy: Float): Boolean = screen.canvasScroll(screen.tree.pointerX, screen.tree.pointerY, dx, dy)

    override fun drawSelf(d: KitDraw) {
        val ids = screen.visibleIds()
        val selected = screen.sel?.takeIf { it in ids }
        for (id in ids) if (id != selected) drawHud(d, id)
        selected?.let { drawHud(d, it) }
        if (screen.pick != null && !HudEditor.showAll) {
            for (id in ids) {
                if (screen.hud(id)?.let(screen::tabOf) == screen.activeTab) continue
                screen.box(id)?.let { fill(d, it.rect(), 0x90000000.toInt()) }
            }
        }
        if (ids.isEmpty()) {
            val text = "No HUDs enabled in this group. Turn one on in your mod's settings."
            d.text(text, max(4f, (w - d.textWidth(text, Tokens.Type.SMALL)) / 2f), h / 2f, Tokens.Type.SMALL, d.theme.textDim)
        }
        overlay(d, ids, selected)
    }

    private fun drawHud(d: KitDraw, id: String) {
        val box = screen.box(id) ?: return
        screen.hud(id)?.renderAt(d.g, box, true)
    }

    private fun overlay(d: KitDraw, ids: List<String>, selected: String?) {
        val s = screen
        val fx = d.pointerX
        val fy = d.pointerY
        val free = d.hasPointer && s.free(fx, fy)
        val hovered = if (free && s.pick == null) s.hudsAt(fx, fy).firstOrNull() else null
        val drag = s.drag
        if (selected != null && drag == null) {
            val b = s.box(selected)
            val target = b?.info?.target
            val link = s.hud(selected)?.readTransform()?.link
            if (b != null && target != null && link != null) {
                dashed(d, target, 0x8C60A5FA.toInt())
                cue(d, b, target, d.theme.accent)
                HudTargets.hudId(link.target)?.takeIf { it !in ids }?.let {
                    d.text("${s.name(it)} (${s.placeOf(it)}, not shown)", target[0] + 2f, target[1] + 2f, Tokens.Type.SMALL, d.theme.accentLight)
                }
            }
        }
        val now = System.currentTimeMillis()
        s.glowId?.takeIf { now < s.glowUntil }?.let { id ->
            val b = s.box(id)
            val target = b?.info?.target
            if (b != null && target != null) edge(b, target)?.let { e ->
                val alpha = (s.glowUntil - now) / HudEditorScreen.GLOW_MS.toFloat()
                fill(d, floatArrayOf(e[0] - 2f, e[1] - 2f, e[2] + 2f, e[3] + 2f), d.color(HOVER, 0.44f * alpha))
                fill(d, e, d.color(HOVER, alpha))
            }
        }
        if (s.pick != null) {
            for (v in s.layout.vanilla.values) if (!v.hidden) dashed(d, v.rect, 0x6693C5FD)
        }
        for (id in ids) if (id != selected) {
            val b = s.box(id) ?: continue
            outline(d, b, if (id == hovered) HOVER else 0x40FFFFFF)
            if (id == hovered) label(d, b, s.hudLabel(id), HOVER)
        }
        if (s.pick != null && free) s.pickCandidateAt(fx, fy)?.let { p ->
            val b = HudBox(p.rect[0], p.rect[1], p.rect[2] - p.rect[0], p.rect[3] - p.rect[1])
            if (!p.disabled) fill(d, p.rect, d.color(d.theme.accent, 0.1f))
            outline(d, b, if (p.disabled) d.theme.textDim else d.theme.accent)
            label(d, b, p.name + if (p.disabled) " · follows this HUD, cannot link" else "", if (p.disabled) d.theme.textDim else d.theme.accentLight)
        }
        selected?.let { id -> s.box(id)?.let { b ->
            outline(d, b, d.theme.accent)
            label(d, b, s.hudLabel(id), d.theme.accentLight)
            val note = stateNote(b)
            if (note.isNotEmpty()) d.text(note, max(2f, b.x0), min(h - 12f, max(2f, b.y1 + 3f)), Tokens.Type.SMALL, d.theme.stateWarn)
        } }
        badges.clear()
        if (drag == null && s.pick == null) {
            for (id in ids) {
                val b = s.box(id) ?: continue
                if (s.hud(id)?.readTransform()?.link == null || !b.info.linked) continue
                val x = (b.x1.roundToInt() - 5).coerceIn(1, max(1, w - 12))
                val y = (floor(b.y0).toInt() - 5).coerceIn(1, max(1, h - 12))
                val badge = Badge(id, intArrayOf(x, y, x + 11, y + 11), true)
                badges += badge
                val over = free && badge.contains(fx, fy)
                val alpha = if (over || id == selected || id == hovered) 1f else 0.55f
                d.panel(x - 1, y - 1, x + 12, y + 12, 6.5f, d.color(if (over) d.theme.stateDanger else d.theme.accent, alpha))
                d.panel(x, y, x + 11, y + 11, 5.5f, d.color(d.theme.surfacePopup, alpha))
                d.icon(KitIcons["attach"], x + 1.5f, y + 1.5f, 8f, d.color(if (over) d.theme.stateDanger else d.theme.accentLight, alpha))
            }
            if (!s.settings().openOnSelect) for (id in listOfNotNull(selected, hovered).distinct()) {
                val b = s.box(id) ?: continue
                val linked = s.hud(id)?.readTransform()?.link != null && b.info.linked
                val x = (b.x1.roundToInt() - (if (linked) 8 else 2) - 13).coerceIn(1, max(1, w - 14))
                val y = (floor(b.y0).toInt() + if (b.h >= 14f) 2 else -10).coerceIn(1, max(1, h - 9))
                val badge = Badge(id, intArrayOf(x, y, x + 13, y + 8), false)
                badges += badge
                val over = free && badge.contains(fx, fy)
                val open = s.inspOpen && selected == id
                d.panel(x - 1, y - 1, x + 14, y + 9, 4f, if (open) d.theme.accent else d.theme.surfacePopup, if (over) d.theme.textDim else d.theme.borderControl)
                for (i in -1..1) rect(d, x + 6.5f + i * 3.2f - 0.8f, y + 3.2f, x + 6.5f + i * 3.2f + 0.8f, y + 4.8f, d.theme.textStrong)
            }
        }
        if (drag != null) {
            for (gx in drag.guidesX) rect(d, gx - 0.5f, 0f, gx + 0.5f, h.toFloat(), GUIDE)
            for (gy in drag.guidesY) rect(d, 0f, gy - 0.5f, w.toFloat(), gy + 0.5f, GUIDE)
            val lk = drag.link
            val sl = drag.slide
            if (lk != null || (drag.keep && sl != null)) {
                val target = lk?.rect ?: sl!!.target
                val name = if (lk != null) s.targetName(lk.to) else sl!!.name
                val glue = if (lk != null) lk.glue else drag.glue
                dashed(d, target, 0x8C60A5FA.toInt())
                cue(d, drag.box, target, d.theme.accent)
                chip(d, drag.box, (if (drag.keep) "Attached to " else "Attach to ") + name + if (glue == null) "" else if (glue == 1) " · centered" else " · corner", d.theme.accentDim, d.theme.textOnAccent)
            } else if (s.hud(drag.id)?.readTransform()?.link != null) chip(d, drag.box, "Detach", d.theme.surfaceControl, d.theme.textSecondary)
        }
    }

    private fun stateNote(b: HudBox): String {
        val i = b.info
        if (abs(i.clampX) > 0.5f || abs(i.clampY) > 0.5f) return "kept on screen (pushed ${i.pushed().roundToInt()} px)"
        i.hiddenTarget?.let { return "${screen.targetName(it)} hidden: on its screen anchor" }
        if (i.cycle != null) return "link cycle: on its screen anchor"
        if (i.flipped) return "no room on its side: shown on the opposite side"
        return ""
    }

    private fun label(d: KitDraw, b: HudBox, text: String, color: Int) {
        val y = if (b.y0 >= 14f) b.y0 - 14f else b.y1 + 2f
        d.text(text, max(0f, b.x0 - 1f), y, Tokens.Type.SMALL, color)
    }

    private fun chip(d: KitDraw, b: HudBox, text: String, fill: Int, color: Int) {
        val cw = min(w - 4, d.textWidth(text, Tokens.Type.SMALL).roundToInt() + 24)
        val x = b.x0.roundToInt().coerceIn(2, max(2, w - cw - 2))
        val y = if (b.y1 + 20f < h) b.y1.roundToInt() + 4 else max(2, b.y0.roundToInt() - 20)
        d.panel(x, y, x + cw, y + 17, 4f, fill)
        d.icon(KitIcons["attach"], x + 4f, y + 4f, 9f, color)
        d.text(text, x + 17f, y + 2f, Tokens.Type.SMALL, color)
    }

    private fun outline(d: KitDraw, b: HudBox, color: Int) {
        val x0 = floor(b.x0) - 1f
        val y0 = floor(b.y0) - 1f
        val x1 = b.x1.roundToInt() + 1f
        val y1 = b.y1.roundToInt() + 1f
        rect(d, x0, y0, x1, y0 + 1f, color)
        rect(d, x0, y1 - 1f, x1, y1, color)
        rect(d, x0, y0, x0 + 1f, y1, color)
        rect(d, x1 - 1f, y0, x1, y1, color)
    }

    private fun dashed(d: KitDraw, r: FloatArray, color: Int) {
        var x = r[0]
        while (x < r[2]) {
            val end = min(x + 3f, r[2])
            rect(d, x, r[1], end, r[1] + 1f, color)
            rect(d, x, r[3] - 1f, end, r[3], color)
            x += 5f
        }
        var y = r[1]
        while (y < r[3]) {
            val end = min(y + 3f, r[3])
            rect(d, r[0], y, r[0] + 1f, end, color)
            rect(d, r[2] - 1f, y, r[2], end, color)
            y += 5f
        }
    }

    private fun edge(b: HudBox, t: FloatArray): FloatArray? {
        val gx = if (b.x1 <= t[0] + 0.5f) t[0] else if (b.x0 >= t[2] - 0.5f) t[2] else null
        val gy = if (b.y1 <= t[1] + 0.5f) t[1] else if (b.y0 >= t[3] - 0.5f) t[3] else null
        if (gy != null && gx == null) {
            val a = max(b.x0, t[0]); val z = min(b.x1, t[2])
            return if (z > a) floatArrayOf(a, gy - 1f, z, gy + 1f) else null
        }
        if (gx != null && gy == null) {
            val a = max(b.y0, t[1]); val z = min(b.y1, t[3])
            return if (z > a) floatArrayOf(gx - 1f, a, gx + 1f, z) else null
        }
        return null
    }

    private fun cue(d: KitDraw, b: HudBox, t: FloatArray, color: Int) {
        val e = edge(b, t)
        if (e != null) { fill(d, e, color); return }
        val px = ((t[0] + t[2]) / 2f).coerceIn(b.x0, b.x1)
        val py = ((t[1] + t[3]) / 2f).coerceIn(b.y0, b.y1)
        val qx = px.coerceIn(t[0], t[2]); val qy = py.coerceIn(t[1], t[3])
        Shapes(1f / SoulUi.scale).apply { line(px, py, qx, qy, 1.2f, color) }.submit(d.g, d.scissor)
        rect(d, qx - 1.5f, qy - 1.5f, qx + 1.5f, qy + 1.5f, color)
    }

    private fun fill(d: KitDraw, r: FloatArray, color: Int) = rect(d, r[0], r[1], r[2], r[3], color)

    private fun rect(d: KitDraw, x0: Float, y0: Float, x1: Float, y1: Float, color: Int) {
        d.g.fill(floor(x0).toInt(), floor(y0).toInt(), x1.roundToInt(), y1.roundToInt(), color)
    }

    companion object {
        private const val HOVER = 0xFF60A5FA.toInt()
        private const val GUIDE = 0xFFEC4899.toInt()
    }
}
