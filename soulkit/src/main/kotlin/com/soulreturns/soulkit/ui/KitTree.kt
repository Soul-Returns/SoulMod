package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens

/**
 * A SoulKit UI: a tree built from [content], laid out in a box of [width] x [height] logical px, drawn and fed input
 * by a host ([KitScreen] for a screen; a HUD or another screen can host one too, pointer input optional).
 *
 * Rebuilds happen only where a [KitState] was read: a write rebuilds the [KitBuilder.scope] (or overlay content) that
 * read it, or the whole tree when [content] itself read it, and [invalidate] rebuilds everything. A scope's rebuild
 * lays out only as far up as its new size reaches; a full rebuild, a size change or [requestLayout] lays out
 * everything. Between those, frames only update hover, run animations and draw, and draw nodes that did not change by
 * replaying what they submitted the frame before (no allocation, see [KitDraw]). Identity (and with it [NodeState]:
 * hover, focus, scroll, running animations) survives rebuilds; see [Node].
 *
 * Not thread-safe: build, input and drawing on the client thread. [invalidate] and state writes may come from any thread.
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

    /** Numbers measure passes (a full layout or one local relayout step) for [Node]'s measure records. */
    internal var measurePass = 0

    /** The reader of [content] itself: a state it read rebuilds the whole tree. */
    internal val rootReader: StateReader = StateReader(this, null)

    private val pending = ArrayList<StateReader>()
    private val pendingWork = ArrayList<StateReader>()
    @Volatile private var hasPending = false
    private val replaced = ArrayList<Node>()
    private var mountStamp = 0

    /** The [FrameSync] node whose [FrameSync.beforeMount] or [FrameSync.sync] runs, for [buildLazy]'s reader. */
    private var syncing: Node? = null

    private val retained = HashMap<String, NodeState>()
    internal val focusOrder = ArrayList<Node>()
    private val overlays = ArrayList<KitOverlay>()
    private val frameNodes = ArrayList<FrameSync>()
    private val escapeNodes = ArrayList<EscapeTarget>()
    private var focusStale = false
    private var mountEnter = 0
    private var mountReplay = false
    private var mountNow = 0L
    internal val closingOverlays = ArrayList<KitOverlay>()
    private var restoreFocus: String? = null
    private var restoreVisible = false
    private var focusWithin: Node? = null
    private var requestedKey: Any? = null
    private var requestedVisible = false
    private var keyboardHelp = false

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
    private var pressButton = Keys.MOUSE_LEFT
    private var dragging = false
    private var pressX = 0f
    private var pressY = 0f
    private var focusPath: String? = null

    /** The focused node, if any. */
    public var focused: Node? = null
        private set

    /** Whether the focus ring shows: focus moved by keyboard, not by a click. */
    public var focusVisible: Boolean = false
        private set

    /** The focused or deepest hovered node supplying help, if any. */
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
        val old = overlays.firstOrNull { it.key == overlay.key }
        if (old != null) overlays.remove(old)
        closingOverlays.removeAll { it.key == overlay.key }
        // Focus goes into the overlay after its first layout and back where it was when it closes.
        // An overlay opened while another just closed (a menu item opening a dialog) returns where that one would have.
        val pending = restoreFocus
        overlay.returnFocus = if (old != null) old.returnFocus else pending ?: focusPath
        overlay.returnVisible = if (old != null) old.returnVisible else if (pending != null) restoreVisible else focusVisible
        overlay.pendingFocus = true
        if (overlay.modal || old != null && focused?.let { isInside(it, old.root) } == true) setFocus(null, false)
        overlay.root.startOpen(Motion.now(), animate = old == null)
        overlays.add(overlay)
        dirty = true
    }

    /** Closes the overlay with [key] (it fades out); focus inside it returns to where it was before it opened. */
    public fun close(key: String) {
        val o = overlays.firstOrNull { it.key == key } ?: return
        overlays.remove(o)
        o.root.startClose(Motion.now())
        closingOverlays.add(o)
        val f = focused
        if (f == null || isInside(f, o.root)) {
            restoreFocus = o.returnFocus
            restoreVisible = o.returnVisible
            setFocus(null, false)
        }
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
        if (dirty) {
            rebuild()
        } else if (hasPending) {
            processPending()
        }
        if (layoutDirty) layout()
        if (frameNodes.isNotEmpty()) {
            val now = Motion.now()
            var i = 0
            while (i < frameNodes.size) {
                val f = frameNodes[i]
                syncing = f as? Node
                f.sync(this, metrics, now)
                i++
            }
            syncing = null
            // A node asked for layout while syncing (an animating height): lay out again before this frame's input.
            if (layoutDirty) layout()
        }
        followAnchors()
        if (focusStale) collectFocus()
        settleFocus()
    }

    /** Queues [reader] (a scope, overlay content or bound control whose state changed) for the next [update]. Any thread. */
    internal fun enqueue(reader: StateReader) {
        if (reader.queued) return
        synchronized(pending) {
            if (reader.queued) return
            reader.queued = true
            pending.add(reader)
            hasPending = true
        }
    }

    private fun clearPending() {
        synchronized(pending) {
            for (i in pending.indices) pending[i].queued = false
            pending.clear()
            hasPending = false
        }
    }

    /** Rebuilds the queued scopes (outer ones first) and refreshes queued bound controls, each laid out locally. */
    private fun processPending() {
        val work = pendingWork
        synchronized(pending) {
            for (i in pending.indices) work.add(pending[i])
            pending.clear()
            hasPending = false
        }
        // Outer scopes first: their rebuild replaces queued inner ones, which are then skipped.
        for (i in 1 until work.size) {
            val r = work[i]
            val d = depth(r.owner)
            var j = i - 1
            while (j >= 0 && depth(work[j].owner) > d) {
                work[j + 1] = work[j]
                j--
            }
            work[j + 1] = r
        }
        for (i in work.indices) {
            val r = work[i]
            r.queued = false
            val owner = r.owner ?: continue
            if (owner.unmounted || owner.tree !== this) continue
            if (owner is Scope) {
                rebuildPart(owner, null)
            } else if (owner is OverlayRoot) {
                if (!overlays.contains(owner.overlay)) continue
                rebuildPart(owner, owner.overlay)
            } else {
                owner.boundChanged()
            }
            if (!layoutDirty) relayoutFrom(owner)
        }
        work.clear()
    }

    private fun depth(n: Node?): Int {
        var d = 0
        var p = n?.parent
        while (p != null) {
            d++
            p = p.parent
        }
        return d
    }

    /**
     * Rebuilds the children of [part] (a [Scope], or the root of [overlay]) alone: its block runs again under its own
     * reader, the new children mount at the same paths (taking over retained state), states only the old children
     * held are dropped, and focus and a press move to the new node at the same path.
     */
    private fun rebuildPart(part: Container, overlay: KitOverlay?) {
        val old = replaced
        old.clear()
        val kids = part.kids
        for (i in kids.indices) old.add(kids[i])
        kids.clear()
        for (i in old.indices) markUnmounted(old[i])
        val previous = building
        val previousThread = buildThread
        val previousReader = reader
        building = this
        buildThread = Thread.currentThread()
        try {
            if (overlay != null) buildOverlay(overlay) else (part as Scope).fill()
        } finally {
            building = previous
            buildThread = previousThread
            reader = previousReader
        }
        mountStamp++
        mountEnter = 0
        mountReplay = false
        mountNow = Motion.now()
        mountChildren(part, part.path, false)
        val stamp = mountStamp
        for (i in old.indices) sweep(old[i], stamp)
        old.clear()
        tipNode = null
        collectFocus()
        restoreInputs(part)
    }

    /** Builds [o]'s content into its root under the overlay's own reader (a build must be running). */
    private fun buildOverlay(o: KitOverlay) {
        val r = o.root.reader ?: StateReader(this, o.root).also { o.root.reader = it }
        r.generation++
        reader = r
        KitBuilder(o.root.kids).apply(o.content)
        reader = null
    }

    private fun markUnmounted(n: Node) {
        n.unmounted = true
        val kids = n.children
        for (i in kids.indices) markUnmounted(kids[i])
    }

    /** Drops the retained state of [n]'s subtree where the last mount (stamp [stamp]) did not hand it out again. */
    private fun sweep(n: Node, stamp: Int) {
        val st = n.retained
        if (st != null && st.stamp != stamp && retained[n.path] === st) retained.remove(n.path)
        if (n is FrameSync) frameNodes.remove(n)
        if (n is EscapeTarget) escapeNodes.remove(n)
        val kids = n.children
        for (i in kids.indices) sweep(kids[i], stamp)
    }

    /**
     * Lays out again after [start] changed (a scope rebuilt, a bound control's value): [start] is measured again with
     * the constraints its parent gave it; when every result is the same it is placed again in its own box, else its
     * parent is, and so on up to a root. Nodes outside keep their layout and recorded draws; nodes that move draw anew.
     */
    private fun relayoutFrom(start: Node) {
        var n = start
        while (true) {
            measurePass++
            n.drawVersion++
            if (n.parent == null) {
                // A root (the tree's or an overlay's) always takes the whole box, whatever it measures.
                n.measure(width, height, metrics)
                n.place(0, 0, width, height, metrics)
                return
            }
            if (n.remeasure(metrics)) {
                n.place(n.x, n.y, n.w, n.h, metrics)
                return
            }
            n = n.parent!!
        }
    }

    /** Lays out again every anchored overlay whose anchor moved (a scroll, a relayout), so it follows in the same frame. */
    internal fun followAnchors() {
        for (i in overlays.indices) {
            val o = overlays[i].root
            if (!o.anchorMoved()) continue
            measurePass++
            o.measure(width, height, metrics)
            o.place(0, 0, width, height, metrics)
        }
    }

    internal fun invalidateFocusOrder() {
        focusStale = true
    }

    /** Move into a newly mounted region, or restore its opener, once layout has settled. */
    internal fun focusAfterLayout(region: Node?, path: String?, visible: Boolean) {
        if (hasOverlay) return
        focusWithin = region
        restoreFocus = path
        restoreVisible = visible
    }

    /**
     * Focus and reveal the first focusable node with [key] after the next layout. Use a unique key when opening
     * an inline editor or returning from an overlay. A missing or modal-blocked target consumes the request.
     */
    public fun requestFocus(key: Any, visible: Boolean = focusVisible) {
        requestedKey = key
        requestedVisible = visible
    }

    /** Moves focus into an overlay that just opened, or back to where it was when one closed (after layout). */
    private fun settleFocus() {
        val region = focusWithin
        if (region != null) {
            focusWithin = null
            focusOrder.firstOrNull { isInside(it, region) }?.let { setFocus(it, restoreVisible) }
        }
        val back = restoreFocus
        if (back != null) {
            restoreFocus = null
            focusOrder.firstOrNull { it.path == back }?.let { setFocus(it, restoreVisible) }
        }
        requestedKey?.let { key ->
            requestedKey = null
            focusOrder.firstOrNull { it.key == key && !it.isInert() }?.let {
                setFocus(it, requestedVisible)
                if (!requestedVisible) reveal(it)
            }
        }
        for (i in overlays.indices) {
            val o = overlays[i]
            if (!o.pendingFocus || o.root.retained == null) continue
            o.pendingFocus = false
            if (!o.autoFocus) continue
            val inside = focusOrder.filter { isInside(it, o.root) }
            val target = o.initialFocus?.invoke(inside) ?: if (o.fallbackInitialFocus) inside.firstOrNull() else null
            if (target != null) setFocus(target, o.returnVisible)
        }
    }

    /** The node at [path] in the tree or an open overlay, or null. */
    internal fun nodeAt(path: String): Node? {
        val r = root ?: return null
        return findPath(r, path) ?: overlays.firstNotNullOfOrNull { findPath(it.root, path) }
    }

    /** An interactive popup owns keyboard navigation, even when opened over a dialog. */
    private fun trapFocus() {
        for (i in overlays.indices.reversed()) {
            val o = overlays[i]
            if (!o.modal && (!o.autoFocus || focusOrder.none { isInside(it, o.root) })) continue
            focusOrder.retainAll { isInside(it, o.root) }
            return
        }
    }

    private fun rebuild() {
        dirty = false
        clearPending()
        root?.let { markUnmounted(it) }
        for (i in overlays.indices) markUnmounted(overlays[i].root)
        val previous = building
        val previousThread = buildThread
        val previousReader = reader
        building = this
        buildThread = Thread.currentThread()
        rootReader.generation++
        reader = rootReader
        val rootNode: Node
        try {
            val nodes = ArrayList<Node>()
            KitBuilder(nodes).content()
            rootNode = if (nodes.size == 1) nodes[0] else Stack().also { it.kids.addAll(nodes) }
            for (o in overlays) {
                o.root.kids.clear()
                buildOverlay(o)
            }
        } finally {
            building = previous
            buildThread = previousThread
            reader = previousReader
        }
        mountStamp++
        focusOrder.clear()
        frameNodes.clear()
        escapeNodes.clear()
        focusStale = false
        mountEnter = 0
        mountReplay = replayEnter
        replayEnter = false
        mountNow = Motion.now()
        mountNode(rootNode, null, "", false)
        root = rootNode
        for (o in overlays) {
            o.root.overlay = o
            mountNode(o.root, null, "!" + o.key, false)
        }
        trapFocus()
        val stamp = mountStamp
        retained.values.removeIf { it.stamp != stamp }
        restoreInputs(null)
        tipNode = null
        layoutDirty = true
    }

    private fun restoreInputs(part: Container?) {
        val old = focused
        if (old != null && (part == null || old.unmounted)) {
            val next = focusOrder.firstOrNull { it.path == focusPath && !it.isInert() }
            focused = next
            if (next == null) {
                old.state.focused = false
                old.state.focus.snap(0f)
                focusPath = null
                focusVisible = false
                keyboardHelp = false
            }
        }
        val p = pressed ?: return
        if (part != null && !p.unmounted) return
        val next = if (part == null) nodeAt(p.path) else findPath(part, p.path)
        if (next == null || next.isInert() || !next.enabled) cancelPress(p) else pressed = next
    }

    private fun cancelPress(p: Node) {
        p.state.pressed = false
        p.state.press.snap(0f)
        pressed = null
        dragging = false
    }

    /** Whether nodes mounted for the first time after the first build also play their entrance (default: no). */
    public var replayIfFresh: Boolean = false

    private fun mountNode(n: Node, parent: Node?, path: String, lazy: Boolean) {
        n.parent = parent
        n.path = path
        n.unmounted = false
        var st = retained[path]
        val fresh = st == null || !n.accepts(st)
        if (fresh) {
            st = n.newState()
            retained[path] = st
        }
        st!!.stamp = mountStamp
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
            val index = if (e.stagger) mountEnter++ else 0
            n.enterIndex = index
            if (mountReplay || fresh && replayIfFresh) {
                st!!.enter.snap(0f)
                st.enter.to(1f, e.durationMs, e.easing, e.delayMs + index * Tokens.Motion.STAGGER, mountNow)
            }
        }
        if (n.inert) focusStale = true
        if (n.focusable && n.forced == null) {
            // A lazily mounted node lands in the middle of the Tab order: the order is collected anew instead.
            if (lazy) focusStale = true else focusOrder.add(n)
        }
        if (n is EscapeTarget) escapeNodes.add(n)
        if (n is FrameSync) {
            frameNodes.add(n)
            val previous = syncing
            syncing = n
            try {
                n.beforeMount(this)
            } finally {
                syncing = previous
            }
        }
        mountChildren(n, path, lazy)
    }

    private fun mountChildren(n: Node, path: String, lazy: Boolean) {
        val kids = n.children
        for (i in kids.indices) {
            val k = kids[i]
            val id = k.key
            val part = if (id != null) {
                "#$id"
            } else {
                var c = 0
                for (j in 0 until i) if (kids[j].key == null && kids[j].javaClass == k.javaClass) c++
                k.javaClass.simpleName + c
            }
            mountNode(k, n, "$path/$part", lazy)
        }
    }

    // ---------------------------------------------------------------- lazy mounting

    /**
     * Runs [block] as part of this tree's build and returns the nodes it declared, not yet mounted. A [KitState] read
     * subscribes the scope currently building, or the nearest scope of the [FrameSync] node being mounted or synced;
     * else the tree. For containers that build children outside the tree's build: a virtualized list builds only the
     * rows in view, as they scroll in. State-bound controls and explicit [KitBuilder.scope] blocks subscribe locally.
     */
    public fun buildLazy(block: KitBuilder.() -> Unit): List<Node> {
        val previous = building
        val previousThread = buildThread
        val previousReader = reader
        building = this
        buildThread = Thread.currentThread()
        reader = if (previous === this && previousReader != null) previousReader else nearestReader(syncing)
        try {
            val nodes = ArrayList<Node>()
            KitBuilder(nodes).block()
            return nodes
        } finally {
            building = previous
            buildThread = previousThread
            reader = previousReader
        }
    }

    private fun nearestReader(from: Node?): StateReader {
        var n = from
        while (n != null) {
            n.scopeReader?.let { return it }
            n = n.parent
        }
        return rootReader
    }

    /**
     * Mounts [child], already in [parent]'s children, outside a rebuild: it gets its identity (the same path a rebuild
     * would give it: `#key` or its type and index among same-type siblings) and the retained state at that identity, as
     * if it had been built with the tree. Its subtree is mounted too; focusable nodes join the Tab order. The container
     * places it itself (layout does not run for it). Key children whose position among siblings changes.
     */
    public fun mountLazy(child: Node, parent: Node) {
        val id = child.key
        val part = if (id != null) {
            "#$id"
        } else {
            var c = 0
            for (s in parent.children) {
                if (s === child) break
                if (s.key == null && s.javaClass == child.javaClass) c++
            }
            child.javaClass.simpleName + c
        }
        mountEnter = 0
        mountReplay = false
        mountNow = Motion.now()
        mountNode(child, parent, parent.path + "/" + part, true)
    }

    /**
     * Unmounts [child] (taken out of its parent's children by the caller) outside a rebuild: the retained state of its
     * subtree is dropped, and focus or a press inside it ends. A virtualized list calls it for rows that left the view.
     */
    public fun unmountLazy(child: Node) {
        dropRetained(child)
        focusStale = true
    }

    private fun dropRetained(n: Node) {
        n.unmounted = true
        val st = n.retained
        if (st != null && retained[n.path] === st) retained.remove(n.path)
        if (n === focused) {
            focused = null
            focusPath = null
            focusVisible = false
            keyboardHelp = false
        }
        if (n === pressed) {
            pressed = null
            dragging = false
        }
        if (n is FrameSync) frameNodes.remove(n)
        if (n is EscapeTarget) escapeNodes.remove(n)
        val kids = n.children
        for (i in kids.indices) dropRetained(kids[i])
    }

    private fun collectFocus() {
        focusStale = false
        focusOrder.clear()
        root?.let { collectFocusIn(it) }
        for (o in overlays) collectFocusIn(o.root)
        trapFocus()
        if (focused?.isInert() == true) setFocus(null, false)
        val p = pressed
        if (p != null && p.isInert()) cancelPress(p)
    }

    private fun collectFocusIn(n: Node) {
        if (n.retained == null || n.inert) return
        if (n.focusable && n.forced == null) focusOrder.add(n)
        val kids = n.children
        for (i in kids.indices) collectFocusIn(kids[i])
    }

    private fun layout() {
        layoutDirty = false
        layoutVersion++
        measurePass++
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
        if (keyboardHelp) tipNode = focused?.takeIf { it.tooltip != null }
        tipNode = tipNode?.takeIf { onHelpLayer(it) }
        tip.follow(tipNode, now, keyboardHelp)
    }

    private fun onHelpLayer(n: Node): Boolean = overlays.isEmpty() || isInside(n, overlays.last().root)

    internal fun ownsNativeTooltip(n: Node): Boolean =
        n === (if (keyboardHelp) focused else hoverNode) && onHelpLayer(n)

    private fun hoverPass(n: Node, px: Float, py: Float, blocked: Boolean, now: Long) {
        val st = n.retained ?: return
        val inside = !blocked && !n.inert && n.contains(px, py)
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
        val childBlocked = blocked || n.inert || (n.clips && !inside)
        val cy = py + n.scrollOffsetY
        // A child that covers the pointer (a floating drawer) hides the siblings drawn before it from the pointer.
        var cover = -1
        if (!childBlocked) {
            for (i in kids.indices.reversed()) {
                if (!kids[i].inert && kids[i].retained != null && kids[i].occludes(px, cy)) {
                    cover = i
                    break
                }
            }
        }
        for (i in kids.indices) hoverPass(kids[i], px, cy, childBlocked || i < cover, now)
    }

    // ---------------------------------------------------------------- pointer

    /** The pointer is at ([x], [y]) logical px. */
    public fun pointerMoved(x: Float, y: Float) {
        if (x != pointerX || y != pointerY) keyboardHelp = false
        hasPointer = true
        pointerX = x
        pointerY = y
    }

    /** The pointer left the tree (or the host has none). */
    public fun pointerLeft() {
        hasPointer = false
    }

    /**
     * The [Keys] modifier bits held at the last [pointerDown] (Shift+click extends a text selection); 0 when the host
     * passes none.
     */
    public var pointerModifiers: Int = 0
        private set

    /**
     * A button went down at ([x], [y]) with [modifiers] ([Keys.SHIFT], …) held; returns whether the tree took it. [button]
     * is SoulKit's ([Keys.MOUSE_LEFT], [Keys.MOUSE_RIGHT], [Keys.MOUSE_MIDDLE], 3+ side buttons), not Minecraft's.
     */
    public fun pointerDown(x: Float, y: Float, button: Int, modifiers: Int = 0): Boolean {
        if (pressed != null && button != pressButton) return true
        pointerModifiers = modifiers
        keyboardHelp = false
        pointerMoved(x, y)
        val now = Motion.now()
        for (i in overlays.indices.reversed()) {
            val o = overlays[i]
            val target = pressTarget(o.root, x, y)
            if (target != null) return press(target, x, y, button, now)
            if (o.root.contentContains(x, y) || o.modal) return true
            // A submenu and its parents share a pointer region, but never pass clicks to the page underneath.
            if (i > 0 && o.menuParentKey() == overlays[i - 1].key) continue
            close(o.key)
            return true
        }
        // A right click opens the context menu of the node under the pointer, if it or an ancestor has one.
        if (button == Keys.MOUSE_RIGHT && openContextMenuAt(x, y)) return true
        val r = root ?: return false
        val target = pressTarget(r, x, y)
        if (target == null) {
            setFocus(null, false)
            return false
        }
        return press(target, x, y, button, now)
    }

    private fun press(target: Node, x: Float, y: Float, button: Int, now: Long): Boolean {
        target.immediatePress?.let { action ->
            setFocus(if (target.focusable) target else null, false)
            action(button)
            return true
        }
        // Consume unsupported clicks over controls so they cannot reach a slot underneath.
        if (!target.acceptsButton(button)) return true
        pressed = target
        pressButton = button
        pressX = x
        pressY = y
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
        if (button != pressButton) return true
        pressed = null
        val st = p.state
        st.pressed = false
        st.press.to(0f, Tokens.Motion.HOVER)
        val ly = y + scrollAbove(p)
        if (dragging) {
            dragging = false
            p.pointerUp(x, ly)
        } else if (button == Keys.MOUSE_LEFT && p.contains(x, ly)) {
            clicks++
            lastClicked = "$clicks ${p.javaClass.simpleName} ${p.narration().orEmpty()}"
            p.activate()
        }
        return true
    }

    /** The pointer moved to ([x], [y]) with a button held. */
    public fun pointerDragged(x: Float, y: Float): Boolean {
        pointerMoved(x, y)
        val p = pressed ?: return false
        if (dragging) {
            p.pointerDrag(x, y + scrollAbove(p))
        } else if (pressButton == Keys.MOUSE_LEFT && Math.hypot((x - pressX).toDouble(), (y - pressY).toDouble()) > ADOPT_DISTANCE) {
            adoptDrag(p, x, y)
        }
        return true
    }

    /** Hands a press that started moving to the nearest [DragAdopter] ancestor that takes it (a sortable list). */
    private fun adoptDrag(p: Node, x: Float, y: Float) {
        var a = p.parent
        while (a != null) {
            if (a is DragAdopter && a.enabled) {
                val s = scrollAbove(a)
                if (a.adopt(p, pressX, pressY + s)) {
                    val st = p.state
                    st.pressed = false
                    st.press.to(0f, Tokens.Motion.HOVER)
                    pressed = a
                    dragging = true
                    a.pointerDrag(x, y + s)
                    return
                }
            }
            a = a.parent
        }
    }

    /** The wheel turned by ([dx], [dy]) notches over ([x], [y]); Shift turns a vertical wheel sideways. */
    public fun scroll(x: Float, y: Float, dx: Float, dy: Float, modifiers: Int = 0): Boolean {
        pointerMoved(x, y)
        val sideways = modifiers and Keys.SHIFT != 0 && dx == 0f
        val sx = if (sideways) dy else dx
        val sy = if (sideways) 0f else dy
        // From the top: a popup under the pointer takes the wheel (a dropdown's list over a dialog); a modal takes it all.
        for (i in overlays.indices.reversed()) {
            val o = overlays[i]
            if (o.root.contentContains(x, y) || o.modal) return scrollIn(o.root, x, y, sx, sy) || true
        }
        val r = root ?: return false
        return scrollIn(r, x, y, sx, sy)
    }

    private fun scrollIn(n: Node, px: Float, py: Float, dx: Float, dy: Float): Boolean {
        if (n.inert || !n.contains(px, py) && n.clips) return false
        val kids = n.children
        val cy = py + n.scrollOffsetY
        for (i in kids.indices.reversed()) if (scrollIn(kids[i], px, cy, dx, dy)) return true
        return n.contains(px, py) && n.scroll(dx, dy)
    }

    /** The deepest node under ([px], [py]) that takes presses, topmost first. */
    private fun pressTarget(n: Node, px: Float, py: Float): Node? {
        if (n.inert) return null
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

    /**
     * Every mounted node that says something (its narration, or a text node's text) in draw order: the root's nodes, then
     * each open overlay's. For test drivers and debug dumps; allocates, never call it per frame.
     */
    public fun inspect(): List<NodeInfo> {
        val out = ArrayList<NodeInfo>()
        val all = intArrayOf(0, 0, width, height)
        root?.let { inspect(it, 0f, 0, all, false, out) }
        for (i in overlays.indices) inspect(overlays[i].root, 0f, i + 1, all, false, out)
        return out
    }

    /** The text of the tooltip showing now, or null: for test drivers and debug dumps, with [inspect]. */
    public fun shownTooltip(): String? = tip.shownText(Motion.now())

    private var clicks = 0

    /**
     * The last click: a running count, the node's kind and its narration (`"12 Button What's new, button"`), or null.
     * Shows that a press reached its node even when the node's action changes nothing; for test drivers and dumps.
     */
    public var lastClicked: String? = null
        private set

    private fun inspect(n: Node, scroll: Float, layer: Int, clip: IntArray, heldAbove: Boolean, out: ArrayList<NodeInfo>) {
        val st = n.retained ?: return
        val y = Math.round(n.y - scroll)
        val held = heldAbove || n.forced != null || n.inert
        val text = n.narration()
        if (!text.isNullOrBlank()) {
            val cx = n.x + n.w / 2
            val cy = y + n.h / 2
            val visible = n.w > 0 && n.h > 0 && cx >= clip[0] && cx < clip[2] && cy >= clip[1] && cy < clip[3]
            val interactive = !held && (n.focusable || n.pressable || n.tooltip != null || n.richTooltip != null)
            out.add(NodeInfo(n.javaClass.simpleName, text, n.x, y, n.w, n.h, layer, visible, n.enabled, interactive, held, st.focused, st.hovered))
        }
        val inner = if (n.clips) intArrayOf(maxOf(clip[0], n.x), maxOf(clip[1], y), minOf(clip[2], n.x + n.w), minOf(clip[3], y + n.h)) else clip
        val kids = n.children
        for (i in kids.indices) inspect(kids[i], scroll + n.scrollOffsetY, layer, inner, held, out)
    }

    // ---------------------------------------------------------------- keys

    /** A key went down; returns whether the tree took it. */
    public fun key(key: Int, modifiers: Int): Boolean {
        val f = focused
        // A node capturing keys (a key-capture button while listening) gets every key first, Esc and Tab included.
        if (f != null && f.capturesKeys && f.key(key, modifiers)) return true
        if (key == Keys.ESCAPE) {
            if (tip.dismiss(Motion.now())) return true
            if (closeTop()) return true
            if (f != null && f.key(key, modifiers)) return true
            // Then the innermost open panel that closes on Esc (a drawer), before the screen.
            for (i in escapeNodes.indices.reversed()) {
                val target = escapeNodes[i]
                if (!(target as Node).isInert() && target.escape()) return true
            }
            onEscape?.invoke()
            return onEscape != null
        }
        if (key == Keys.TAB) {
            moveFocus(if (modifiers and Keys.SHIFT != 0) -1 else 1)
            return true
        }
        if (key == Keys.F1 + 9 && modifiers and Keys.SHIFT != 0 && f != null && openContextMenuFor(f)) return true
        if (f != null) {
            if (f.key(key, modifiers)) return true
            if ((key == Keys.ENTER || key == Keys.KP_ENTER || key == Keys.SPACE) && f.activate()) {
                f.state.press.snap(1f)
                f.state.press.to(0f, Tokens.Motion.HOVER)
                return true
            }
        }
        // The top overlay's own keys (a dialog's Enter) after the focused node passed on them.
        if (overlays.isNotEmpty() && overlays[overlays.size - 1].onKey?.invoke(key, modifiers) == true) return true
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
        if (focusStale) collectFocus()
        if (focusOrder.isEmpty()) return
        val i = focusOrder.indexOf(focused)
        var next = if (i < 0) (if (step > 0) 0 else focusOrder.size - 1) else Math.floorMod(i + step, focusOrder.size)
        repeat(focusOrder.size) {
            val candidate = focusOrder[next]
            if (VirtualList.tabStop(candidate, focused)) {
                setFocus(candidate, true)
                return
            }
            next = Math.floorMod(next + if (step > 0) 1 else -1, focusOrder.size)
        }
    }

    /** Focuses [n] (null clears), with the ring shown when [visible]. */
    public fun setFocus(n: Node?, visible: Boolean) {
        if (n != null && n.isInert()) return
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
        keyboardHelp = focusVisible
        if (n != null) {
            val st = n.state
            st.focused = true
            st.focus.to(if (visible) 1f else 0f, Tokens.Motion.QUICK, now = now)
            if (visible) reveal(n)
        }
        if (old !== n && old is TextField) old.lostFocus()
    }

    private fun reveal(n: Node) {
        var target = n
        var p = n.parent
        while (p != null) {
            if (p is Scroll) {
                p.reveal(target.y, target.y + target.h)
                target = p
            }
            p = p.parent
        }
    }

    /** Moves focus to the nearest focusable node in the arrow's direction. */
    private fun spatial(from: Node, key: Int) {
        if (focusStale) collectFocus()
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

    /** A key released; goes to the focused node (ends a hold-to-repeat control's hold). */
    public fun keyUp(key: Int): Boolean = focused?.keyUp(key) ?: false

    /** The current builder context. */
    public companion object {
        /** The tree whose build is running, for [KitState] subscriptions. */
        @JvmStatic
        public var building: KitTree? = null
            internal set

        /** The thread running that build: reads of a [KitState] on other threads never subscribe. */
        @Volatile
        internal var buildThread: Thread? = null

        /** The innermost scope being built (or [KitTree.rootReader] for a tree build), client thread only. */
        internal var reader: StateReader? = null

        /** The innermost reader for this thread's build; reads on any other thread never subscribe. */
        internal fun currentReader(): StateReader? {
            if (buildThread !== Thread.currentThread()) return null
            return reader ?: building?.rootReader
        }

        /** Px a press moves before a [DragAdopter] ancestor may take it over. */
        internal const val ADOPT_DISTANCE: Double = 4.0
    }
}

/** A node that closes on Esc while open (a drawer): asked after overlays and the focused node, innermost first. */
internal interface EscapeTarget {
    /** Closes this node's open part; false when nothing was open. */
    fun escape(): Boolean
}

/**
 * A container that takes over a press on one of its descendants once the pointer moved (a sortable list): the
 * descendant's click is cancelled and this node gets the drag ([Node.pointerDrag], [Node.pointerUp]).
 */
internal interface DragAdopter {
    /** Whether this node takes the press that started on [from] at ([x], [y]) (this node's coordinates). */
    fun adopt(from: Node, x: Float, y: Float): Boolean
}

/**
 * A node the tree calls back around mounting and once per frame: a container that builds some children itself instead
 * of in the tree's build (a virtualized list builds only the rows in view) or that lays out again while it animates (a
 * collapsing section). Build children with [KitTree.buildLazy], mount and unmount them with [KitTree.mountLazy] and
 * [KitTree.unmountLazy]. Hosts need nothing extra: [KitTree.update] runs the calls.
 */
public interface FrameSync {
    /**
     * Called while the tree mounts this node in a rebuild (its [Node.state] is set), before its children are mounted:
     * add the children to show (with [KitTree.buildLazy]) to the node's own child list here, so a rebuild keeps the
     * retained state of those the last frame showed. Do not call [KitTree.mountLazy] here; the rebuild mounts them.
     */
    public fun beforeMount(tree: KitTree) {}

    /**
     * Called once per frame from [KitTree.update], after layout: build, mount and place what came into view, unmount what
     * left, or [KitTree.requestLayout] while a size animates (layout then runs again in the same update).
     */
    public fun sync(tree: KitTree, ctx: LayoutContext, now: Long)
}

/**
 * SoulKit's input codes (GLFW's values): the keys, modifier bits and mouse buttons the tree handles. Hosts translate
 * Minecraft's codes, which are SDL's from 26.3, into these (`KitInput`).
 */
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

    /** The left (primary) mouse button. */
    public const val MOUSE_LEFT: Int = 0

    /** The right (secondary) mouse button: opens context menus. */
    public const val MOUSE_RIGHT: Int = 1

    /** The middle mouse button (wheel click). */
    public const val MOUSE_MIDDLE: Int = 2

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
