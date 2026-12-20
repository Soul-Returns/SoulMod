package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.hud.HudBox
import com.soulreturns.soulkit.hud.HudTargets
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.RoundRectRenderState
import com.soulreturns.soulkit.render.Shapes
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.render.SoulRenderPipelines
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.KitText
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Wrap
import net.minecraft.client.gui.render.TextureSetup
import org.joml.Matrix3x2f
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** HUD preview and its overlay; chrome is in sibling nodes above it, so it only receives uncovered presses. */
internal class EditorCanvas(private val screen: HudEditorScreen) : Node() {
    private class Badge(val id: String, val rect: IntArray) {
        fun contains(x: Float, y: Float): Boolean = x >= rect[0] && x <= rect[2] && y >= rect[1] && y <= rect[3]
    }

    private val badges = ArrayList<Badge>()

    override val hoverable: Boolean get() = false
    override val pressable: Boolean get() = true
    override fun acceptsButton(button: Int): Boolean = true
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(maxW, maxH)
    override fun dynamic(now: Long): Boolean = true

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button == Keys.MOUSE_LEFT && screen.free(px, py)) {
            for (i in badges.indices.reversed()) {
                val b = badges[i]
                if (!b.contains(px, py)) continue
                screen.select(b.id)
                screen.askDetach(b.id)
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
            caption(d, text, (w - d.textWidth(text, Tokens.Type.SMALL)) / 2f, h / 2f, d.theme.textSecondary)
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
                dashed(d, target, d.theme.accentLight)
                cue(d, b, target, d.theme.accent)
                HudTargets.hudId(link.target)?.takeIf { it !in ids }?.let {
                    caption(d, "${s.name(it)} (${s.placeOf(it)}, not shown)", target[0], target[1], d.theme.accentLight)
                }
            }
        }
        val now = System.currentTimeMillis()
        s.glowId?.takeIf { now < s.glowUntil }?.let { id ->
            val b = s.box(id)
            val target = b?.info?.target
            if (b != null && target != null) edge(b, target)?.let { e ->
                val alpha = if (Motion.reduced) 1f else (s.glowUntil - now) / HudEditorScreen.GLOW_MS.toFloat()
                fill(d, floatArrayOf(e[0] - 2f, e[1] - 2f, e[2] + 2f, e[3] + 2f), d.color(d.theme.accentLight, 0.44f * alpha))
                fill(d, e, d.color(d.theme.accentLight, alpha))
            }
        }
        if (s.pick != null) {
            for (v in s.layout.vanilla.values) if (!v.hidden) dashed(d, v.rect, d.color(d.theme.accentLight, 0.6f))
        }
        for (id in ids) if (id != selected) {
            val b = s.box(id) ?: continue
            dashed(d, b.x0, b.y0, b.x1, b.y1, if (id == hovered) d.theme.accentLight else 0x65FFFFFF)
            if (id == hovered) label(d, b, s.hudLabel(id), d.theme.accentLight)
        }
        if (s.pick != null && free) s.pickCandidateAt(fx, fy)?.let { p ->
            val b = HudBox(p.rect[0], p.rect[1], p.rect[2] - p.rect[0], p.rect[3] - p.rect[1])
            if (!p.disabled) fill(d, p.rect, d.color(d.theme.accent, 0.1f))
            outline(d, b, if (p.disabled) d.theme.textDim else d.theme.accent)
            label(d, b, p.name + if (p.disabled) " · follows this HUD, cannot link" else "", if (p.disabled) d.theme.textSecondary else d.theme.accentLight)
        }
        selected?.let { id -> s.box(id)?.let { b ->
            outline(d, b, d.theme.accentLight)
            if (s.inspOpen && drag == null && s.pick == null) {
                val t = s.hud(id)?.readTransform()
                if (t != null && t.link == null && (t.hAnchor != 1 || t.vAnchor != 1)) {
                    val x = (b.x0 + t.hAnchor * b.w / 2f).roundToInt()
                    val y = (b.y0 + t.vAnchor * b.h / 2f).roundToInt()
                    d.panel(x - 6, y - 6, x + 7, y + 7, SoulPanel.PILL, d.theme.accentLight, OUTLINE, 2f)
                }
            } else if (drag == null && s.pick == null) {
                val note = stateNote(b)
                if (note.isNotEmpty()) {
                    val y = if (s.labelRect?.get(1)?.let { it >= b.y1 } == true) b.y1 + 42f else b.y1 + 5f
                    caption(d, note, b.x0, y, d.theme.stateWarn)
                }
            }
        } }
        badges.clear()
        if (drag == null && s.pick == null) {
            for (id in ids) {
                val b = s.box(id) ?: continue
                if (s.hud(id)?.readTransform()?.link == null || !b.info.linked) continue
                val x = (b.x1.roundToInt() - 5).coerceIn(1, max(1, w - 12))
                val y = (floor(b.y0).toInt() - 5).coerceIn(1, max(1, h - 12))
                val badge = Badge(id, intArrayOf(x, y, x + 11, y + 11))
                badges += badge
                val over = free && badge.contains(fx, fy)
                val alpha = if (over || id == selected || id == hovered) 1f else 0.55f
                d.panel(x - 1, y - 1, x + 12, y + 12, 6.5f, d.color(if (over) d.theme.stateDanger else d.theme.accent, alpha))
                d.panel(x, y, x + 11, y + 11, 5.5f, d.color(d.theme.surfacePopup, alpha))
                d.icon(KitIcons["attach"], x + 1.5f, y + 1.5f, 8f, d.color(if (over) d.theme.stateDanger else d.theme.accentLight, alpha))
            }
        }
        if (drag != null) {
            for (gx in drag.guidesX) rect(d, gx - 0.5f, 0f, gx + 0.5f, h.toFloat(), d.theme.accentLight)
            for (gy in drag.guidesY) rect(d, 0f, gy - 0.5f, w.toFloat(), gy + 0.5f, d.theme.accentLight)
            val lk = drag.link
            val sl = drag.slide
            val attaching = lk != null || drag.keep
            val title = if (attaching) {
                val target = lk?.rect ?: sl!!.target
                val name = if (lk != null) s.targetName(lk.to) else sl!!.name
                val glue = if (lk != null) lk.glue else drag.glue
                dashed(d, target, d.theme.accentLight)
                cue(d, drag.box, target, d.theme.accent)
                (if (drag.keep) "Attached to " else "Attach to ") + name + if (glue == null) "" else if (glue == 1) " · centered" else " · corner"
            } else if (s.hud(drag.id)?.readTransform()?.link != null) "Detach" else "Move"
            feedback(d, drag.box, title, attaching)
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
        val y = if (b.y0 >= 26f) b.y0 - 26f else b.y1 + 6f
        caption(d, text, b.x0, y, color)
    }

    private fun caption(d: KitDraw, title: String, x: Float, y: Float, color: Int) {
        val style = Tokens.Type.SMALL
        val text = Wrap.ellipsize(title, max(1, w - 12), style, KitText.metrics)
        val width = d.textWidth(text, style).roundToInt() + 12
        val height = style.lineHeight.roundToInt() + 6
        val left = x.roundToInt().coerceIn(0, max(0, w - width))
        val top = y.roundToInt().coerceIn(0, max(0, h - height))
        d.panel(left, top, left + width, top + height, 7f, d.theme.surfacePopup, d.theme.borderControl)
        d.text(text, left + 6f, top + 3f, style, color)
    }

    private fun feedback(d: KitDraw, b: HudBox, title: String, linked: Boolean) {
        val coords = coordinates(b)
        val detail = Tokens.Type.DETAIL
        val style = Tokens.Type.TOOL_TITLE
        val trailing = d.textWidth(coords, detail).roundToInt() + 6
        val room = (w - trailing - 34).coerceAtLeast(0)
        val text = if (d.textWidth(title, style) > room) Wrap.ellipsize(title, room, style, KitText.metrics) else title
        val width = 34 + d.textWidth(text, style).roundToInt() + trailing
        val x = b.x0.roundToInt().coerceIn(0, max(0, w - width))
        val y = if (b.y0 >= 42f) b.y0.roundToInt() - 38 else min(b.y1.roundToInt() + 7, max(0, h - 32))
        d.shadow(x, y, x + width, y + 32, 9f, Tokens.Shadow.POPUP)
        d.surface(x, y, x + width, y + 32, 9f, d.theme.surfacePopup, d.theme.borderControl)
        d.icon(KitIcons[if (linked) "attach" else "move"], x + 6f, y + 9f, 14f, d.theme.accentLight)
        d.text(text, x + 27f, y + 8f, style, d.theme.textStrong)
        d.text(coords, (x + width - trailing).toFloat(), y + 9.5f, detail, d.theme.textSecondary)
    }

    private fun outline(d: KitDraw, b: HudBox, color: Int) {
        val x0 = b.x0.roundToInt()
        val y0 = b.y0.roundToInt()
        val x1 = b.x1.roundToInt()
        val y1 = b.y1.roundToInt()
        d.panel(x0 - 2, y0 - 2, x1 + 2, y1 + 2, 16f, 0, OUTLINE, 2f)
        d.panel(x0 - 4, y0 - 4, x1 + 4, y1 + 4, 18f, 0, color, 1.5f)
    }

    private fun dashed(d: KitDraw, r: FloatArray, color: Int) = dashed(d, r[0], r[1], r[2], r[3], color)

    private fun dashed(d: KitDraw, x0: Float, y0: Float, x1: Float, y1: Float, color: Int) {
        val size = min(x1 - x0, y1 - y0).roundToInt()
        d.g.guiRenderState.addGuiElement(
            RoundRectRenderState(
                SoulRenderPipelines.cellStyle(size).dash, TextureSetup.noTexture(), Matrix3x2f(d.g.pose()),
                x0.roundToInt() - 1, y0.roundToInt() - 1, x1.roundToInt() + 1, y1.roundToInt() + 1,
                color, d.scissor,
            ),
        )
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
        private const val OUTLINE = 0xFF121621.toInt()
    }
}
