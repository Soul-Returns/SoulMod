package com.soulreturns.soulkit.hud

import com.soulreturns.soulkit.hud.HudLayout.Companion.screenFromBox
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A writable [HudSource] the HUD editor edits through (the real HUDs in game, a map in tests). */
internal interface HudEditStore : HudSource {
    /** Every known HUD key, in draw order. */
    public fun ids(): List<String>

    /** Stores [transform] for HUD [id]. */
    public fun set(id: String, transform: HudTransform)

    /** A fresh resolve of the current transforms. */
    public fun layout(): HudLayout
}

/**
 * Every position edit the HUD editor makes, independent of the screen so it is unit-tested. Each one
 * keeps the HUD where the player put it and re-derives the stored values (link offsets, screen
 * anchor) from that box. [linkGap] is the gap a new link leaves.
 */
internal class HudEdits(private val store: HudEditStore, private val linkGap: () -> Float) {
    private fun t(id: String): HudTransform = store.transform(id)!!

    /** Link offset on axis [ax] that puts the HUD at [box] for target rect [target], per that axis's mode. */
    private fun linkOffset(link: HudLink, box: HudBox, target: FloatArray, ax: Int, layout: HudLayout): HudLink {
        val a0 = if (ax == HudAxis.X) box.x0 else box.y0
        val len = if (ax == HudAxis.X) box.w else box.h
        val t0 = if (ax == HudAxis.X) target[0] else target[1]
        val t1 = if (ax == HudAxis.X) target[2] else target[3]
        val off =
            if (link.follows(ax)) {
                a0 - HudPlace.place(if (ax == HudAxis.X) link.h else link.v, t0, t1, len)
            } else if (!link.fixed) {
                // Same-side points: the HUD's point at the target's anchor fraction, measured from the target's anchor point.
                val k = layout.linkAnchorK(link.target, ax)
                a0 + k * len / 2f - (t0 + k * (t1 - t0) / 2f)
            } else {
                return link
            }
        return if (ax == HudAxis.X) link.copy(offsetX = off) else link.copy(offsetY = off)
    }

    // Unlike a dropped box, a typed coordinate or a change of anchor must not round to the half-pixel grid.
    private fun HudLayout.preciseAnchor(t: HudTransform, b: HudBox, reanchor: Boolean): HudTransform {
        val auto = reanchor && t.autoAnchor
        val h = if (auto) HudLayout.pickRegion(b.x0, b.x1, screenW) else t.hAnchor
        val v = if (auto) HudLayout.pickRegion(b.y0, b.y1, screenH) else t.vAnchor
        return t.copy(
            hAnchor = h, vAnchor = v,
            offsetX = b.x0 - HudPlace.place(h, 0f, screenW, b.w),
            offsetY = b.y0 - HudPlace.place(v, 0f, screenH, b.h),
        )
    }

    /** Nudge or type a position. A link keeps its side; across that side the visible gap changes, never below zero. */
    public fun moveBy(id: String, dx: Float, dy: Float, reanchor: Boolean) {
        val layout = store.layout()
        val b = layout.box(id) ?: return
        var next = b.at(
            (b.x0 + dx).coerceIn(0f, (layout.screenW - b.w).coerceAtLeast(0f)),
            (b.y0 + dy).coerceIn(0f, (layout.screenH - b.h).coerceAtLeast(0f)),
        )
        if (next.x0 == b.x0 && next.y0 == b.y0) return
        val t = t(id)
        var link = t.link
        val target = b.info.target
        if (link != null && target != null && b.info.tookPlaceOf == null) {
            val axis = link.mainAxis
            if (axis != HudAxis.NONE) {
                val horizontal = axis == HudAxis.X
                if (if (horizontal) dx != 0f else dy != 0f) {
                    val before = ((if (horizontal) link.h else link.v) == HudPlace.OUT_START) != b.info.flipped
                    val gap = if (horizontal) {
                        if (before) target[0] - next.x1 else next.x0 - target[2]
                    } else {
                        if (before) target[1] - next.y1 else next.y0 - target[3]
                    }
                    link = link.withGap(gap)
                    if (gap < 0f) {
                        // The fallback anchor must stop at the target too, not jump through it when the target hides.
                        val correction = if (before) gap else -gap
                        next = if (horizontal) next.moved(correction, 0f) else next.moved(0f, correction)
                    }
                } else if (link.auto) link = autoGlue(link, next, target)
            }
            if (dx != 0f && axis != HudAxis.X) link = linkOffset(link, next, target, HudAxis.X, layout)
            if (dy != 0f && axis != HudAxis.Y) link = linkOffset(link, next, target, HudAxis.Y, layout)
        }
        store.set(id, layout.preciseAnchor(t.copy(link = link), next, reanchor))
    }

    /** Center above the live hotbar, keeping the editor's default link gap. */
    internal fun attachAboveHotbar(id: String) {
        val layout = store.layout()
        val bar = layout.vanilla[VanillaIds.HOTBAR]?.takeUnless { it.hidden } ?: return
        val b = layout.box(id) ?: return
        val gap = linkGap()
        val link = HudLink(HudTargets.vanilla(bar.id), HudPlace.CENTER, HudPlace.OUT_START, offsetY = -gap, follow = true)
        val next = b.at(HudPlace.place(HudPlace.CENTER, bar.rect[0], bar.rect[2], b.w), bar.rect[1] - b.h - gap)
        store.set(id, layout.preciseAnchor(t(id).copy(link = link), next, true))
    }

    /**
     * The default ("auto") glue rule: an attached HUD lined up exactly with one of the target's edges
     * on the other axis follows that edge too (glued at the corner, growing away from it); lined up
     * with the target's center it follows the center; otherwise only the side's axis follows.
     */
    public fun autoGlue(link: HudLink, box: HudBox, target: FloatArray): HudLink {
        val m = link.mainAxis
        if (m == HudAxis.NONE) return link
        val a0 = if (m == HudAxis.X) box.y0 else box.x0
        val a1 = if (m == HudAxis.X) box.y1 else box.x1
        val t0 = if (m == HudAxis.X) target[1] else target[0]
        val t1 = if (m == HudAxis.X) target[3] else target[2]
        val k =
            if (abs(a0 - t0) <= 0.5f) HudPlace.START
            else if (abs(a1 - t1) <= 0.5f) HudPlace.END
            else if (abs(a0 + a1 - t0 - t1) <= 1f) HudPlace.CENTER
            else null
        if (k == null) return link.copy(follow = false)
        return if (m == HudAxis.X) link.copy(follow = true, v = k, offsetY = 0f) else link.copy(follow = true, h = k, offsetX = 0f)
    }

    /** Attach [id] to [to] (rect [rect]) at [box] on side [h]/[v], like a drop: auto glue, default rules. */
    public fun attachTo(id: String, to: String, rect: FloatArray, h: Int, v: Int, box: HudBox) {
        val t = t(id)
        val prev = t.link?.takeIf { it.target == to }
        val layout = store.layout()
        var link = HudLink(target = to, h = h, v = v, whenHidden = prev?.whenHidden ?: HudLinkHidden.SCREEN)
        link = autoGlue(link, box, rect)
        link = linkOffset(link, box, rect, HudAxis.X, layout)
        link = linkOffset(link, box, rect, HudAxis.Y, layout)
        store.set(id, screenFromBox(t.copy(link = link.sanitized()), box, layout.screenW, layout.screenH, true))
    }

    /** Detach: the HUD stays where it is, on its own screen anchor. */
    public fun detach(id: String) {
        val t = t(id)
        if (t.link == null) return
        val layout = store.layout()
        val b = layout.box(id) ?: return
        store.set(id, layout.preciseAnchor(t.copy(link = null), b, true))
    }

    /**
     * Advanced target pick (dropdown or crosshair): flush outside the side needing the shortest move
     * that stays on screen, plus the default gap. On the other axis it keeps its place if it overlaps
     * the target's span, else aligns to the nearest edge (and then glues there, like a drop).
     * Returns false when the target had nothing to measure against (the link waits for it to show).
     */
    public fun setLinkTarget(id: String, to: String?): Boolean {
        if (to == null) {
            detach(id)
            return false
        }
        val layout = store.layout()
        val t = t(id)
        val b = layout.box(id) ?: return false
        val r = layout.targetRect(to, id)
        val gap = linkGap()
        if (r == null || layout.targetHidden(to, id)) {
            store.set(id, t.copy(link = HudLink(target = to, h = HudPlace.OUT_END, v = HudPlace.START, offsetX = gap)))
            return false
        }
        val ovX = minOf(b.x1, r[2]) - maxOf(b.x0, r[0])
        val ovY = minOf(b.y1, r[3]) - maxOf(b.y0, r[1])
        class Cand(val h: Int, val v: Int, val x0: Float, val y0: Float, val cost: Float)
        val cands = ArrayList<Cand>(4)
        for (side in listOf(HudPlace.OUT_START, HudPlace.OUT_END)) {
            val x0 = if (side == HudPlace.OUT_START) r[0] - gap - b.w else r[2] + gap
            val v = HudSnap.alignAxis(b.y0, b.y1, r[1], r[3])
            val y0 = if (ovY <= 0f) HudPlace.place(v, r[1], r[3], b.h) else b.y0
            cands += Cand(side, v, x0, y0, cost(x0, y0, b, layout))
        }
        for (side in listOf(HudPlace.OUT_START, HudPlace.OUT_END)) {
            val y0 = if (side == HudPlace.OUT_START) r[1] - gap - b.h else r[3] + gap
            val h = HudSnap.alignAxis(b.x0, b.x1, r[0], r[2])
            val x0 = if (ovX <= 0f) HudPlace.place(h, r[0], r[2], b.w) else b.x0
            cands += Cand(h, side, x0, y0, cost(x0, y0, b, layout))
        }
        val c = cands.minBy { it.cost }
        attachTo(id, to, r, c.h, c.v, b.at(c.x0, c.y0))
        return true
    }

    private fun cost(x0: Float, y0: Float, b: HudBox, layout: HudLayout): Float {
        val onScreen = x0 >= -0.01f && y0 >= -0.01f && x0 + b.w <= layout.screenW + 0.01f && y0 + b.h <= layout.screenH + 0.01f
        return hypot(x0 - b.x0, y0 - b.y0) + if (onScreen) 0f else 1e6f
    }

    /** Advanced "Along x/y": auto (glue rule), follow (position and growth) or fixed; the HUD stays where it is. */
    public fun setFollowMode(id: String, mode: Int) {
        val layout = store.layout()
        val t = t(id)
        var link = t.link ?: return
        val b = layout.box(id) ?: return
        val r = layout.targetRect(link.target, id)
        val ax = if (link.mainAxis == HudAxis.X) HudAxis.Y else HudAxis.X
        link = link.copy(auto = mode == FOLLOW_AUTO, fixed = mode == FOLLOW_FIXED)
        if (mode == FOLLOW_AUTO) {
            if (r != null) link = autoGlue(link, b, r)
        } else if (mode == FOLLOW_FIXED) {
            link = link.copy(follow = false)
        } else {
            link = link.copy(follow = true)
            if (r != null && ax == HudAxis.Y) link = link.copy(v = HudSnap.alignAxis(b.y0, b.y1, r[1], r[3]))
            else if (r != null) link = link.copy(h = HudSnap.alignAxis(b.x0, b.x1, r[0], r[2]))
        }
        if (r != null) link = linkOffset(link, b, r, ax, layout)
        store.set(id, screenFromBox(t.copy(link = link), b, layout.screenW, layout.screenH, true))
    }

    /** An attached HUD moved along its edge to [box]: only the other axis changes (glue, shift or screen anchor). */
    public fun placeAlong(id: String, box: HudBox, target: FloatArray) {
        val layout = store.layout()
        val t = t(id)
        var link = t.link ?: return
        if (link.auto) link = autoGlue(link, box, target)
        link = linkOffset(link, box, target, if (link.mainAxis == HudAxis.X) HudAxis.Y else HudAxis.X, layout)
        store.set(id, screenFromBox(t.copy(link = link), box, layout.screenW, layout.screenH, true))
    }

    /** Re-anchor keeping the HUD where it is; auto re-picking turns off. */
    public fun setScreenAnchor(id: String, h: Int, v: Int) {
        val layout = store.layout()
        val b = layout.box(id) ?: return
        val t = t(id).copy(hAnchor = h, vAnchor = v, autoAnchor = false)
        store.set(id, layout.preciseAnchor(t, b, false))
    }

    /** Turns automatic re-anchoring on or off; on re-picks the region at once. */
    public fun toggleAutoAnchor(id: String) {
        val layout = store.layout()
        val t = t(id).let { it.copy(autoAnchor = !it.autoAnchor) }
        val b = layout.box(id)
        store.set(id, if (t.autoAnchor && b != null) layout.preciseAnchor(t, b, true) else t)
    }

    /** Inspector link fields: [GAP], [SHIFT] (the glued axis's offset), [LINK_X]/[LINK_Y] (on top of it). */
    public fun setLinkField(id: String, field: Int, value: Float) {
        val t = t(id)
        var link = t.link ?: return
        link =
            when (field) {
                GAP -> link.withGap(value)
                // An exact shift is an override: the auto glue rule no longer decides this link.
                SHIFT -> if (link.mainAxis == HudAxis.X) link.copy(auto = false, offsetY = value) else link.copy(auto = false, offsetX = value)
                LINK_X -> link.copy(offsetX = value)
                else -> link.copy(offsetY = value)
            }
        store.set(id, t.copy(link = link.sanitized()))
        val layout = store.layout()
        val b = layout.box(id) ?: return
        store.set(id, layout.preciseAnchor(t(id), b, true))
    }

    /** Every HUD's anchor point per axis, taken before an edit for [rebaseFollowers]. */
    public fun anchorKs(): Map<String, IntArray> {
        val layout = store.layout()
        return store.ids().associateWith { intArrayOf(layout.anchorK(it, HudAxis.X), layout.anchorK(it, HudAxis.Y)) }
    }

    /**
     * After an edit: a target whose anchor point changed (re-picked edge on drop, attached, detached,
     * glued…) would make its position-following HUDs jump, so their offsets are rebased onto the new
     * point. Both ends are measured at the same fraction k, hence the shift (k1 − k0)·(own − target)/2.
     */
    public fun rebaseFollowers(before: Map<String, IntArray>) {
        val layout = store.layout()
        for (id in store.ids()) {
            val t = store.transform(id) ?: continue
            var link = t.link ?: continue
            val tid = HudTargets.hudId(link.target) ?: continue
            val ks = before[tid] ?: continue
            if (store.transform(tid) == null) continue
            var changed = false
            for (ax in intArrayOf(HudAxis.X, HudAxis.Y)) {
                if (link.follows(ax) || link.fixed) continue
                val k0 = ks[ax]
                val k1 = layout.anchorK(tid, ax)
                if (k0 == k1) continue
                val own = store.size(id)[ax] * t.scale
                val other = store.size(tid)[ax] * t(tid).scale
                val shift = (k1 - k0) * (own - other) / 2f
                link = if (ax == HudAxis.X) link.copy(offsetX = link.offsetX + shift) else link.copy(offsetY = link.offsetY + shift)
                changed = true
            }
            if (changed) store.set(id, t.copy(link = link))
        }
    }

    /** Does [id] follow [target], directly or through a chain? */
    public fun dependsOn(id: String, target: String): Boolean {
        var cur: String? = id
        val seen = HashSet<String>()
        while (cur != null && seen.add(cur)) {
            val next = store.transform(cur)?.link?.let { HudTargets.hudId(it.target) } ?: return false
            if (next == target) return true
            cur = next
        }
        return false
    }

    /** HUDs attached to [id] directly. */
    public fun directFollowers(id: String, among: List<String>): List<String> =
        among.filter { store.transform(it)?.link?.target == HudTargets.hud(id) }

    /** Mode and field values. */
    public companion object {
        /** "Along" mode: the glue rule decides. */
        public const val FOLLOW_AUTO: Int = 0

        /** "Along" mode: follows the target's position and growth. */
        public const val FOLLOW_ON: Int = 1

        /** "Along" mode: the HUD's own screen anchor. */
        public const val FOLLOW_FIXED: Int = 2

        /** [setLinkField]: the gap. */
        public const val GAP: Int = 0

        /** [setLinkField]: the glued axis's shift. */
        public const val SHIFT: Int = 1

        /** [setLinkField]: x offset on top of the target. */
        public const val LINK_X: Int = 2

        /** [setLinkField]: y offset on top of the target. */
        public const val LINK_Y: Int = 3

        /** The "Along" mode of [link]. */
        public fun followMode(link: HudLink): Int = if (link.auto) FOLLOW_AUTO else if (link.follow) FOLLOW_ON else FOLLOW_FIXED
    }
}

/** Snapping and drag-to-attach math of the HUD editor (pure). */
internal object HudSnap {
    /** Within this many px of the default gap (or overlapping by up to it) a drop attaches. */
    public const val LINK_PX: Float = 6f

    /** An attached HUD dragged this far off its target's edge detaches. */
    public const val UNLINK_PX: Float = 12f

    /** Magnet distance for alignment guides and edge glue. */
    public const val SNAP_PX: Float = 5f

    /** Which of the target span's points (0 start, 1 center, 2 end) [a0, a1] lines up with best. */
    public fun alignAxis(a0: Float, a1: Float, t0: Float, t1: Float): Int {
        val ds = abs(a0 - t0)
        val dc = abs((a0 + a1) / 2f - (t0 + t1) / 2f)
        val de = abs(a1 - t1)
        return if (ds <= dc && ds <= de) 0 else if (dc <= de) 1 else 2
    }

    /**
     * The shift that puts the span's start, center or end on the nearest target within [SNAP_PX], or
     * null. Every target the snapped span then touches goes into [guides].
     */
    public fun snapAxis(start: Float, len: Float, targets: List<Float>, guides: MutableList<Float>): Float? {
        val edges = floatArrayOf(start, start + len / 2f, start + len)
        var best: Float? = null
        for (e in edges) for (t in targets) {
            val d = t - e
            if (abs(d) <= SNAP_PX && (best == null || abs(d) < abs(best))) best = d
        }
        val shift = best ?: return null
        for (e in edges) for (t in targets) if (abs(t - (e + shift)) < 0.5f && t !in guides) guides.add(t)
        return shift
    }

    /**
     * [a0, a0+len] within [SNAP_PX] of the target span's start edge, center or end edge →
     * (new a0, 0|1|2, guide position). The nearest wins; on a tie (same size: all three line up at
     * once) an edge beats the center, so equal-width HUDs glue at the corner.
     */
    public fun glueSnap(a0: Float, len: Float, t0: Float, t1: Float): FloatArray? {
        val mid = (t0 + t1) / 2f
        val c =
            listOf(
                floatArrayOf(abs(a0 - t0), 0f, t0, t0),
                floatArrayOf(abs(a0 + len - t1), 2f, t1 - len, t1),
                floatArrayOf(abs(a0 + len / 2f - mid), 1f, mid - len / 2f, mid),
            ).filter { it[0] <= SNAP_PX }
                .sortedWith { p, q ->
                    if (abs(p[0] - q[0]) < 0.01f) (if (p[1] == 1f) 1 else 0) - (if (q[1] == 1f) 1 else 0) else p[0].compareTo(q[0])
                }
        val best = c.firstOrNull() ?: return null
        return floatArrayOf(best[2], best[1], best[3])
    }

    /** A drop target for drag-to-attach: target id [to] with its [rect]. */
    public class Candidate(
        /** The target id. */
        public val to: String,
        /** Its rect. */
        public val rect: FloatArray,
    )

    /** The side a dragged box would attach on: [h]/[v] as in [HudLink], [gap] measured now. */
    public class Attach(
        /** The target id. */
        public val to: String,
        /** Its rect. */
        public val rect: FloatArray,
        /** Side on x. */
        public var h: Int,
        /** Side on y. */
        public var v: Int,
        /** The gap now. */
        public val gap: Float,
        /** Distance from the default gap (lower wins). */
        public val score: Float,
    ) {
        /** 0/1/2 when the other axis glues (edge or center), else null. */
        public var glue: Int? = null
    }

    /**
     * The element [b] sits next to: within [LINK_PX] of the default gap [gap] (or overlapping it by
     * up to [LINK_PX]), overlapping on the other axis. The drop then puts it exactly one gap away.
     */
    public fun findLink(b: HudBox, candidates: List<Candidate>, gap: Float): Attach? {
        var best: Attach? = null
        fun consider(c: Candidate, h: Int, v: Int, g: Float) {
            if (g < -LINK_PX || g > gap + LINK_PX) return
            val score = abs(g - gap)
            if (best == null || score < best!!.score) best = Attach(c.to, c.rect, h, v, g, score)
        }
        for (c in candidates) {
            val r = c.rect
            val ovX = minOf(b.x1, r[2]) - maxOf(b.x0, r[0])
            val ovY = minOf(b.y1, r[3]) - maxOf(b.y0, r[1])
            if (ovX > 2f) {
                consider(c, alignAxis(b.x0, b.x1, r[0], r[2]), HudPlace.OUT_END, b.y0 - r[3])
                consider(c, alignAxis(b.x0, b.x1, r[0], r[2]), HudPlace.OUT_START, r[1] - b.y1)
            }
            if (ovY > 2f) {
                consider(c, HudPlace.OUT_END, alignAxis(b.y0, b.y1, r[1], r[3]), b.x0 - r[2])
                consider(c, HudPlace.OUT_START, alignAxis(b.y0, b.y1, r[1], r[3]), r[0] - b.x1)
            }
        }
        return best
    }

    /** Whole Soul px for an unsnapped axis. */
    public fun whole(v: Float): Float = v.roundToInt().toFloat()
}
