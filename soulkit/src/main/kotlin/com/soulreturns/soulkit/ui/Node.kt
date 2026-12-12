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

    /** Text of the tooltip shown while the pointer is over this node. */
    public var tooltip: String? = null

    /**
     * A rich tooltip (title, lines, shortcut keys) drawn instead of [tooltip]'s single line; [tooltip] then holds its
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

    /** Called on a click, or Enter/Space while focused. A node with a click action is hoverable and focusable. */
    public var onClick: (() -> Unit)? = null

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

    /** Sets this node's bounds and lays its content out. */
    internal fun place(x: Int, y: Int, w: Int, h: Int, ctx: LayoutContext) {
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
    public open val hoverable: Boolean get() = onClick != null || tooltip != null

    /** Whether Tab can focus this node. */
    public open val focusable: Boolean get() = onClick != null && enabled

    /** Whether a press on this node is this node's (clickable, draggable): the deepest such node under the pointer gets it. */
    public open val pressable: Boolean get() = onClick != null && enabled

    /** Runs the click action (pointer click, Enter or Space). Returns whether something happened. */
    public open fun activate(): Boolean {
        val action = onClick ?: return false
        if (!enabled) return false
        action()
        return true
    }

    /** Whether a press at ([px], [py]) (inside this node) is this node's; by default when it is [pressable]. */
    public open fun wantsPress(px: Float, py: Float): Boolean = pressable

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

    /**
     * While true and focused, this node gets every key before the tree acts on it, Esc and Tab included (a key-capture
     * button that is listening). Keys it does not take ([key] returns false) go on as usual.
     */
    public open val capturesKeys: Boolean get() = false

    /** A typed character while this node is focused. */
    public open fun char(codepoint: Int): Boolean = false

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

    private companion object {
        val NO_CHILDREN: List<Node> = emptyList()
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
}

/** What layout needs from outside: text measurement. Tests pass their own. */
public interface LayoutContext {
    /** The advance width of [text] in [style] (px, fractional). */
    public fun textWidth(text: String, style: com.soulreturns.soulkit.theme.TypeStyle): Float
}
