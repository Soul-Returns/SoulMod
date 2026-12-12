package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** The screen corner a [ToastStack] grows from. */
public enum class ToastCorner {
    /** Top right, newest on top. */
    TOP_RIGHT,

    /** Top left, newest on top. */
    TOP_LEFT,

    /** Bottom right, newest at the bottom. */
    BOTTOM_RIGHT,

    /** Bottom left, newest at the bottom. */
    BOTTOM_LEFT,
}

/** A toast's button: [label] runs [run], then the toast closes. */
public class ToastAction(
    /** The button text. */
    public val label: String,
    /** What it does. */
    public val run: () -> Unit,
)

/**
 * One notification of a [KitToasts]: [title], optional [text], [icon] and [tint] (0: the accent), shown for
 * [durationMs] of visible, unhovered time (0: until dismissed), with an optional [action].
 */
public class Toast internal constructor(
    /** The title. */
    public val title: String,
    /** The text under it, or null. */
    public val text: String?,
    /** The icon, or null. */
    public val icon: KitIcon?,
    /** The tint of the icon, action and progress line; 0 for the theme's accent. */
    public val tint: Int,
    /** How long it stays, in ms of shown, unhovered time; 0 keeps it until dismissed. */
    public val durationMs: Int,
    /** A button, or null. */
    public val action: ToastAction?,
) {
    internal var shownAt = -1L
    internal var runningSince = -1L
    internal var elapsedMs = 0L
    internal var leavingAt = -1L

    @Volatile
    internal var dismissed = false

    // Measured once, at its first draw.
    internal var lines: List<String>? = null
    internal var shownTitle = ""
    internal var cardH = 0
    internal var actionW = 0

    // Where it was drawn last (input hits it there).
    internal var rx = 0
    internal var ry = 0
    internal var rw = 0
    internal var rh = 0
    internal var hit = false

    /** Whether it is on screen (it waits in a queue while [KitToasts.maxVisible] others are shown). */
    public val isShown: Boolean get() = shownAt >= 0 && leavingAt < 0

    /** Whether it is leaving (timed out or dismissed, sliding out). */
    public val isLeaving: Boolean get() = leavingAt >= 0

    /** Ms of its time that ran by [now]: shown and not paused by hover. */
    public fun elapsed(now: Long): Long = elapsedMs + if (runningSince >= 0) now - runningSince else 0

    /** The share of its time left at [now] (1 when it has no time limit), the progress line's length. */
    public fun remaining(now: Long): Float = if (durationMs <= 0) 1f else (1f - elapsed(now).toFloat() / durationMs).coerceIn(0f, 1f)

    /** Closes it (it slides out on the next frame). */
    public fun dismiss() {
        dismissed = true
    }
}

/**
 * A stack of toasts: [push] from any thread; a [ToastStack] shows at most [maxVisible] at once (the rest wait in
 * order), newest nearest its corner. Each toast's time runs only while it is shown and the pointer is not over the
 * stack (hovering pauses all); then it slides out and the others move up to close the gap. [KitHud.toasts] is one
 * shown on the HUD; a screen shows its own with [toastStack].
 */
public class KitToasts(
    /** Toasts shown at once. */
    public val maxVisible: Int = 3,
) {
    private val lock = Any()
    private val queue = ArrayDeque<Toast>()
    internal val shown = ArrayList<Toast>()

    @Volatile
    private var count = 0
    private var paused = false
    internal var onPush: (() -> Unit)? = null

    /** Whether nothing is shown, leaving or waiting. */
    public val isEmpty: Boolean get() = count == 0

    /** Toasts shown, leaving or waiting. */
    public val size: Int get() = count

    /** Adds a toast; returns it (to [Toast.dismiss] it early). Any thread. */
    public fun push(
        title: String,
        text: String? = null,
        icon: KitIcon? = null,
        tint: Int = 0,
        durationMs: Int = 5000,
        action: ToastAction? = null,
    ): Toast {
        val t = Toast(title, text, icon, tint, durationMs, action)
        synchronized(lock) {
            queue.addLast(t)
            count = shown.size + queue.size
        }
        onPush?.invoke()
        return t
    }

    /** Dismisses every toast, waiting ones included. Any thread. */
    public fun clear() {
        synchronized(lock) {
            for (t in queue) t.dismissed = true
            for (t in shown) t.dismissed = true
        }
    }

    /**
     * Advances to [now] (render thread, once per frame): [hovered] pauses every shown toast's time; timed-out and
     * dismissed toasts start leaving, fully left ones are dropped, waiting ones fill free places.
     */
    internal fun update(now: Long, hovered: Boolean) {
        synchronized(lock) {
            if (hovered != paused) {
                paused = hovered
                for (t in shown) {
                    if (t.leavingAt >= 0) continue
                    if (hovered) {
                        if (t.runningSince >= 0) t.elapsedMs += now - t.runningSince
                        t.runningSince = -1
                    } else {
                        t.runningSince = now
                    }
                }
            }
            for (t in shown) {
                if (t.leavingAt >= 0) continue
                if (t.dismissed || (t.durationMs > 0 && t.elapsed(now) >= t.durationMs)) leave(t, now)
            }
            var i = shown.size - 1
            while (i >= 0) {
                val t = shown[i]
                if (t.leavingAt >= 0 && now - t.leavingAt >= LEAVE_MS) shown.removeAt(i)
                i--
            }
            var active = 0
            for (t in shown) if (t.leavingAt < 0) active++
            while (active < maxVisible && queue.isNotEmpty()) {
                val t = queue.removeFirst()
                if (t.dismissed) continue
                t.shownAt = now
                t.runningSince = if (paused) -1 else now
                shown.add(0, t)
                active++
            }
            count = shown.size + queue.size
        }
    }

    private fun leave(t: Toast, now: Long) {
        t.leavingAt = now
        if (t.runningSince >= 0) t.elapsedMs += now - t.runningSince
        t.runningSince = -1
    }

    internal companion object {
        /** Slide in. */
        const val ENTER_MS = 320

        /** Slide out. */
        const val EXIT_MS = 200

        /** The gap closing after it left. */
        const val COLLAPSE_MS = 240

        const val LEAVE_MS = EXIT_MS + COLLAPSE_MS
    }
}

/** Measures and draws toast cards (the stack's and the static specimen's). */
internal object ToastCards {
    val TITLE = TypeStyle(12f, 600, 0f, false, 15f)
    val TEXT = Tokens.Type.DETAIL
    val ACTION = TypeStyle(11f, 600, 0f, false, 14f)
    const val W = 260
    const val PAD = 12
    const val ICON_BOX = 28
    const val CLOSE = 18
    const val ACTION_H = 20

    const val PART_NONE = 0
    const val PART_CARD = 1
    const val PART_CLOSE = 2
    const val PART_ACTION = 3

    fun textX(t: Toast): Int = PAD + if (t.icon != null) ICON_BOX + 10 else 2

    fun measure(t: Toast, ctx: LayoutContext) {
        if (t.lines != null) return
        val tx = textX(t)
        val room = W - tx - PAD - CLOSE
        t.shownTitle = Wrap.ellipsize(t.title, room, TITLE, ctx)
        t.lines = if (t.text != null) Wrap.lines(t.text, W - tx - PAD, TEXT, ctx, 3) else emptyList()
        t.actionW = if (t.action != null) ceil(ctx.textWidth(t.action.label, ACTION)).toInt() + 14 else 0
        var h = lineHeightOf(TITLE) + t.lines!!.size * lineHeightOf(TEXT)
        if (t.action != null) h += 6 + ACTION_H
        t.cardH = PAD * 2 + maxOf(h, if (t.icon != null) ICON_BOX else 0) - 2
    }

    private fun actionY(t: Toast): Int = PAD - 1 + lineHeightOf(TITLE) + (t.lines?.size ?: 0) * lineHeightOf(TEXT) + 6

    /** The part of [t] (drawn at its last rect) at ([px], [py]). */
    fun partAt(t: Toast, px: Float, py: Float): Int {
        if (!t.hit || px < t.rx || py < t.ry || px >= t.rx + t.rw || py >= t.ry + t.rh) return PART_NONE
        val lx = px - t.rx
        val ly = py - t.ry
        if (lx >= t.rw - PAD - CLOSE + 2 && lx < t.rw - 4 && ly >= 4 && ly < PAD + CLOSE - 2) return PART_CLOSE
        if (t.action != null) {
            val ax = textX(t) - 7
            val ay = actionY(t)
            if (lx >= ax && lx < ax + t.actionW && ly >= ay && ly < ay + ACTION_H) return PART_ACTION
        }
        return PART_CARD
    }

    /** Draws [t] at ([x], [y]), [remaining] of its time left, [hoverPart] under the pointer. */
    fun draw(d: KitDraw, t: Toast, x: Int, y: Int, remaining: Float, cardHover: Boolean, hoverPart: Int) {
        val th = d.theme
        val c = if (t.tint == 0) th.accent else t.tint
        val x1 = x + W
        val y1 = y + t.cardH
        val r = Tokens.Radius.TILE
        d.shadow(x, y, x1, y1, r, Tokens.Shadow.TILE_HOVER)
        d.surface(x, y, x1, y1, r, th.surfacePopup, th.borderWindowHighlight)
        val ic = t.icon
        if (ic != null) {
            val bx = x + PAD
            val by = y + PAD
            d.panel(bx, by, bx + ICON_BOX, by + ICON_BOX, Tokens.Radius.CONTROL, d.color(c, 0.14f), d.color(c, 0.26f))
            d.icon(ic, bx + 6.5f, by + 6.5f, 15f, c)
        }
        val tx = x + textX(t)
        var ty = y + PAD - 1
        d.text(t.shownTitle, tx.toFloat(), ty.toFloat(), TITLE, th.textStrong)
        ty += lineHeightOf(TITLE)
        val lines = t.lines ?: emptyList()
        for (l in lines) {
            d.text(l, tx.toFloat(), ty.toFloat(), TEXT, th.textSecondary)
            ty += lineHeightOf(TEXT)
        }
        val a = t.action
        if (a != null) {
            val ax = tx - 7
            val ay = y + actionY(t)
            val hover = hoverPart == PART_ACTION
            d.panel(ax, ay, ax + t.actionW, ay + ACTION_H, Tokens.Radius.CONTROL, d.color(c, if (hover) 0.24f else 0.12f))
            d.text(a.label, ax + 7f, ay + (ACTION_H - lineHeightOf(ACTION)) / 2f, ACTION, Lerp.color(c, th.textStrong, if (hover) 0.5f else 0.15f))
        }
        if (cardHover) {
            val cx = x1 - PAD - CLOSE + 4
            val cy = y + PAD - 4
            val hover = hoverPart == PART_CLOSE
            if (hover) d.panel(cx - 2, cy - 2, cx + 16, cy + 16, Tokens.Radius.CONTROL, th.surfaceIconNeutralHover)
            d.icon(CLOSE_ICON, cx + 2f, cy + 2f, 10f, if (hover) th.textStrong else th.textDim, 2f)
        }
        if (t.durationMs > 0) {
            val px = x + Math.round(W * remaining)
            SoulPanel.slice(d.g, x, y, x1, y1, r, x, y1 - 2, px, y1, d.color(c, 0.75f), d.scissor)
        }
    }

    val CLOSE_ICON by lazy { icon("close") }
}

/**
 * Shows a [KitToasts] in a [corner] of its box: put it last in a `stack { … }` over the screen's content (it fills
 * the stack; input passes through except over a card). Each card shows its icon, title, text, an action button, a
 * close button while hovered and a progress line of its time left; hovering pauses every toast. Cards slide in from the
 * side, slide out, and the others move to close the gap.
 */
public class ToastStack(
    /** The toasts shown. */
    public val toasts: KitToasts,
    /** The corner they grow from. */
    public val corner: ToastCorner = ToastCorner.TOP_RIGHT,
) : Node() {
    /** Px between the cards and from the box's edges. */
    public var margin: Int = 12

    private var pressToast: Toast? = null
    private var pressPart = ToastCards.PART_NONE

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(0, 0)

    override val hoverable: Boolean get() = true

    override val pressable: Boolean get() = true

    override val radius: Float get() = Tokens.Radius.TILE

    override fun contains(px: Float, py: Float): Boolean = toastAt(px, py) != null

    private fun toastAt(px: Float, py: Float): Toast? {
        val list = toasts.shown
        for (i in list.indices) {
            val t = list[i]
            if (t.leavingAt < 0 && ToastCards.partAt(t, px, py) != ToastCards.PART_NONE) return t
        }
        return null
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        val t = toastAt(px, py)
        pressToast = t
        pressPart = if (t != null) ToastCards.partAt(t, px, py) else ToastCards.PART_NONE
        return false
    }

    override fun activate(): Boolean {
        val t = pressToast ?: return false
        pressToast = null
        if (pressPart == ToastCards.PART_CLOSE) {
            t.dismiss()
        } else if (pressPart == ToastCards.PART_ACTION) {
            t.action?.run?.invoke()
            t.dismiss()
        }
        return true
    }

    override fun narration(): String? {
        val list = toasts.shown
        for (t in list) if (t.leavingAt < 0) return t.title + (t.text?.let { ". $it" } ?: "")
        return null
    }

    override fun dynamic(now: Long): Boolean = !toasts.isEmpty

    override fun drawSelf(d: KitDraw) {
        val now = d.now
        val px = d.pointerX
        val py = d.pointerY
        val over = d.hasPointer && toastAt(px, py) != null
        toasts.update(now, over)
        val list = toasts.shown
        if (list.isEmpty()) return
        val right = corner == ToastCorner.TOP_RIGHT || corner == ToastCorner.BOTTOM_RIGHT
        val bottom = corner == ToastCorner.BOTTOM_RIGHT || corner == ToastCorner.BOTTOM_LEFT
        val ctx = tree?.metrics ?: KitText.metrics
        val cx = if (right) x + w - margin - ToastCards.W else x + margin
        var cursor = if (bottom) (y + h - margin).toFloat() else (y + margin).toFloat()
        val reduced = Motion.reduced
        val pose = d.g.pose()
        for (i in list.indices) {
            val t = list[i]
            ToastCards.measure(t, ctx)
            val ch = t.cardH
            val leaving = t.leavingAt >= 0
            val enter = if (reduced) 1f else Easings.STANDARD.ease((now - t.shownAt).toFloat() / KitToasts.ENTER_MS)
            val exit = if (!leaving) 0f else if (reduced) 1f else ((now - t.leavingAt).toFloat() / KitToasts.EXIT_MS).coerceIn(0f, 1f)
            val collapse = if (!leaving) 0f else if (reduced) 1f else Easings.STANDARD.ease((now - t.leavingAt - KitToasts.EXIT_MS).toFloat() / KitToasts.COLLAPSE_MS)
            val slot = (ch + margin) * if (leaving) 1f - collapse else enter
            val top = if (bottom) (cursor - ch).toInt() else cursor.toInt()
            cursor += if (bottom) -slot else slot
            t.rx = cx
            t.ry = top
            t.rw = ToastCards.W
            t.rh = ch
            t.hit = !leaving
            val alpha = if (leaving) 1f - exit else enter
            if (alpha <= 0.01f) continue
            val slide = 28f * (if (leaving) exit else 1f - enter) * (if (right) 1f else -1f)
            val hoverPart = if (!leaving && d.hasPointer) ToastCards.partAt(t, px, py) else ToastCards.PART_NONE
            val outer = d.alpha
            d.alpha = outer * alpha
            pose.pushMatrix()
            pose.translate(slide, 0f)
            ToastCards.draw(d, t, cx, top, t.remaining(now), hoverPart != ToastCards.PART_NONE, hoverPart)
            pose.popMatrix()
            d.alpha = outer
        }
    }
}

/** A [ToastStack] of [toasts] in [corner]: put it last in a `stack { … }` over the screen's content. */
public fun KitBuilder.toastStack(toasts: KitToasts, corner: ToastCorner = ToastCorner.TOP_RIGHT): ToastStack = add(ToastStack(toasts, corner))

/** One toast card drawn in place, as a static specimen: [remaining] of its time left, [hovered] shows the close button. */
public class ToastCard(
    /** The toast. */
    public val toast: Toast,
    /** Share of its time left (the progress line). */
    public val remaining: Float,
    /** Draws it hovered (close button shown). */
    public val hovered: Boolean,
) : Node() {
    init {
        label = toast.title
    }

    override val radius: Float get() = Tokens.Radius.TILE

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        ToastCards.measure(toast, ctx)
        return size(ToastCards.W, toast.cardH)
    }

    override fun drawSelf(d: KitDraw) {
        ToastCards.draw(d, toast, x, y, remaining, hovered, if (hovered) ToastCards.PART_CARD else ToastCards.PART_NONE)
    }
}

/** A toast card in place (a specimen of what [KitToasts.push] shows): [durationMs] 0 hides the progress line. */
public fun KitBuilder.toastCard(
    title: String,
    text: String? = null,
    icon: KitIcon? = null,
    tint: Int = 0,
    action: String? = null,
    remaining: Float = 0.6f,
    durationMs: Int = 5000,
    hovered: Boolean = false,
): ToastCard = add(ToastCard(Toast(title, text, icon, tint, durationMs, action?.let { ToastAction(it) {} }), remaining, hovered))
