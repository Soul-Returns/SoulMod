package com.soulreturns.features.profileviewer.gui.kit

import com.soulreturns.config.gui.render.Kerning
import com.soulreturns.config.gui.render.SoulPanel
import net.minecraft.world.item.ItemStack
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Profile Viewer's card toolkit, in one sentence: a section **builds** a small tree of [Node]s
 * every frame (pure, no side effects), the shell **measures** it at the body width and **paints** it
 * into the scrolled body. Nothing in a section knows a scroll offset, an absolute y or a GL detail.
 *
 * Why a tree instead of the old two-pass canvas: the mock's layouts are width-driven (auto-fill grids,
 * spans, shortest-column masonry, wrapping tile rows), so a card's height depends on the column
 * width the grid gives it. A tree can measure any child at any width as often as the layout needs;
 * a cursor-based canvas could not. Click handlers are the only place side effects are allowed:
 * they run on a click, never while drawing.
 */

/** Text measurement, all a node needs to size itself. Soul px. */
interface KitMeasure {
    fun width(text: String, size: Float, bold: Boolean = false): Int

    /** Unrounded [width]: what runs of one line ([Rich]) add up, so they sit like one string. */
    fun widthF(text: String, size: Float, bold: Boolean = false): Float = width(text, size, bold).toFloat()

    /** Kerning of the font [text] uses for [bold], so runs of one font kern across their boundary. */
    fun kerning(bold: Boolean): Kerning? = null

    /** Width of a letter-spaced label ([tracking] in em, as CSS `letter-spacing`). */
    fun trackedWidth(text: String, size: Float, tracking: Float, bold: Boolean = true): Int
}

/**
 * Corner shapes for [KitCanvas.rect] (named, so no render pipeline leaks into section code). A shape drawn with a gap
 * inside a rounded parent takes [nested]'s code instead of a named one, so its radius follows [SoulPanel.nested].
 */
object Corner {
    const val SQUARE = 0
    const val SMALL = 1
    const val MEDIUM = 2
    const val LARGE = 3
    const val PILL = 4

    /** A [nested] radius that is none of the named shapes: `CUSTOM + radius * 4`. */
    private const val CUSTOM = 16

    /** The corner radius of [corner] in px (a [SoulPanel] radius; [SoulPanel.PILL] for a pill). */
    fun radius(corner: Int): Float = when {
        corner == SMALL -> SoulPanel.SMALL
        corner == MEDIUM -> SoulPanel.MEDIUM
        corner == LARGE -> SoulPanel.LARGE
        corner == PILL -> SoulPanel.PILL
        corner >= CUSTOM -> (corner - CUSTOM) / 4f
        else -> 0f
    }

    /**
     * The shape of a child [own] (a rounded shape drawn with a gap) whose edges lie [left], [top], [right] and [bottom] px
     * inside a [parent]-rounded box (counting the parent's border). Only the corner the child sits in pairs with the
     * parent's: the nearer side of each axis gives that corner's two gaps, the larger one is [SoulPanel.nested]'s
     * distance, and a child whose gaps differ by more than a factor of 2 (or lies in the middle of a side) keeps [own].
     * Square and pill children keep their shape.
     */
    fun nested(parent: Int, left: Int, top: Int, right: Int, bottom: Int, own: Int = parent): Int {
        if (own == SQUARE || own == PILL) return own
        val gapX = min(left, right)
        val gapY = min(top, bottom)
        if (max(gapX, gapY) > 2 * min(gapX, gapY)) return own
        val r = SoulPanel.nested(radius(parent), max(gapX, gapY).toFloat(), radius(own))
        val q = (r * 4f).roundToInt()
        return when {
            r < 0f -> PILL
            q == 0 -> SQUARE
            q == (SoulPanel.SMALL * 4f).roundToInt() -> SMALL
            q == (SoulPanel.MEDIUM * 4f).roundToInt() -> MEDIUM
            q == (SoulPanel.LARGE * 4f).roundToInt() -> LARGE
            else -> CUSTOM + q
        }
    }
}

/** States of [KitCanvas.playerModel]. */
object PlayerModel {
    /** This canvas cannot draw models (tests); draw the fallback. */
    const val UNAVAILABLE = 0
    const val LOADING = 1
    const val READY = 2
    const val FAILED = 3
}

/**
 * The surface nodes paint on, implemented by the screen. Soul-logical px. Hover, clicks and tooltips
 * are already clipped to the scrolled body: a node simply asks.
 */
interface KitCanvas : KitMeasure {
    /** Top and bottom of the visible body: nodes fully outside may skip painting. */
    val viewTop: Int
    val viewBottom: Int

    /** Wall clock for countdowns and pulses. */
    val nowMs: Long

    /** Per-section interactive state (segments, toggles, search fields). */
    val state: ViewState

    fun rect(x0: Int, y0: Int, x1: Int, y1: Int, color: Int, corner: Int = Corner.MEDIUM)

    /**
     * A [corner]-rounded [fill] with a 1 px [border] inside its edge. Screens draw it as one concentric
     * [com.soulreturns.config.gui.render.SoulPanel] (the fill's corners follow the border's inner curve); this default
     * stacks two rects for canvases that only record draws.
     */
    fun panel(x0: Int, y0: Int, x1: Int, y1: Int, fill: Int, border: Int, corner: Int = Corner.MEDIUM) {
        rect(x0, y0, x1, y1, border, corner)
        rect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, fill, corner)
    }

    /**
     * A [color] fill [out] px around a [corner]-rounded box, concentric with it (screens round it by the box's radius
     * plus [out]); this default draws it at the box's own corner for canvases that only record draws.
     */
    fun halo(x0: Int, y0: Int, x1: Int, y1: Int, color: Int, out: Int, corner: Int = Corner.MEDIUM) =
        rect(x0 - out, y0 - out, x1 + out, y1 + out, color, corner)

    /**
     * An accent stripe ([sx0], [sy0])-([sx1], [sy1]) as a slice of the [corner]-rounded card ([x0], [y0])-([x1], [y1]) it
     * sits on, so its ends follow the card's corners; this default draws the stripe square for canvases that only record
     * draws.
     */
    fun slice(x0: Int, y0: Int, x1: Int, y1: Int, corner: Int, sx0: Int, sy0: Int, sx1: Int, sy1: Int, color: Int) =
        rect(sx0, sy0, sx1, sy1, color, Corner.SQUARE)

    /** One line of plain text, vertically centered between [top] and [bottom]. */
    fun text(text: String, x: Int, top: Int, bottom: Int, color: Int, size: Float, bold: Boolean = false)

    /**
     * One run of a multi-run line ([Rich]): drawn at the line's [x] (snapped once, as a single [text]
     * call snaps it) plus the run's exact offset [dx], vertically as [text]. The default rounds the
     * offset (recorders in tests); the screen draws it exactly.
     */
    fun textRun(text: String, x: Int, dx: Float, top: Int, bottom: Int, color: Int, size: Float, bold: Boolean = false) =
        text(text, x + kotlin.math.round(dx).toInt(), top, bottom, color, size, bold)

    /** Letter-spaced uppercase label centered on ([cx], [cy]) (chips, table headers). */
    fun tracked(text: String, cx: Int, cy: Int, color: Int, size: Float, tracking: Float, bold: Boolean = true)

    /** A line icon `textures/gui/icons/<name>.png`, tinted. */
    fun icon(name: String, x: Int, y: Int, size: Int, color: Int)

    /** A real item (Hypixel `item_model` textures) drawn [size] px square, with its count. */
    fun item(stack: ItemStack, x: Int, y: Int, size: Int, count: Boolean = true)

    /** A player's face from the skin cache (the default skin until theirs loads). */
    fun face(uuidUndashed: String, x: Int, y: Int, size: Int)

    /** Pointer inside the rect, inside the body, and no popover or modal on top. */
    fun hovered(x0: Int, y0: Int, x1: Int, y1: Int): Boolean

    /** Run [action] when the rect is clicked (clipped to the body). */
    fun onClick(x0: Int, y0: Int, x1: Int, y1: Int, action: () -> Unit)

    /** A Soul tooltip for the hovered rect; [key] keeps a live value from restarting the delay. */
    fun tooltip(x0: Int, y0: Int, x1: Int, y1: Int, lines: List<String>, key: String? = null)

    /** The item's vanilla tooltip, at the pointer. */
    fun itemTooltip(stack: ItemStack)

    /** A single-line text field bound to [ViewState.field]([key]). */
    fun field(key: String, x0: Int, y0: Int, x1: Int, y1: Int, placeholder: String)

    /** [field] with [trailing] px at its right kept free of text, for a count drawn inside the frame. */
    fun field(key: String, x0: Int, y0: Int, x1: Int, y1: Int, placeholder: String, trailing: Int) = field(key, x0, y0, x1, y1, placeholder)

    /** Switches the viewer to another section (`ctx.open` from inside a click). */
    fun openSection(id: String)

    /**
     * Scrolls the body so [y0]..[y1] (this frame's px) is in view, once per [token]: a node may ask every frame
     * while its jump lasts and the player can still scroll away. Bodies that do not scroll ignore it.
     */
    fun reveal(token: String, y0: Int, y1: Int) = Unit

    /** A vertical gradient fill ([top] to [bottom] color) with [corner]; a plain [top] fill where gradients are not drawn. */
    fun gradient(x0: Int, y0: Int, x1: Int, y1: Int, top: Int, bottom: Int, corner: Int = Corner.MEDIUM) = rect(x0, y0, x1, y1, top, corner)

    /**
     * Starts a new draw layer: everything after it draws above everything before. Cards call it first, so
     * vanilla's per-element overlap scan only walks one card's elements instead of the whole body's.
     */
    fun layer() = Unit

    /**
     * The player's full-body model sized to the box (head to feet), wearing [armor] (helmet to boots; null or empty = none),
     * turning toward the pointer. Drawn only once the skin is ready; returns the [PlayerModel] state so
     * the caller draws its own fallback (head on a silhouette while loading, the silhouette on failure).
     */
    fun playerModel(uuidUndashed: String, name: String, x0: Int, y0: Int, x1: Int, y1: Int, armor: List<ItemStack?>?): Int = PlayerModel.UNAVAILABLE
}

/**
 * A piece of the section body. [measure] must be pure (it runs any number of times per frame at
 * different widths); [paint] draws at the given box. Nodes are per-frame values: build, lay out, drop.
 */
abstract class Node {
    /** Grid columns this node takes inside a [GridNode]; [FULL] = the whole row. */
    open val span: Int get() = 1

    private var cachedW = -1
    private var cachedH = 0

    /** Height at width [w], memoized per frame (a grid asks the same width more than once). */
    fun height(m: KitMeasure, w: Int): Int {
        if (w != cachedW) {
            cachedH = measure(m, w)
            cachedW = w
        }
        return cachedH
    }

    protected abstract fun measure(m: KitMeasure, w: Int): Int

    abstract fun paint(c: KitCanvas, x: Int, y: Int, w: Int, h: Int)

    companion object {
        const val FULL = Int.MAX_VALUE
    }
}

/**
 * Interactive state of the open player, owned by the screen and kept across frames, profile switches
 * and section changes (cleared on a new player). Keys are namespaced by section id by [Ui], so two
 * sections never collide.
 */
class ViewState {
    private val values = HashMap<String, String>()
    private val fields = HashMap<String, com.soulreturns.ui.screen.SoulTextField>()

    fun get(key: String): String? = values[key]

    fun set(key: String, value: String) {
        values[key] = value
    }

    fun flag(key: String): Boolean = values[key] == "1"

    fun toggle(key: String) {
        values[key] = if (flag(key)) "0" else "1"
    }

    /** The text field behind [key], created empty on first use. */
    fun field(key: String): com.soulreturns.ui.screen.SoulTextField = fields.getOrPut(key) { com.soulreturns.ui.screen.SoulTextField() }

    /** The text in [key]'s field ("" when never typed in). */
    fun text(key: String): String = fields[key]?.text.orEmpty()

    /** The field that has focus, if any. */
    fun focusedField(): com.soulreturns.ui.screen.SoulTextField? = fields.values.firstOrNull { it.focused }

    fun blurFields() {
        fields.values.forEach { it.focused = false }
    }

    fun clear() {
        values.clear()
        fields.clear()
    }
}
