package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle

/** Marks the SoulKit DSL so inner blocks do not reach outer builders by accident. */
@DslMarker
public annotation class KitDsl

/**
 * Collects the nodes a build block declares. Every function adds one node and returns it, so modifiers chain:
 * `text("Hi").grow()`. Container functions run their block to fill the container.
 */
@KitDsl
public class KitBuilder internal constructor(private val into: MutableList<Node>) {
    /** Adds [node] (a component of your own) and returns it. */
    public fun <T : Node> add(node: T): T {
        into.add(node)
        return node
    }

    /**
     * Adds [node], a container of your own (a [Flex] subclass drawing its own background, say), filled with the
     * children [block] declares, and returns it.
     */
    public fun <T : Container> add(node: T, block: KitBuilder.() -> Unit): T = container(node, block)

    private fun <T : Container> container(node: T, block: KitBuilder.() -> Unit): T {
        KitBuilder(node.kids).block()
        return add(node)
    }

    /** A row: children left to right with [gap] px between them. */
    public fun row(gap: Int = 0, align: Align = Align.CENTER, justify: Justify = Justify.START, block: KitBuilder.() -> Unit): Flex =
        container(Flex(true, gap, align, justify), block)

    /** A column: children top to bottom with [gap] px between them. */
    public fun column(gap: Int = 0, align: Align = Align.STRETCH, justify: Justify = Justify.START, block: KitBuilder.() -> Unit): Flex =
        container(Flex(false, gap, align, justify), block)

    /** Children on top of each other. */
    public fun stack(alignX: Align = Align.STRETCH, alignY: Align = Align.STRETCH, block: KitBuilder.() -> Unit): Stack =
        container(Stack(alignX, alignY), block)

    /** Children centered in all the space this node gets. */
    public fun center(block: KitBuilder.() -> Unit): Stack = container(Stack(Align.CENTER, Align.CENTER), block)

    /** A grid of [columns] (and [rows]) tracks. */
    public fun grid(columns: List<Track>, rows: List<Track> = emptyList(), gap: Int = 0, rowGap: Int = gap, block: KitBuilder.() -> Unit): Grid =
        container(Grid(columns, rows, gap, rowGap), block)

    /** A vertical scroll area; give it a height ([fixedHeight], [grow] in a column, or a fixed parent). */
    public fun scroll(block: KitBuilder.() -> Unit): Scroll = container(Scroll(), block)

    /**
     * A rebuild boundary: a column (with [gap] and [align]) built by [block] on its own. A [KitState] read inside
     * [block] rebuilds only this scope when it changes, not the screen around it; the rest of the tree keeps its nodes,
     * layout and recorded draws, and layout reaches only as far up as the scope's new size does. The rule: **read a
     * state in the smallest scope that shows it** (a label showing a value, the list a search filters), and give
     * controls the state itself (`slider(state)`, `textField(state)`, `toggle(state)`, `checkbox(state)`), which redraw
     * without rebuilding anything. Scopes nest; an outer rebuild runs the inner blocks again. Modifiers set on the
     * returned node stay; modifiers set inside [block] are part of what it rebuilds.
     */
    public fun scope(gap: Int = 0, align: Align = Align.STRETCH, block: KitBuilder.() -> Unit): Scope {
        val s = Scope(gap, align, block)
        s.fill()
        return add(s)
    }

    /** Flexible empty space (CSS `margin-left: auto`). */
    public fun spacer(grow: Float = 1f): Spacer = add(Spacer().also { it.grow = grow })

    /** Empty space of exactly [w] x [h] px. */
    public fun gap(w: Int = 0, h: Int = 0): Spacer = add(Spacer().also { it.width = w; it.height = h })

    /** A surface (window, tile-like card, field, popup) holding a column of children. */
    public fun surface(style: SurfaceStyle = SurfaceStyle.WINDOW, gap: Int = 0, block: KitBuilder.() -> Unit): SurfaceBox =
        container(SurfaceBox(style, gap), block)

    /**
     * A leaf of [w] x [h] px that draws itself with [draw] (full access to the drawing core). [redraw] states when it
     * draws: [Redraw.ON_CHANGE] records the output once and replays it until the tree rebuilds or lays out again;
     * [Redraw.EVERY_FRAME] runs [draw] every frame (it reads the time or the pointer).
     */
    public fun custom(w: Int, h: Int, redraw: Redraw, draw: (KitDraw, Node) -> Unit): CustomNode =
        add(CustomNode(redraw, draw).also { it.width = w; it.height = h })

    // ---------------------------------------------------------------- components

    /** A row (or column) on a rounded background that can light up on hover ([Box]). */
    public fun box(
        radius: Float,
        fill: Int,
        ring: Int = 0,
        hoverFill: Int = 0,
        hoverRing: Int = 0,
        halo: Int = 0,
        horizontal: Boolean = true,
        gap: Int = 0,
        block: KitBuilder.() -> Unit,
    ): Box = container(Box(horizontal, gap, radius, fill, ring, hoverFill, hoverRing, halo), block)

    /** One line (or, with [wrap], a paragraph) of [text] in [style]; [color] defaults to the style's level. */
    public fun text(text: String, style: TypeStyle = Tokens.Type.BODY, color: Int? = null, wrap: Boolean = false, maxLines: Int = Int.MAX_VALUE): TextNode =
        add(TextNode(text, style, color, wrap, maxLines))

    /** A paragraph of [runs] (colors and weights per run), wrapping in its width. */
    public fun rich(runs: List<Run>, style: TypeStyle = Tokens.Type.BODY, color: Int? = null, wrap: Boolean = true): RichTextNode =
        add(RichTextNode(runs, style, color, wrap))

    /** A caption: small caps label in the accent's label color (the mock's `.cap`). */
    public fun caption(text: String, color: Int? = null): TextNode = text(text, Tokens.Type.CAPTION, color)

    /** [icon] at [size] px in [color] (defaults to dim text). */
    public fun icon(icon: KitIcon, size: Int = 16, color: Int? = null, stroke: Float = Tokens.Stroke.ICON): IconNode = add(IconNode(icon, size, color, stroke))

    /** A button with [label] (and an [icon] before it); [variant] picks the look. */
    public fun button(label: String, icon: KitIcon? = null, variant: ButtonVariant = ButtonVariant.DEFAULT, onClick: () -> Unit): Button =
        add(Button(label, icon, variant).also { it.onClick = onClick })

    /** A square button showing only [icon]; [label] is its tooltip and narration. */
    public fun iconButton(icon: KitIcon, label: String, spin: Boolean = false, onClick: () -> Unit): Button =
        add(Button("", icon, ButtonVariant.ICON).also { it.onClick = onClick; it.tooltip = label; it.label = label; it.spin = spin })

    /** A switch showing [on]; a click (or Enter/Space) calls [onChange] with the new value. */
    public fun toggle(on: Boolean, label: String, onChange: (Boolean) -> Unit): Toggle = add(Toggle(on, onChange).also { it.label = label })

    /**
     * A switch bound to [state]: it shows the state's value and a click writes it (then calls [onChange], if given).
     * The page around it does not rebuild when the value changes; only the switch redraws.
     */
    public fun toggle(state: KitState<Boolean>, label: String, onChange: ((Boolean) -> Unit)? = null): Toggle {
        val t = Toggle(state.peek()) { v -> state.value = v; onChange?.invoke(v) }
        t.source = state
        t.bindState(state)
        t.label = label
        return add(t)
    }

    /**
     * A tile: a lit card in [tint] with a header (icon box, [title], [sub], an optional [chip] at the right and an arrow
     * that appears on hover) and [body] below. [compact] is the tools grid's one-row form. Without [arrow] the header
     * keeps still on hover (a chip holding a switch); [selected] marks the tile whose details show elsewhere (an accent
     * wash and ring).
     */
    public fun tile(
        tint: Int,
        icon: KitIcon,
        title: String,
        sub: String? = null,
        subDot: Int = 0,
        compact: Boolean = false,
        arrow: Boolean = true,
        selected: Boolean = false,
        chip: (KitBuilder.() -> Unit)? = null,
        onClick: (() -> Unit)? = null,
        body: (KitBuilder.() -> Unit)? = null,
    ): Tile {
        val t = Tile(tint, compact)
        t.arrow = arrow
        t.selected = selected
        val head = TileHead(t, icon, title, sub).also { it.subDot = subDot }
        if (chip != null) KitBuilder(head.kids).chip()
        t.kids.add(head)
        if (body != null) KitBuilder(t.kids).body()
        t.onClick = onClick
        t.label = title
        return add(t)
    }

    /** A chip: a small caps label on a [tint] wash; [dot] adds a pulsing dot (the mock's LIVE). */
    public fun chip(text: String, tint: Int = Tokens.Accent.BASE, dot: Boolean = false, style: ChipStyle = ChipStyle.WASH, textColor: Int? = null): Chip =
        add(Chip(text, tint, dot, style).also { it.textColor = textColor })

    /** A count badge: [count] on a solid [tint] pill, or on a wash when not [solid]. */
    public fun badge(count: Int, tint: Int = Tokens.Accent.BASE, solid: Boolean = true): Badge = add(Badge(count, tint, solid))

    /** A pulsing status dot in [tint]. */
    public fun dot(tint: Int, pulse: Boolean = true): Dot = add(Dot(tint, pulse))

    /** A keycap label (`Esc`, `Ctrl K`). */
    public fun kbd(text: String): Kbd = add(Kbd(text))
}

/** A text run of a [RichTextNode]: [text] with its own [color] (null: the node's) and weight. */
public class Run(
    /** The run's text. */
    public val text: String,
    /** Its color, or null for the paragraph's. */
    public val color: Int? = null,
    /** Semibold when true. */
    public val bold: Boolean = false,
    /** Inline code: a single chip, including any spaces. */
    public val code: Boolean,
) {
    /** A plain or bold run without a chip. */
    public constructor(text: String, color: Int? = null, bold: Boolean = false) : this(text, color, bold, false)
}

// ---------------------------------------------------------------- modifiers

/** Sets [Node.key]. */
public fun <T : Node> T.key(key: Any): T = apply { this.key = key }

/** Takes [weight] shares of free space along the container's axis. */
public fun <T : Node> T.grow(weight: Float = 1f): T = apply { grow = weight }

/** Fixed size in px ([AUTO] keeps one axis free). */
public fun <T : Node> T.sized(w: Int, h: Int = AUTO): T = apply { width = w; height = h }

/** Fixed width in px. */
public fun <T : Node> T.fixedWidth(w: Int): T = apply { width = w }

/** Fixed height in px. */
public fun <T : Node> T.fixedHeight(h: Int): T = apply { height = h }

/** Size limits in px. */
public fun <T : Node> T.limits(minW: Int = 0, minH: Int = 0, maxW: Int = UNBOUNDED, maxH: Int = UNBOUNDED): T = apply {
    minWidth = minW; minHeight = minH; maxWidth = maxW; maxHeight = maxH
}

/** Padding on every side. */
public fun <T : Node> T.pad(all: Int): T = apply { padding = Insets.all(all) }

/** Padding per side. */
public fun <T : Node> T.pad(left: Int, top: Int, right: Int, bottom: Int): T = apply { padding = Insets(left, top, right, bottom) }

/** Padding left and right ([h]) and top and bottom ([v]). */
public fun <T : Node> T.padHV(h: Int, v: Int): T = apply { padding = Insets.of(h, v) }

/** Own cross-axis alignment. */
public fun <T : Node> T.alignSelf(a: Align): T = apply { alignSelf = a }

/** Grid span. */
public fun <T : Node> T.span(cols: Int = 1, rows: Int = 1): T = apply { colSpan = cols; rowSpan = rows }

/** Wrapping help for pointer dwell and keyboard focus. */
public fun <T : Node> T.tooltip(text: String): T = apply { tooltip = text }

/** Narration label. */
public fun <T : Node> T.label(text: String): T = apply { label = text }

/** Entrance. */
public fun <T : Node> T.enter(enter: Enter): T = apply { this.enter = enter }

/** Click action. */
public fun <T : Node> T.onClick(action: () -> Unit): T = apply { onClick = action }

/**
 * Activates on primary pointer down rather than release, also on Enter/Space when focused.
 * Use for time-sensitive controls where a drag away cannot cancel the action.
 */
public fun <T : Node> T.onPress(allowRight: Boolean = false, action: () -> Unit): T = apply {
    onClick = action
    immediatePress = { if (it == Keys.MOUSE_LEFT || allowRight && it == Keys.MOUSE_RIGHT) action() }
}

/**
 * Pointer-only hit target for a game board. Replaces click activation, does not capture the pointer,
 * and accepts overlapping presses. [action] receives the SoulKit button index, not the platform code.
 */
public fun <T : Node> T.onButtonPress(
    allowRight: Boolean = false,
    allowAny: Boolean = false,
    action: (Int) -> Unit,
): T = apply {
    onClick = null
    immediatePress = { if (allowAny || it == Keys.MOUSE_LEFT || allowRight && it == Keys.MOUSE_RIGHT) action(it) }
}

/** Enabled or not. */
public fun <T : Node> T.enabled(enabled: Boolean): T = apply { this.enabled = enabled }

/** Lets the node shrink below its natural width in a tight row. */
public fun <T : Node> T.shrinks(): T = apply { shrink = true }

/**
 * Holds the node in an interaction state without input (a gallery's states row, a screenshot, a test): [hover],
 * [press] and [focus] (with its ring), the pointer taken to be at [pointerX] of its width (which option of a multi-part
 * control shows hovered). The node takes no input while forced. See [Forced].
 */
public fun <T : Node> T.force(hover: Boolean = false, press: Boolean = false, focus: Boolean = false, pointerX: Float = 0.72f): T =
    apply { forced = Forced(hover, press, focus, pointerX) }
