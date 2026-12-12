package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens

/**
 * A SoulKit UI: a tree built from [content], laid out in a box of [width] x [height] logical px, drawn and fed input
 * by a host ([KitScreen] for a screen; a HUD or another screen can host one too, pointer input optional).
 *
 * Rebuilds happen only when a [KitState] the last build read changes, or after [invalidate]; layout runs after a
 * rebuild, a size change or [requestLayout]. Between those, frames only update hover, run animations and draw, and
 * draw nodes that did not change by replaying what they submitted the frame before (no allocation, see [KitDraw]).
 * Identity (and with it [NodeState]: hover, focus, scroll, running animations) survives rebuilds; see [Node].
 *
 * Not thread-safe: build, input and drawing on the client thread. [invalidate] may be called from any thread.
 */
public class KitTree(
    theme: KitTheme = KitTheme.DEFAULT,
    private val content: KitBuilder.() -> Unit,
) {
    /** The colors this tree's components draw with; one theme per tree. */
    public var theme: KitTheme = theme
        set(value) {
            if (value != field) {
                field = value
                themeVersion++
            }
        }

    internal var themeVersion = 0

    /** Text measurement for layout; tests replace it. */
    public var metrics: LayoutContext = KitText.metrics

    /** The root node of the last build, null before the first. */
    public var root: Node? = null
        private set

    /** Layout width in logical px. */
    public var width: Int = 0
        private set

    /** Layout height in logical px. */
    public var height: Int = 0
        private set

    @Volatile private var dirty = true
    private var layoutDirty = true
    private var replayEnter = true
    internal var layoutVersion = 0

    private val retained = HashMap<String, NodeState>()
    private val seen = HashSet<String>()
    internal val focusOrder = ArrayList<Node>()
    private val overlays = ArrayList<KitOverlay>()

    /** Whether [pointerX]/[pointerY] are on the tree (false after the pointer left or for a HUD without one). */
    public var hasPointer: Boolean = false
        private set

    /** Pointer x in logical px. */
    public var pointerX: Float = 0f
        private set

    /** Pointer y in logical px. */
    public var pointerY: Float = 0f
        private set

    private var pressed: Node? = null
    private var dragging = false
    private var focusPath: String? = null

    /** The focused node, if any. */
    public var focused: Node? = null
        private set

    /** Whether the focus ring shows: focus moved by keyboard, not by a click. */
    public var focusVisible: Boolean = false
        private set

    /** The deepest hovered node with a tooltip, if any. */
    public var tipNode: Node? = null
        private set

    internal val tip = TooltipState()

    internal val drawer: KitDraw by lazy { KitDraw(this) }

    /** The deepest hovered node that reacts to hover (the narrator reads it when nothing is focused by keyboard). */
    public var hoverNode: Node? = null
        private set

    /** Called when Esc reached the tree with nothing left to close (the host closes the screen). */
    public var onEscape: (() -> Unit)? = null

    /** Marks the tree for a rebuild before its next frame. Any thread. */
    public fun invalidate() {
        dirty = true
    }

    /** Marks the layout stale (a node's size changed without a rebuild). */
    public fun requestLayout() {
        layoutDirty = true
    }

    /** Plays every node's [Node.enter] entrance again from the start (on the next frame). */
    public fun replayEntrance() {
        replayEnter = true
        dirty = true
    }

    /** Whether any overlay is open. */
    public val hasOverlay: Boolean get() = overlays.isNotEmpty()

    /** Whether the topmost overlay wants the world and the screen behind it blurred (a palette). */
    public val overlayBlur: Boolean get() = overlays.isNotEmpty() && overlays[overlays.size - 1].blur

    /** The open overlays, bottom first. */
    public val openOverlays: List<KitOverlay> get() = overlays

    /**
     * Opens [overlay] on top (replacing an open one with the same key). It is built, laid out and drawn after the
     * tree, always on top; Esc and, unless modal, a click outside close it.
     */
    public fun open(overlay: KitOverlay) {
        overlays.removeAll { it.key == overlay.key }
        overlays.add(overlay)
        dirty = true
    }

    /** Closes the overlay with [key]. */
    public fun close(key: String) {
        val o = overlays.firstOrNull { it.key == key } ?: return
        overlays.remove(o)
        o.onClose?.invoke()
        dirty = true
    }

    /** Closes the topmost overlay; false when none is open. */
    public fun closeTop(): Boolean {
        if (overlays.isEmpty()) return false
        close(overlays[overlays.size - 1].key)
        return true
    }

    // ---------------------------------------------------------------- build and layout

    /**
     * Rebuilds and lays out as needed for a [width] x [height] box. Hosts call it once per frame before input and drawing.
     * A new size rebuilds too, so a build may read [width] and [height] to choose a layout.
     */
    public fun update(width: Int, height: Int) {
        if (width != this.width || height != this.height) {
            this.width = width
            this.height = height
            dirty = true
            layoutDirty = true
        }
        if (dirty) rebuild()
        if (layoutDirty) layout()
    }

    private fun rebuild() {
        dirty = false
        val previous = building
        building = this
        buildThread = Thread.currentThread()
        val rootNode: Node
        try {
            val nodes = ArrayList<Node>()
            KitBuilder(nodes).content()
            rootNode = if (nodes.size == 1) nodes[0] else Stack().also { it.kids.addAll(nodes) }
            for (o in overlays) {
                val list = ArrayList<Node>()
                KitBuilder(list).apply(o.content)
                o.root.kids.clear()
                o.root.kids.addAll(list)
            }
        } finally {
            building = previous
            if (previous == null) buildThread = null
        }
        seen.clear()
        focusOrder.clear()
        var enterIndex = 0
        val replay = replayEnter
        replayEnter = false
        val now = Motion.now()
        fun mount(n: Node, parent: Node?, path: String) {
            n.parent = parent
            n.path = path
            seen.add(path)
            var st = retained[path]
            val fresh = st == null || !n.accepts(st)
            if (fresh) {
                st = n.newState()
                retained[path] = st
            }
            n.retained = st
            n.tree = this
            val f = n.forced
            if (f != null) {
                st!!.hovered = f.hover
                st.hover.snap(if (f.hover) 1f else 0f)
                st.pressed = f.press
                st.press.snap(if (f.press) 1f else 0f)
                st.focused = f.focus
                st.focus.snap(if (f.focus) 1f else 0f)
            }
            val e = n.enter
            if (e != null) {
                val index = if (e.stagger) enterIndex++ else 0
                n.enterIndex = index
                if (replay || fresh && replayIfFresh) {
                    st!!.enter.snap(0f)
                    st.enter.to(1f, e.durationMs, e.easing, e.delayMs + index * Tokens.Motion.STAGGER, now)
                }
            }
            if (n.focusable && n.forced == null) focusOrder.add(n)
            val kids = n.children
            if (kids.isEmpty()) return
            val counts = HashMap<Class<*>, Int>()
            for (k in kids) {
                val id = k.key
                val part = if (id != null) {
                    "#$id"
                } else {
                    val c = counts.getOrDefault(k.javaClass, 0)
                    counts[k.javaClass] = c + 1
                    k.javaClass.simpleName + c
                }
                mount(k, n, "$path/$part")
            }
        }
        mount(rootNode, null, "")
        root = rootNode
        for (o in overlays) {
            o.root.overlay = o
            mount(o.root, null, "!" + o.key)
        }
        // While a modal overlay is open, Tab stays inside it.
        val modal = topModal()
        if (modal != null) focusOrder.retainAll { isInside(it, modal.root) }
        retained.keys.retainAll(seen)
        focused = focusPath?.let { p -> focusOrder.firstOrNull { it.path == p } }
        if (focused == null) focusPath = null
        pressed = pressed?.path?.let { p -> findPath(rootNode, p) ?: overlays.firstNotNullOfOrNull { findPath(it.root, p) } }
        if (pressed == null) dragging = false
        tipNode = null
        layoutDirty = true
    }

    /** Whether nodes mounted for the first time after the first build also play their entrance (default: no). */
    public var replayIfFresh: Boolean = false

    private fun layout() {
        layoutDirty = false
        layoutVersion++
        val r = root ?: return
        r.measure(width, height, metrics)
        r.place(0, 0, width, height, metrics)
        for (o in overlays) {
            o.root.measure(width, height, metrics)
            o.root.place(0, 0, width, height, metrics)
        }
    }

    private fun findPath(n: Node, path: String): Node? {
        if (n.path == path) return n
        for (c in n.children) findPath(c, path)?.let { return it }
        return null
    }

    private fun isInside(n: Node, ancestor: Node): Boolean {
        var p: Node? = n
        while (p != null) {
            if (p === ancestor) return true
            p = p.parent
        }
        return false
    }

    private fun topModal(): KitOverlay? {
        for (i in overlays.indices.reversed()) if (overlays[i].modal) return overlays[i]
        return null
    }

    // ---------------------------------------------------------------- hover

    /** Updates hover from the current pointer. Hosts call it once per frame after [update]. */
    public fun updateHover(now: Long = Motion.now()) {
        tipNode = null
        hoverNode = null
        val r = root ?: return
        var blocked = !hasPointer
        // Overlays from the top: a modal one blocks everything under it, a popup blocks what lies under its content.
        for (i in overlays.indices.reversed()) {
            val o = overlays[i]
            hoverPass(o.root, pointerX, pointerY, blocked, now)
            if (o.modal || (!blocked && o.root.contentContains(pointerX, pointerY))) blocked = true
        }
        hoverPass(r, pointerX, pointerY, blocked, now)
        tip.follow(tipNode, now)
    }

    private fun hoverPass(n: Node, px: Float, py: Float, blocked: Boolean, now: Long) {
        val st = n.retained ?: return
        val inside = !blocked && n.contains(px, py)
        if (n.forced != null) {
            // Held in its state by [Node.forced]; only its children follow the pointer.
        } else if (n.hoverable) {
            if (inside != st.hovered) {
                st.hovered = inside
                st.hover.to(if (inside) 1f else 0f, Tokens.Motion.HOVER, now = now)
            }
            if (inside) hoverNode = n
            if (inside && n.tooltip != null) tipNode = n
        } else if (st.hovered) {
            st.hovered = false
            st.hover.snap(0f)
        }
        val kids = n.children
        if (kids.isEmpty()) return
        val childBlocked = blocked || (n.clips && !inside)
        val cy = py + n.scrollOffsetY
        for (i in kids.indices) hoverPass(kids[i], px, cy, childBlocked, now)
    }

    // ---------------------------------------------------------------- pointer

    /** The pointer is at ([x], [y]) logical px. */
    public fun pointerMoved(x: Float, y: Float) {
        hasPointer = true
        pointerX = x
        pointerY = y
    }

    /** The pointer left the tree (or the host has none). */
    public fun pointerLeft() {
        hasPointer = false
    }

    /** A button went down at ([x], [y]); returns whether the tree took it. */
    public fun pointerDown(x: Float, y: Float, button: Int): Boolean {
        pointerMoved(x, y)
        val now = Motion.now()
        for (i in overlays.indices.reversed()) {
            val o = overlays[i]
            val target = pressTarget(o.root, x, y)
            if (target != null) return press(target, x, y, button, now)
            if (o.root.contentContains(x, y) || o.modal) return true
            // A click outside a popup closes it and goes no further.
            close(o.key)
            return true
        }
        val r = root ?: return false
        val target = pressTarget(r, x, y)
        if (target == null) {
            setFocus(null, false)
            return false
        }
        return press(target, x, y, button, now)
    }

    private fun press(target: Node, x: Float, y: Float, button: Int, now: Long): Boolean {
        pressed = target
        val st = target.state
        st.pressed = true
        st.press.to(1f, Tokens.Motion.PRESS, now = now)
        setFocus(if (target.focusable) target else null, false)
        val ly = y + scrollAbove(target)
        dragging = target.pointerDown(x, ly, button)
        return true
    }

    /** A button came up at ([x], [y]). A press that ends over its node is a click. */
    public fun pointerUp(x: Float, y: Float, button: Int): Boolean {
        pointerMoved(x, y)
        val p = pressed ?: return false
        pressed = null
        val st = p.state
        st.pressed = false
        st.press.to(0f, Tokens.Motion.HOVER)
        val ly = y + scrollAbove(p)
        if (dragging) {
            dragging = false
            p.pointerUp(x, ly)
        } else if (p.contains(x, ly)) {
            p.activate()
        }
        return true
    }

    /** The pointer moved to ([x], [y]) with a button held. */
    public fun pointerDragged(x: Float, y: Float): Boolean {
        pointerMoved(x, y)
        val p = pressed ?: return false
        if (dragging) p.pointerDrag(x, y + scrollAbove(p))
        return true
    }

    /** The wheel turned by ([dx], [dy]) notches over ([x], [y]). */
    public fun scroll(x: Float, y: Float, dx: Float, dy: Float): Boolean {
        pointerMoved(x, y)
        val top = topModal()
        if (top != null) return scrollIn(top.root, x, y, dx, dy) || true
        for (i in overlays.indices.reversed()) if (overlays[i].root.contentContains(x, y)) return scrollIn(overlays[i].root, x, y, dx, dy) || true
        val r = root ?: return false
        return scrollIn(r, x, y, dx, dy)
    }

    private fun scrollIn(n: Node, px: Float, py: Float, dx: Float, dy: Float): Boolean {
        if (!n.contains(px, py) && n.clips) return false
        val kids = n.children
        val cy = py + n.scrollOffsetY
        for (i in kids.indices.reversed()) if (scrollIn(kids[i], px, cy, dx, dy)) return true
        return n.contains(px, py) && n.scroll(dx, dy)
    }

    /** The deepest node under ([px], [py]) that takes presses, topmost first. */
    private fun pressTarget(n: Node, px: Float, py: Float): Node? {
        val inside = n.contains(px, py)
        if (!inside && n.clips) return null
        val kids = n.children
        val cy = py + n.scrollOffsetY
        for (i in kids.indices.reversed()) pressTarget(kids[i], px, cy)?.let { return it }
        return if (inside && n.enabled && n.forced == null && n.wantsPress(px, py)) n else null
    }

    /**
     * The total scroll offset of [n]'s ancestors: a pointer y plus this is y in [n]'s coordinates, and [n]'s y minus
     * this is where it shows (for anchoring an overlay to a node inside a scroll).
     */
    public fun scrollAbove(n: Node): Float {
        var s = 0f
        var p = n.parent
        while (p != null) {
            s += p.scrollOffsetY
            p = p.parent
        }
        return s
    }

    // ---------------------------------------------------------------- keys

    /** A key went down; returns whether the tree took it. */
    public fun key(key: Int, modifiers: Int): Boolean {
        val f = focused
        // A node capturing keys (a key-capture button while listening) gets every key first, Esc and Tab included.
        if (f != null && f.capturesKeys && f.key(key, modifiers)) return true
        if (key == Keys.ESCAPE) {
            if (closeTop()) return true
            if (f != null && f.key(key, modifiers)) return true
            onEscape?.invoke()
            return onEscape != null
        }
        if (key == Keys.TAB) {
            moveFocus(if (modifiers and Keys.SHIFT != 0) -1 else 1)
            return true
        }
        if (f != null) {
            if (f.key(key, modifiers)) return true
            if ((key == Keys.ENTER || key == Keys.KP_ENTER || key == Keys.SPACE) && f.activate()) {
                f.state.press.snap(1f)
                f.state.press.to(0f, Tokens.Motion.HOVER)
                return true
            }
        }
        if (key == Keys.LEFT || key == Keys.RIGHT || key == Keys.UP || key == Keys.DOWN) {
            if (f == null) {
                moveFocus(1)
            } else {
                spatial(f, key)
            }
            return true
        }
        return false
    }

    /** A typed character; goes to the focused node. */
    public fun char(codepoint: Int): Boolean = focused?.char(codepoint) ?: false

    /** Moves focus [step] places in Tab order (wrapping), with a visible ring. */
    public fun moveFocus(step: Int) {
        if (focusOrder.isEmpty()) return
        val i = focusOrder.indexOf(focused)
        val next = if (i < 0) (if (step > 0) 0 else focusOrder.size - 1) else Math.floorMod(i + step, focusOrder.size)
        setFocus(focusOrder[next], true)
    }

    /** Focuses [n] (null clears), with the ring shown when [visible]. */
    public fun setFocus(n: Node?, visible: Boolean) {
        val old = focused
        val now = Motion.now()
        if (old !== n && old != null) {
            old.retained?.let {
                it.focused = false
                it.focus.to(0f, Tokens.Motion.QUICK, now = now)
            }
        }
        focused = n
        focusPath = n?.path
        focusVisible = n != null && visible
        if (n != null) {
            val st = n.state
            st.focused = true
            st.focus.to(if (visible) 1f else 0f, Tokens.Motion.QUICK, now = now)
            if (visible) reveal(n)
        }
    }

    private fun reveal(n: Node) {
        var p = n.parent
        while (p != null) {
            if (p is Scroll) p.reveal(n.y, n.y + n.h)
            p = p.parent
        }
    }

    /** Moves focus to the nearest focusable node in the arrow's direction. */
    private fun spatial(from: Node, key: Int) {
        val fx = from.x + from.w / 2f
        val fy = from.y + from.h / 2f - scrollAbove(from)
        var best: Node? = null
        var bestScore = Float.MAX_VALUE
        for (n in focusOrder) {
            if (n === from) continue
            val nx = n.x + n.w / 2f
            val ny = n.y + n.h / 2f - scrollAbove(n)
            val dx = nx - fx
            val dy = ny - fy
            val along: Float
            val across: Float
            if (key == Keys.LEFT || key == Keys.RIGHT) {
                along = if (key == Keys.RIGHT) dx else -dx
                across = kotlin.math.abs(dy)
            } else {
                along = if (key == Keys.DOWN) dy else -dy
                across = kotlin.math.abs(dx)
            }
            if (along <= 1f) continue
            val score = along + across * 2f
            if (score < bestScore) {
                bestScore = score
                best = n
            }
        }
        if (best != null) setFocus(best, true)
    }

    /** True while anything in the tree still animates (hosts may use it to skip work). */
    public fun animating(now: Long = Motion.now()): Boolean {
        val r = root ?: return false
        return animatingIn(r, now) || tip.running(now)
    }

    private fun animatingIn(n: Node, now: Long): Boolean {
        val st = n.retained ?: return false
        if (st.running(now)) return true
        for (c in n.children) if (animatingIn(c, now)) return true
        return false
    }

    internal fun overlayRoots(): List<KitOverlay> = overlays

    /** The current builder context. */
    public companion object {
        /** The tree whose build is running, for [KitState] subscriptions. */
        @JvmStatic
        public var building: KitTree? = null
            internal set

        /** The thread running that build: reads of a [KitState] on other threads never subscribe. */
        @Volatile
        internal var buildThread: Thread? = null
    }
}

/** GLFW key codes the tree handles (the values `InputConstants` has). */
public object Keys {
    /** Tab. */
    public const val TAB: Int = 258

    /** Enter. */
    public const val ENTER: Int = 257

    /** Keypad Enter. */
    public const val KP_ENTER: Int = 335

    /** Space. */
    public const val SPACE: Int = 32

    /** Escape. */
    public const val ESCAPE: Int = 256

    /** Right arrow. */
    public const val RIGHT: Int = 262

    /** Left arrow. */
    public const val LEFT: Int = 263

    /** Down arrow. */
    public const val DOWN: Int = 264

    /** Up arrow. */
    public const val UP: Int = 265

    /** Page up. */
    public const val PAGE_UP: Int = 266

    /** Page down. */
    public const val PAGE_DOWN: Int = 267

    /** Home. */
    public const val HOME: Int = 268

    /** End. */
    public const val END: Int = 269

    /** The Shift modifier bit. */
    public const val SHIFT: Int = 1

    /** The Ctrl modifier bit. */
    public const val CTRL: Int = 2

    /** The Alt modifier bit. */
    public const val ALT: Int = 4

    /** The Super (Windows, Command) modifier bit. */
    public const val SUPER: Int = 8

    /** Backspace. */
    public const val BACKSPACE: Int = 259

    /** Insert. */
    public const val INSERT: Int = 260

    /** Delete. */
    public const val DELETE: Int = 261

    /** The letter keys are [A] + 0..25 ('A'..'Z'), whatever the keyboard layout (a physical key position). */
    public const val A: Int = 65

    /** The digit keys of the main block are [DIGIT_0] + 0..9. */
    public const val DIGIT_0: Int = 48

    /** The function keys are [F1] + 0..11. */
    public const val F1: Int = 290

    /** Keys without a code here arrive as [PLATFORM_BASE] minus Minecraft's key code ([platformCode] recovers it). */
    public const val PLATFORM_BASE: Int = -1000

    /** Minecraft's own key code of a [key] below [PLATFORM_BASE], or -1. */
    public fun platformCode(key: Int): Int = if (key <= PLATFORM_BASE) PLATFORM_BASE - key else -1
}
