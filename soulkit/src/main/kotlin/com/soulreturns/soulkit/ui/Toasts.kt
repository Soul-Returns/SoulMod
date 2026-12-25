package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.soulkit.theme.Tokens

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

/** A toast's button: [label] invokes [run] once and closes the notification. */
public class ToastAction(
    /** The button text. */
    public val label: String,
    /** What it does. */
    public val run: () -> Unit,
)

/**
 * One notification of a [KitToasts]: [title], optional [text], [icon] and [tint] (0: the accent), shown for
 * [durationMs] of visible, unpaused time (0: until dismissed), with an optional [action].
 */
public class Toast internal constructor(
    /** The title. */
    public val title: String,
    /** The text under it, or null. */
    public val text: String?,
    /** The icon, or null. */
    public val icon: KitIcon?,
    /** The tint of the icon and progress line; 0 for the theme's accent. */
    public val tint: Int,
    /** How long it stays, in ms of shown, unpaused time; 0 keeps it until dismissed. */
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

    internal var cardH = 0
    internal var measuredFont = -1

    /** Whether it is on screen (it waits in a queue while [KitToasts.maxVisible] others are shown). */
    public val isShown: Boolean get() = shownAt >= 0 && leavingAt < 0

    /** Whether it is leaving (timed out or dismissed, fading out). */
    public val isLeaving: Boolean get() = leavingAt >= 0

    /** Ms of its time that ran by [now]: shown and not paused by hover or focus. */
    public fun elapsed(now: Long): Long = elapsedMs + if (runningSince >= 0) now - runningSince else 0

    /** The share of its time left at [now] (1 when it has no time limit), the progress line's length. */
    public fun remaining(now: Long): Float = if (durationMs <= 0) 1f else (1f - elapsed(now).toFloat() / durationMs).coerceIn(0f, 1f)

    /** Closes it without running its action. */
    public fun dismiss() {
        dismissed = true
    }
}

/**
 * A stack of toasts: [push] from any thread; a [ToastStack] shows at most [maxVisible] at once (the rest wait in
 * order), newest nearest its corner. Hover or keyboard focus pauses every card. Use [toastStack] for a screen or
 * [KitHud.toasts] for the non-interactive HUD. Keep important actions available elsewhere after dismissal.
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

    /** A resize hid this card. Keep its remaining time and give it priority over new arrivals. */
    internal fun defer(t: Toast, now: Long) {
        synchronized(lock) {
            t.elapsedMs = t.elapsed(now)
            t.runningSince = -1
            t.shownAt = -1
            shown.remove(t)
            queue.addFirst(t)
        }
    }

    /**
     * Advances to [now] (render thread, once per frame): [hovered] pauses every shown toast's time; timed-out and
     * dismissed toasts start leaving, fully left ones are dropped, waiting ones fill free places.
     */
    internal fun update(now: Long, hovered: Boolean, stack: ToastStack? = null) {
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
                if (t.leavingAt >= 0 && (now - t.leavingAt >= LEAVE_MS || stack != null && Motion.reduced)) shown.removeAt(i)
                i--
            }
            var active = 0
            for (t in shown) if (t.leavingAt < 0) active++
            while (active < maxVisible && queue.isNotEmpty()) {
                val t = queue.first()
                if (t.dismissed) {
                    queue.removeFirst()
                    continue
                }
                if (stack != null && !stack.admit(t)) break
                queue.removeFirst()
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
        /** Rise and fade in. */
        const val ENTER_MS = 190

        /** Fade out. */
        const val EXIT_MS = 200

        /** The gap closing after it left. */
        const val COLLAPSE_MS = 240

        const val LEAVE_MS = EXIT_MS + COLLAPSE_MS
    }
}

/** The movable HUD measures its content before it knows the stack's bounds. */
internal object ToastCards {
    const val W = 260

    fun measure(t: Toast, ctx: LayoutContext) {
        val font = SoulKitSettings.current.menuFont.ordinal
        if (t.measuredFont == font) return
        val card = ToastCard(t, 1f, false)
        card.forHud()
        card.measure(W, UNBOUNDED, ctx)
        t.cardH = card.mh
        t.measuredFont = font
    }
}

/**
 * Put last in a stack over screen content. Cards grow from [corner]; space outside them passes input through.
 * Hover or focus pauses all timers. Tab reaches each action and close button; Escape dismisses the focused card.
 * With [interactive] false the stack is display-only, without controls or hover pausing. [KitHud.toasts] is always
 * display-only; its placement and available height are managed by the movable HUD.
 */
public class ToastStack(
    /** The toasts shown. */
    public val toasts: KitToasts,
    /** The corner they grow from. */
    public val corner: ToastCorner = ToastCorner.TOP_RIGHT,
    interactive: Boolean,
) : Container(), FrameSync, EscapeTarget {
    /** A stack with controls, unless it is the movable HUD. */
    public constructor(toasts: KitToasts, corner: ToastCorner = ToastCorner.TOP_RIGHT) : this(toasts, corner, true)
    /** Px between the cards and from the box's edges. */
    public var margin: Int = 12

    private val hud = toasts === KitHud.toasts
    private val controls = interactive && !hud
    private var waiting: ToastCard? = null
    private var returnPath: String? = null
    private var free = 0
    private val insetX: Int get() = minOf(margin, ((w - 120) / 2).coerceAtLeast(0))
    private val insetY: Int get() = if (hud) margin else minOf(margin, ((h - 100) / 2).coerceAtLeast(0))
    private val cardWidth: Int get() = (w - 2 * insetX).coerceIn(0, ToastCards.W)
    private val cardHeight: Int get() = if (hud) UNBOUNDED else (h - 2 * insetY).coerceAtLeast(0)

    override fun beforeMount(tree: KitTree) {
        kids.clear()
        for (t in toasts.shown) kids.add(card(t))
    }

    private fun card(t: Toast): ToastCard = ToastCard(t, 1f, false).also {
        it.key = t
        if (!controls) it.forHud() else if (!t.isLeaving) it.enableControls()
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(0, 0)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun escape(): Boolean {
        val card = tree?.focused?.parent as? ToastCard ?: return false
        if (card.parent !== this) return false
        card.toast.dismiss()
        return true
    }

    /** Reserve a whole slot before the queue starts a card's timer. */
    internal fun admit(t: Toast): Boolean {
        if (cardWidth == 0 || free <= 0) return false
        val c = waiting?.takeIf { it.toast === t } ?: card(t)
        c.fit(cardWidth, cardHeight, tree!!.metrics)
        if (free < c.mh) {
            waiting = c
            return false
        }
        free -= c.mh + margin
        waiting = null
        kids.add(0, c)
        return true
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        if (toasts.isEmpty && kids.isEmpty()) return
        val shown = toasts.shown
        // The HUD runs the queue first to size its movable box.
        if (hud) for (i in shown.indices) {
            val t = shown[i]
            if ((kids.getOrNull(i) as? ToastCard)?.toast !== t && kids.none { (it as ToastCard).toast === t }) {
                kids.add(i, card(t))
            }
        }
        val focused = tree.focused?.parent as? ToastCard
        if (focused == null && tree.focused != null) returnPath = tree.focused?.path
        var pause = focused?.parent === this && (tree.focusVisible || tree.focused?.state?.pressed == true)
        val py = tree.pointerY + tree.scrollAbove(this)
        free = cardHeight
        for (i in kids.indices) {
            val c = kids[i] as ToastCard
            c.fit(cardWidth, cardHeight, ctx)
            if (c.interactive && tree.hasPointer && c.contains(tree.pointerX, py)) pause = true
        }
        // Keep keyboard focus in view if fewer cards fit after a resize.
        if (focused != null && focused.parent === this) free -= focused.mh + margin
        for (i in kids.indices) {
            val c = kids[i] as ToastCard
            if (c === focused) continue
            if (c.toast.isLeaving && (Motion.reduced || now - c.toast.leavingAt >= KitToasts.LEAVE_MS)) continue
            if (!hud && c.toast.isShown && (free < c.mh || cardWidth == 0)) {
                toasts.defer(c.toast, now)
            } else {
                free -= c.mh + margin
            }
        }
        toasts.update(now, pause, this)
        if (waiting?.toast?.dismissed == true) waiting = null
        for (i in kids.indices.reversed()) {
            val c = kids[i] as ToastCard
            if (c.retained == null) tree.mountLazy(c, this)
            if (c.toast.isShown) continue
            if (focused === c) restoreFocus(tree)
            if (!shown.contains(c.toast)) {
                kids.removeAt(i)
                tree.unmountLazy(c)
            } else if (c.interactive) {
                tree.unmountLazy(c)
                c.disableControls()
                tree.mountLazy(c, this)
            }
        }
        if (kids.isEmpty()) return
        val right = corner == ToastCorner.TOP_RIGHT || corner == ToastCorner.BOTTOM_RIGHT
        val bottom = corner == ToastCorner.BOTTOM_RIGHT || corner == ToastCorner.BOTTOM_LEFT
        val left = if (right) x + w - insetX - cardWidth else x + insetX
        var cursor = if (bottom) (y + h - insetY).toFloat() else (y + insetY).toFloat()
        val reduced = Motion.reduced
        for (i in kids.indices) {
            val c = kids[i] as ToastCard
            val t = c.toast
            val enter = if (reduced) 1f else Easings.STANDARD.ease((now - t.shownAt).toFloat() / KitToasts.ENTER_MS)
            val exit = if (!t.isLeaving) 0f else if (reduced) 1f else ((now - t.leavingAt).toFloat() / KitToasts.EXIT_MS).coerceIn(0f, 1f)
            val collapse = if (!t.isLeaving) 0f else if (reduced) 1f else Easings.STANDARD.ease((now - t.leavingAt - KitToasts.EXIT_MS).toFloat() / KitToasts.COLLAPSE_MS)
            val slot = (c.mh + margin) * if (t.isLeaving) 1f - collapse else if (hud) enter else 1f
            val top = if (bottom) (cursor - c.mh).toInt() else cursor.toInt()
            cursor += if (bottom) -slot else slot
            c.opacity = enter * (1f - exit)
            c.place(left, top + Math.round(4f * (1f - enter)), cardWidth, c.mh, ctx)
            c.updateProgress(now)
        }
    }

    private fun restoreFocus(tree: KitTree) {
        val target = tree.focusOrder.firstOrNull { it.path == returnPath && !it.unmounted }
        tree.setFocus(target, tree.focusVisible)
    }

    override fun drawChildren(d: KitDraw) {
        val outer = d.alpha
        for (i in kids.indices) {
            val card = kids[i] as ToastCard
            d.alpha = outer * card.opacity
            d.drawNode(card)
        }
        d.alpha = outer
    }
}

/** A [ToastStack] of [toasts] in [corner]: put it last in a `stack { … }` over the screen's content. */
public fun KitBuilder.toastStack(toasts: KitToasts, corner: ToastCorner = ToastCorner.TOP_RIGHT): ToastStack = add(ToastStack(toasts, corner))

/** A [ToastStack] with [interactive] false omits controls and leaves input to the content below it. */
public fun KitBuilder.toastStack(toasts: KitToasts, corner: ToastCorner = ToastCorner.TOP_RIGHT, interactive: Boolean): ToastStack =
    add(ToastStack(toasts, corner, interactive))

/** A static specimen of a notification, with [remaining] of its time left. */
public class ToastCard(
    /** The toast. */
    public val toast: Toast,
    /** Share of its time left (the progress line). */
    public val remaining: Float,
    /** Shows the close button hovered. */
    public val hovered: Boolean,
) : Container() {
    private var progressWidth = -1
    private var hud = false
    internal var opacity = 1f
    internal var interactive = false
        private set
    private var fitWidth = -1
    private var fitHeight = -1
    private var fitFont = -1
    private var titles: List<String> = emptyList()
    private var lines: List<String> = emptyList()
    private val close = Button("", icon("close"), ButtonVariant.ICON).sized(26, 26)
    private val action = toast.action?.let { Button(it.label, null, ButtonVariant.DEFAULT).apply { wrap = true } }
    private val lead = if (toast.icon == null) 0 else 34
    private var indent = lead
    private var copyBelow = false

    init {
        label = if (toast.text == null) toast.title else "${toast.title}. ${toast.text}"
        close.label = "Dismiss ${toast.title} notification"
        if (hovered) close.force(hover = true)
        kids.add(close)
        if (action != null) {
            action.label = "${toast.action!!.label}: $label"
            kids.add(action)
        }
    }

    internal fun forHud() {
        hud = true
        kids.clear()
    }

    internal fun enableControls() {
        interactive = true
        close.tooltip = close.label
        close.onClick = { toast.dismiss() }
        action?.onClick = {
            if (!toast.dismissed && !toast.isLeaving) {
                toast.dismiss()
                toast.action!!.run()
            }
        }
    }

    internal fun disableControls() {
        interactive = false
        close.tooltip = null
        close.onClick = null
        action?.onClick = null
    }

    override val hoverable: Boolean get() = interactive
    override val pressable: Boolean get() = interactive
    override val radius: Float get() = 14f
    override fun occludes(px: Float, py: Float): Boolean = interactive && contains(px, py)

    internal fun updateProgress(now: Long) {
        if (toast.durationMs <= 0) return
        val pixels = Math.round(w * toast.remaining(now))
        if (pixels != progressWidth) {
            progressWidth = pixels
            drawVersion++
        }
    }

    internal fun fit(width: Int, height: Int, ctx: LayoutContext) {
        val font = SoulKitSettings.current.menuFont.ordinal
        if (fitWidth == width && fitHeight == height && fitFont == font) return
        fitWidth = width
        fitHeight = height
        fitFont = font
        measure(width, height, ctx)
        drawVersion++
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val width = minOf(maxW, ToastCards.W)
        val inner = (width - 2 * PAD).coerceAtLeast(0)
        if (!hud) close.measure(inner, maxH, ctx)
        var footer = 0
        if (!hud && action != null) {
            indent = if (inner - lead >= 80) lead else 0
            action.measure(inner - indent, maxH, ctx)
            footer = 6 + action.mh
        }
        val beside = inner - lead - if (hud) 0 else close.mw + 8
        copyBelow = beside < 40
        val room = (if (copyBelow) inner else beside).coerceAtLeast(1)
        val offset = if (copyBelow) close.mh + 6 else 0
        val available = maxH - 2 * PAD - footer - offset
        val titleH = lineHeightOf(Tokens.Type.LABEL)
        val lineH = lineHeightOf(Tokens.Type.DETAIL)
        val limit = ((available - if (toast.text == null) 0 else 1 + lineH) / titleH).coerceAtLeast(1)
        titles = Wrap.lines(toast.title, room, Tokens.Type.LABEL, ctx, limit)
        val rest = (available - titles.size * titleH - 1) / lineH
        lines = if (toast.text != null && rest > 0) Wrap.lines(toast.text, room, Tokens.Type.DETAIL, ctx, rest) else emptyList()
        val textH = titles.size * titleH + if (lines.isEmpty()) 0 else 1 + lines.size * lineH
        return size(width, 2 * PAD + maxOf(offset + textH, if (toast.icon != null) 26 else close.mh) + footer)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) {
        if (!hud) close.place(x + w - PAD - close.mw, y + PAD, close.mw, close.mh, ctx)
        if (!hud && action != null) action.place(x + PAD + indent, y + h - PAD - action.mh, action.mw, action.mh, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        val th = d.theme
        val x1 = x + w
        val y1 = y + h
        d.shadow(x, y, x1, y1, radius, Tokens.Shadow.POPUP)
        d.surface(x, y, x1, y1, radius, th.surfacePopup, 0x17FFFFFF)
        if (toast.icon != null) drawStatusMark(d, x + PAD, y + PAD, 26, toast.icon, toast.tint)
        val tx = (x + PAD + if (copyBelow) 0 else lead).toFloat()
        var ty = y + PAD + if (copyBelow) close.mh + 6 else 0
        for (i in titles.indices) {
            d.text(titles[i], tx, ty.toFloat(), Tokens.Type.LABEL, th.textStrong)
            ty += lineHeightOf(Tokens.Type.LABEL)
        }
        ty++
        for (i in lines.indices) {
            d.text(lines[i], tx, ty.toFloat(), Tokens.Type.DETAIL, th.textSecondary)
            ty += lineHeightOf(Tokens.Type.DETAIL)
        }
        if (toast.durationMs > 0) {
            val end = x + if (progressWidth >= 0) progressWidth else Math.round(w * remaining.coerceIn(0f, 1f))
            val color = if (toast.tint == 0) th.accent else toast.tint
            if (end > x) SoulPanel.slice(d.g, x, y, x1, y1, radius, x, y1 - 2, end, y1, d.color(color, 0.75f), d.scissor)
        }
    }

    private companion object {
        const val PAD = 10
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
