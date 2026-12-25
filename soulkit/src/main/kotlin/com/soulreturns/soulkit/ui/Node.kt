package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.theme.Tokens

/**
 * One element of a SoulKit tree: a container with layout or a leaf. Build code creates nodes (through the DSL, see
 * [KitBuilder]) and sets their modifiers; the tree measures, places, draws and routes input to them. Nodes are cheap and
 * recreated on every rebuild; what must outlive a rebuild (hover, focus, scroll position, field text, running animations)
 * lives in [state], which the tree hands to the node at the same identity: the parent's identity plus [key], or the
 * node's type and its position among siblings of that type when it has no key.
 *
 * Coordinates are logical px (the UI-scale pose is the host's), absolute within the tree; scroll containers shift their
 * content with the pose, so a node's [x]/[y] are its unscrolled position.
 */
public abstract class Node {
    /** Identity among siblings; give one to nodes whose position among siblings changes between builds. */
    public var key: Any? = null

    /** Fixed width in px, or [AUTO]. */
    public var width: Int = AUTO

    /** Fixed height in px, or [AUTO]. */
    public var height: Int = AUTO

    /** Smallest width in px. */
    public var minWidth: Int = 0

    /** Smallest height in px. */
    public var minHeight: Int = 0

    /** Largest width in px. */
    public var maxWidth: Int = UNBOUNDED

    /** Largest height in px. */
    public var maxHeight: Int = UNBOUNDED

    /** Share of a row's or column's free space this node takes along the container's axis (CSS flex-grow). */
    public var grow: Float = 0f

    /** Whether this node gives up width when its row is too narrow (text that ellipsizes). */
    public var shrink: Boolean = false

    /** Space inside the edge. */
    public var padding: Insets = Insets.NONE

    /** This node's own cross-axis alignment, overriding its container's. */
    public var alignSelf: Align? = null

    /** Grid columns this node spans. */
    public var colSpan: Int = 1

    /** Grid rows this node spans. */
    public var rowSpan: Int = 1

    /** Help shown on pointer dwell or keyboard focus. Plain text wraps to fit the viewport. */
    public var tooltip: String? = null

    /**
     * A rich tooltip (title, lines, shortcut keys) drawn instead of [tooltip]; [tooltip] then holds its
     * plain text (hover detection and narration). Set both with `tooltip { … }`.
     */
    public var richTooltip: KitTooltip? = null

    /** The entries of the menu a right click on this node (or Shift+F10 while it is focused) opens; set with [contextMenu]. */
    public var contextMenu: (MenuBuilder.() -> Unit)? = null

    /** What the narrator says for this node when it is focused or hovered; components fill in their text. */
    public var label: String? = null

    /** How this node enters when the screen opens, or null. */
    public var enter: Enter? = null

    /** Whether this node reacts to input; a disabled node draws dimmed and takes no focus. */
    public var enabled: Boolean = true

    /** Leave the subtree mounted for layout and drawing, but exclude it from input and focus. */
    internal var inert: Boolean = false
        set(value) {
            if (value == field) return
            field = value
            tree?.invalidateFocusOrder()
        }

    internal fun isInert(): Boolean {
        var node: Node? = this
        while (node != null) {
            if (node.inert) return true
            node = node.parent
        }
        return false
    }

    /** Called on a click, or Enter/Space while focused. A node with a click action is hoverable and focusable. */
    public var onClick: (() -> Unit)? = null
    internal var immediatePress: ((Int) -> Unit)? = null

    /**
     * Pins this node's interaction state (see [Forced]): it shows hovered, pressed or focused regardless of the pointer
     * and keyboard, and takes no input. For galleries, documentation and tests; set it with [force].
     */
    public var forced: Forced? = null

    /** The tree this node is mounted in (set when mounted). */
    public var tree: KitTree? = null
        internal set

    /** Left edge after layout. */
    public var x: Int = 0
        internal set

    /** Top edge after layout. */
    public var y: Int = 0
        internal set

    /** Width after layout. */
    public var w: Int = 0
        internal set

    /** Height after layout. */
    public var h: Int = 0
        internal set

    /** The container holding this node, null for a root. */
    public var parent: Node? = null
        internal set

    internal var mw = 0
    internal var mh = 0

    /** The narrowest width this node can be laid out at without cutting its content (CSS min-content), after measuring. */
    public var minContent: Int = 0
        private set

    internal var path = ""
    internal var enterIndex = -1
    internal var retained: NodeState? = null

    /** Set when a rebuild replaced this node or a lazy unmount took it out; mounting clears it. */
    internal var unmounted = false

    /** A state-bound control's own subscription (see [bindState]); null for other nodes. */
    internal var binding: StateReader? = null

    /** The reader a [Scope] or an overlay's content builds under; null for other nodes. */
    internal open val scopeReader: StateReader? get() = null

    /**
     * Subscribes this node alone to [state] (a state-bound control): a write redraws and re-measures it through
     * [boundChanged], without any rebuild. Only while a tree builds on its thread; outside a build nothing subscribes.
     */
    internal fun bindState(state: KitState<*>) {
        val t = KitTree.building ?: return
        if (KitTree.buildThread !== Thread.currentThread()) return
        val r = StateReader(t, this)
        binding = r
        state.subscribe(r, null)
    }

    /** The state this control is bound to changed (client thread): show the new value. Layout runs after it. */
    internal open fun boundChanged() {
        drawVersion++
    }

    /** The state that survives rebuilds (valid once the node is mounted, i.e. during layout, drawing and input). */
    public val state: NodeState get() = retained ?: error("node not mounted")

    /** Child nodes, in draw order. */
    public open val children: List<Node> get() = NO_CHILDREN

    /** The retained state of this node type; components with more state return a subclass. */
    public open fun newState(): NodeState = NodeState()

    /** Whether [state] is of the type this node needs (a node of another type at the same identity gets a fresh one). */
    public open fun accepts(state: NodeState): Boolean = state.javaClass == NodeState::class.java

    // ---------------------------------------------------------------- layout

    /** Measures this node within [maxW] x [maxH] px; the result is in [mw]/[mh]. */
    internal fun measure(maxW: Int, maxH: Int, ctx: LayoutContext) {
        val fixedW = if (width >= 0) width else -1
        val fixedH = if (height >= 0) height else -1
        val innerW = ((if (fixedW >= 0) fixedW else minOf(maxW, maxWidth)) - padding.horizontal).coerceAtLeast(0)
        val innerH = ((if (fixedH >= 0) fixedH else minOf(maxH, maxHeight)) - padding.vertical).coerceAtLeast(0)
        val content = measureContent(innerW, innerH, ctx)
        val w = if (fixedW >= 0) fixedW else (Size.w(content) + padding.horizontal).coerceIn(minWidth, maxOf(minWidth, maxWidth))
        val h = if (fixedH >= 0) fixedH else (Size.h(content) + padding.vertical).coerceIn(minHeight, maxOf(minHeight, maxHeight))
        mw = w
        mh = h
        minContent = if (fixedW >= 0) fixedW else (minContentWidth(Size.w(content), ctx) + padding.horizontal).coerceIn(minWidth, maxOf(minWidth, maxWidth))
        log(maxW, maxH)
    }

    // The distinct measure calls of the last layout pass (constraints and results, up to [LOG] of them), so a part of the
    // tree can be laid out again alone: replaying them tells whether the parent would see any difference.
    private var logPass = -1
    private var logCount = 0
    private var logLast = 0
    private var c0w = 0
    private var c0h = 0
    private var r0w = 0
    private var r0h = 0
    private var r0m = 0
    private var c1w = 0
    private var c1h = 0
    private var r1w = 0
    private var r1h = 0
    private var r1m = 0
    private var c2w = 0
    private var c2h = 0
    private var r2w = 0
    private var r2h = 0
    private var r2m = 0

    private fun log(maxW: Int, maxH: Int) {
        val pass = tree?.measurePass ?: return
        if (logPass != pass) {
            logPass = pass
            logCount = 0
        }
        val n = minOf(logCount, LOG)
        for (i in 0 until n) {
            if (logW(i) == maxW && logH(i) == maxH) {
                setLog(i, maxW, maxH)
                logLast = i
                return
            }
        }
        if (logCount >= LOG) {
            logCount = LOG + 1
            return
        }
        setLog(logCount, maxW, maxH)
        logLast = logCount
        logCount++
    }

    private fun logW(i: Int): Int = if (i == 0) c0w else if (i == 1) c1w else c2w

    private fun logH(i: Int): Int = if (i == 0) c0h else if (i == 1) c1h else c2h

    private fun setLog(i: Int, cw: Int, ch: Int) {
        if (i == 0) {
            c0w = cw; c0h = ch; r0w = mw; r0h = mh; r0m = minContent
        } else if (i == 1) {
            c1w = cw; c1h = ch; r1w = mw; r1h = mh; r1m = minContent
        } else {
            c2w = cw; c2h = ch; r2w = mw; r2h = mh; r2m = minContent
        }
    }

    /**
     * Measures this node again with every constraint its parent measured it with in the last pass (the last one last,
     * so its children end as that pass left them) and returns whether every result is the same: then the parent's
     * layout stands and this node can be placed again in its box alone. False when there is no usable record. The
     * caller starts a new measure pass first.
     */
    internal fun remeasure(ctx: LayoutContext): Boolean {
        val n = logCount
        if (n == 0 || n > LOG) return false
        val last = logLast
        // The records are overwritten while measuring: keep them in locals (three slots at most).
        val w0 = c0w; val h0 = c0h; val a0 = r0w; val b0 = r0h; val m0 = r0m
        val w1 = c1w; val h1 = c1h; val a1 = r1w; val b1 = r1h; val m1 = r1m
        val w2 = c2w; val h2 = c2h; val a2 = r2w; val b2 = r2h; val m2 = r2m
        var same = true
        for (k in 0..n) {
            val i = if (k == n) last else k
            if (k < n && i == last) continue
            if (i == 0) {
                measure(w0, h0, ctx)
                if (mw != a0 || mh != b0 || minContent != m0) same = false
            } else if (i == 1) {
                measure(w1, h1, ctx)
                if (mw != a1 || mh != b1 || minContent != m1) same = false
            } else {
                measure(w2, h2, ctx)
                if (mw != a2 || mh != b2 || minContent != m2) same = false
            }
        }
        return same
    }

    /** The size of the content (without padding) within [maxW] x [maxH], packed with [Size.of]. */
    protected open fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = 0L

    /**
     * The narrowest content width (without padding) this node can take without cutting what it shows, given its
     * [natural] measured content width. A control never gets narrower than its content, so the default is [natural];
     * one-line text that [shrink]s returns 0 (it ellipsizes), wrapping text its longest word, containers combine their
     * children's [minContent]. [shrink] lets a node give up width down to this, never below. Called at the end of
     * [measure], after [measureContent] measured the children.
     */
    protected open fun minContentWidth(natural: Int, ctx: LayoutContext): Int = natural

    /** Packs a measured content size (for [measureContent] overrides). */
    protected fun size(w: Int, h: Int): Long = Size.of(w.coerceAtLeast(0), h.coerceAtLeast(0))

    /** Sets this node's bounds and lays its content out. A new box draws anew (recorded draws hold positions). */
    internal fun place(x: Int, y: Int, w: Int, h: Int, ctx: LayoutContext) {
        if (x != this.x || y != this.y || w != this.w || h != this.h) drawVersion++
        this.x = x
        this.y = y
        this.w = w
        this.h = h
        layoutContent(ctx)
    }

    /** Places the children inside the content box ([contentX]..). */
    protected open fun layoutContent(ctx: LayoutContext) {}

    /** Measures [child] (for container subclasses). */
    protected fun measureChild(child: Node, maxW: Int, maxH: Int, ctx: LayoutContext): Unit = child.measure(maxW, maxH, ctx)

    /** Places [child] (for container subclasses). */
    protected fun placeChild(child: Node, x: Int, y: Int, w: Int, h: Int, ctx: LayoutContext): Unit = child.place(x, y, w, h, ctx)

    /** A child's measured width (after [measureChild]). */
    protected fun measuredW(child: Node): Int = child.mw

    /** A child's measured height (after [measureChild]). */
    protected fun measuredH(child: Node): Int = child.mh

    /** Left edge of the content box. */
    public val contentX: Int get() = x + padding.left

    /** Top edge of the content box. */
    public val contentY: Int get() = y + padding.top

    /** Width of the content box. */
    public val contentW: Int get() = (w - padding.horizontal).coerceAtLeast(0)

    /** Height of the content box. */
    public val contentH: Int get() = (h - padding.vertical).coerceAtLeast(0)

    // ---------------------------------------------------------------- drawing

    /** Draws what lies under the children (backgrounds). */
    public open fun drawSelf(d: KitDraw) {}

    /** Draws the children; containers that clip or shift override this. */
    public open fun drawChildren(d: KitDraw) {
        val c = children
        for (i in c.indices) d.drawNode(c[i])
    }

    /** Draws what lies over the children (borders, badges). */
    public open fun drawOver(d: KitDraw) {}

    /** Px this node is drawn moved up (hover lift); drawing only, hit areas stay. */
    public open fun lift(now: Long): Float = 0f

    /** Scale this node is drawn at around its center (press); drawing only. */
    public open fun drawScale(now: Long): Float = 1f

    /** Corner radius of this node's shape, for its focus ring. */
    public open val radius: Float get() = Tokens.Radius.CONTROL

    /** Px at the bottom of this node its focus ring leaves out (a message drawn under a field's box). */
    public open val ringInsetBottom: Int get() = 0

    /** Whether the tree draws its focus ring around this node (a menu list shows its active row instead). */
    public open val drawsFocusRing: Boolean get() = true

    /**
     * Whether this node's own drawing changes at [now] without a state transition (a pulse, a light following the
     * pointer, a ticker, a custom draw): such a node is drawn anew every frame instead of replaying the last one.
     */
    public open fun dynamic(now: Long): Boolean = false

    /** Bump when something this node draws changed without a rebuild or layout (typed text), so it is drawn anew. */
    public var drawVersion: Int = 0

    internal var cache: DrawCache? = null

    // ---------------------------------------------------------------- input

    /** Whether the tree tracks hover for this node ([NodeState.hover]). */
    public open val hoverable: Boolean get() = onClick != null || immediatePress != null || tooltip != null

    /** Whether Tab can focus this node. */
    public open val focusable: Boolean get() = onClick != null && enabled

    /** Whether a press on this node is this node's (clickable, draggable): the deepest such node under the pointer gets it. */
    public open val pressable: Boolean get() = (onClick != null || immediatePress != null) && enabled

    /** Runs the click action (pointer click, Enter or Space). Returns whether something happened. */
    public open fun activate(): Boolean {
        val action = onClick ?: return false
        if (!enabled) return false
        action()
        return true
    }

    /** Whether a press at ([px], [py]) (inside this node) is this node's; by default when it is [pressable]. */
    public open fun wantsPress(px: Float, py: Float): Boolean = pressable

    /** Buttons handled by [pointerDown]. Context menus are dispatched separately, before this check. */
    public open fun acceptsButton(button: Int): Boolean = button == Keys.MOUSE_LEFT

    /** A button went down at ([px], [py]) on this node (the press target). Return true to take a drag. */
    public open fun pointerDown(px: Float, py: Float, button: Int): Boolean = false

    /** The pointer moved to ([px], [py]) while this node holds the drag. */
    public open fun pointerDrag(px: Float, py: Float) {}

    /** The drag ended. */
    public open fun pointerUp(px: Float, py: Float) {}

    /** The wheel turned over this node; return true when taken. */
    public open fun scroll(dx: Float, dy: Float): Boolean = false

    /** A key while this node is focused; return true when taken (arrows not taken move focus). */
    public open fun key(key: Int, modifiers: Int): Boolean = false

    /** A key released while this node is focused; return true when taken (ends a hold-to-repeat control's hold). */
    public open fun keyUp(key: Int): Boolean = false

    /**
     * While true and focused, this node gets every key before the tree acts on it, Esc and Tab included (a key-capture
     * button that is listening). Keys it does not take ([key] returns false) go on as usual.
     */
    public open val capturesKeys: Boolean get() = false

    /** A typed character while this node is focused. */
    public open fun char(codepoint: Int): Boolean = false

    /**
     * Whether this node takes typed characters while focused ([char]): the host then asks the platform for text input,
     * which Minecraft 26.3 and later (SDL) deliver only while asked.
     */
    public open val takesText: Boolean get() = false

    /** The text the narrator reads for this node. */
    public open fun narration(): String? = label ?: tooltip

    /** "[name], [role]" for the narrator, or only the role when the node has no name. */
    protected fun named(name: String?, role: String): String = if (name.isNullOrEmpty()) role else "$name, $role"

    /** Whether ([px], [py]) (in this node's coordinates) is inside it. */
    public open fun contains(px: Float, py: Float): Boolean = px >= x && py >= y && px < x + w && py < y + h

    /** Whether this node shifts its children by a scroll offset (they are hit-tested and drawn shifted). */
    internal open val scrollOffsetY: Float get() = 0f

    /** Whether this node clips its children to its bounds. */
    internal open val clips: Boolean get() = false

    /**
     * Whether this node covers ([px], [py]) for the siblings drawn before it (a drawer floating over a grid): they then
     * show no hover there. Press and wheel already go to the topmost node; this is for hover.
     */
    internal open fun occludes(px: Float, py: Float): Boolean = false

    private companion object {
        val NO_CHILDREN: List<Node> = emptyList()
        const val LOG = 3
    }
}

/**
 * What a node keeps across rebuilds. The standard transitions are here and run by themselves: the tree sets [hovered],
 * [pressed] and [focused] and starts the tweens; components only read the tween values while drawing.
 */
public open class NodeState {
    /** 0..1: the pointer is over the node. */
    public val hover: Tween = Tween(0f)

    /** 0..1: a button is held on the node. */
    public val press: Tween = Tween(0f)

    /** 0..1: the node has keyboard focus (with a visible ring). */
    public val focus: Tween = Tween(0f)

    /** 0..1: entrance progress (1 when the node has no entrance). */
    public val enter: Tween = Tween(1f)

    /** Whether the pointer is over the node. */
    public var hovered: Boolean = false
        internal set

    /** Whether a button is held on the node. */
    public var pressed: Boolean = false
        internal set

    /** Whether the node has keyboard focus. */
    public var focused: Boolean = false
        internal set

    /** Whether any transition still runs at [now] (subclasses add theirs). */
    public open fun running(now: Long): Boolean = hover.running(now) || press.running(now) || focus.running(now) || enter.running(now)

    /** The mount that last gave this state to a node; a rebuild drops the states it did not hand out. */
    internal var stamp = 0
}

/** What layout needs from outside: text measurement. Tests pass their own. */
public interface LayoutContext {
    /** The advance width of [text] in [style] (px, fractional). */
    public fun textWidth(text: String, style: com.soulreturns.soulkit.theme.TypeStyle): Float
}
