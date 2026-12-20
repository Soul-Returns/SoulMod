package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.EdgeFade
import com.soulreturns.soulkit.render.KitSprite
import com.soulreturns.soulkit.render.KitSprites
import com.soulreturns.soulkit.render.Shadows
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.render.Surfaces
import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.ShadowStyle
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.text.VanillaText
import com.soulreturns.soulkit.text.VanillaTextStyle
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence

/**
 * Records the GUI elements submitted while [sink] is set (a mixin on `GuiRenderState.addGuiElement` feeds it), so a node
 * that did not change replays last frame's elements instead of building new ones.
 */
internal object KitCapture {
    /** Where submitted elements go while a node draws; null when nothing records. Render thread only. */
    @JvmField
    public var sink: ArrayList<GuiElementRenderState>? = null

    /**
     * Set when something other than a GUI element (vanilla text, an item, a picture-in-picture) was submitted while
     * [sink] recorded: those never reach the recording, so that node must draw afresh next frame instead of replaying.
     * Render thread only.
     */
    @JvmField
    public var live: Boolean = false

    /**
     * Bumped on every resource reload (F3+T, a pack change): recordings from before hold texture views and atlas
     * sprites the reload replaced, so no node replays one; each draws afresh once.
     */
    @Volatile
    @JvmStatic
    public var generation: Int = 0
        private set

    /** Drops every recording (they are drawn anew on their next frame). Called by SoulKit's resource reload listener. */
    public fun invalidateAll() {
        generation++
    }
}

/** One node's recorded elements and what they were drawn under. */
internal class DrawCache {
    val under = ArrayList<GuiElementRenderState>(4)
    val over = ArrayList<GuiElementRenderState>(2)
    val pose = FloatArray(6)
    var alpha = -1f
    var scissor: ScreenRectangle? = null
    var layoutVersion = -1
    var themeVersion = -1
    var drawVersion = -1
    var interaction = 0
    var generation = -1
    var valid = false
}

/**
 * The drawing context a node gets: the extractor, the tree's theme, the frame time, the inherited opacity and clip, and
 * drawing helpers that apply both. Coordinates are the tree's logical px under the host's pose. One per tree, reused
 * every frame.
 */
public class KitDraw internal constructor(
    /** The tree being drawn. */
    public val tree: KitTree,
) {
    /** The extractor of this frame. */
    public lateinit var g: GuiGraphicsExtractor
        private set

    /** The frame time ([com.soulreturns.soulkit.motion.Motion.now]). */
    public var now: Long = 0L
        private set

    /** Opacity inherited from the nodes being drawn (entrances fade whole subtrees); the helpers apply it. */
    public var alpha: Float = 1f
        internal set

    /** The clip of the nearest clipping ancestor in GUI coordinates (what render states take), or null. */
    public var scissor: ScreenRectangle? = null
        internal set

    /** A fade at a scrolled row's edges ([EdgeFade]) that [text] and [icon] apply, or null. */
    public var fade: EdgeFade? = null
        internal set

    /** The theme of the tree. */
    public val theme: KitTheme get() = tree.theme

    /** Whether the pointer is on the tree (see [pointerX]). */
    public val hasPointer: Boolean get() = tree.hasPointer

    /** Pointer x in the coordinates of the node being drawn (scroll offsets applied). */
    public val pointerX: Float get() = tree.pointerX

    /** Pointer y in the coordinates of the node being drawn (scroll offsets applied). */
    public var pointerY: Float = 0f
        internal set

    private val poseNow = FloatArray(6)

    /** Top of what the nearest scroll container shows, in its content's coordinates; nodes wholly outside are skipped. */
    public var viewTop: Float = Float.NEGATIVE_INFINITY
        internal set

    /** Bottom of what the nearest scroll container shows. */
    public var viewBottom: Float = Float.POSITIVE_INFINITY
        internal set

    internal fun begin(g: GuiGraphicsExtractor, now: Long) {
        this.g = g
        this.now = now
        alpha = 1f
        scissor = null
        fade = null
        viewTop = Float.NEGATIVE_INFINITY
        viewBottom = Float.POSITIVE_INFINITY
        pointerY = tree.pointerY
        recordedNodes = 0
        replayedNodes = 0
        replayBytes = 0L
    }

    /** [argb] with the inherited opacity applied. */
    public fun color(argb: Int): Int {
        if (alpha >= 1f) return argb
        val a = ((argb ushr 24) * alpha + 0.5f).toInt().coerceIn(0, 255)
        return (a shl 24) or (argb and 0xFFFFFF)
    }

    /** [argb] with its alpha times [factor] (and the inherited opacity). */
    public fun color(argb: Int, factor: Float): Int {
        val a = ((argb ushr 24) * factor * alpha + 0.5f).toInt().coerceIn(0, 255)
        return (a shl 24) or (argb and 0xFFFFFF)
    }

    /**
     * Draws [n] with its entrance, hover lift and press scale, its children and, when focused by keyboard, its focus
     * ring. A node that is idle and drawn under the same pose, opacity, clip, layout and theme as last frame replays its
     * recorded elements. Nodes wholly outside the nearest scroll container's view are skipped.
     */
    public fun drawNode(n: Node) {
        if (n.y + n.h < viewTop || n.y > viewBottom) return
        val st = n.retained ?: return
        val e = n.enter
        val p = if (e == null) 1f else st.enter.value(now)
        if (p <= 0.001f && (e == null || e.fade)) return
        val lift = n.lift(now)
        val press = n.drawScale(now)
        var dx = 0f
        var dy = -lift
        var s = press
        if (e != null && p < 1f) {
            dx += e.dx * (1f - p)
            dy += e.dy * (1f - p)
            s *= Lerp.float(e.scale, 1f, p)
        }
        val moved = dx != 0f || dy != 0f || s != 1f
        val pose = g.pose()
        if (moved) {
            pose.pushMatrix()
            val cx = n.x + n.w / 2f
            val cy = n.y + n.h / 2f
            pose.translate(cx + dx, cy + dy)
            pose.scale(s, s)
            pose.translate(-cx, -cy)
        }
        val outer = alpha
        alpha = outer * (if (e == null || e.fade) p.coerceAtMost(1f) else 1f) * if (n.enabled) 1f else DISABLED_ALPHA
        if (alpha > 0.002f) {
            val moving = st.running(now) || n.dynamic(now)
            val replay = !moving && cacheValid(n, st)
            val cache = n.cache ?: DrawCache().also { n.cache = it }
            var live = false
            if (replay) replay(cache.under) else live = record(cache.under) { n.drawSelf(this) }
            n.drawChildren(this)
            if (replay) replay(cache.over) else live = record(cache.over) { n.drawOver(this) } || live
            if (!replay) {
                if (live || moving) cache.valid = false else remember(n, cache)
            }
            if (replay) replayedNodes++ else recordedNodes++
            val ring = st.focus.value(now)
            if (ring > 0.01f && n.drawsFocusRing && (tree.focused === n || n.forced?.focus == true)) focusRing(n, ring)
        }
        alpha = outer
        if (moved) pose.popMatrix()
    }

    private fun interaction(st: NodeState): Int =
        (if (st.hovered) 1 else 0) or (if (st.pressed) 2 else 0) or (if (st.focused) 4 else 0)

    private fun cacheValid(n: Node, st: NodeState): Boolean {
        val c = n.cache ?: return false
        if (!c.valid || c.generation != KitCapture.generation || c.interaction != interaction(st)) return false
        if (c.alpha != alpha || c.scissor !== scissor || c.layoutVersion != tree.layoutVersion) return false
        if (c.themeVersion != tree.themeVersion || c.drawVersion != n.drawVersion) return false
        readPose()
        val p = c.pose
        for (i in 0 until 6) if (p[i] != poseNow[i]) return false
        return true
    }

    private fun remember(n: Node, c: DrawCache) {
        readPose()
        System.arraycopy(poseNow, 0, c.pose, 0, 6)
        c.alpha = alpha
        c.scissor = scissor
        c.layoutVersion = tree.layoutVersion
        c.themeVersion = tree.themeVersion
        c.drawVersion = n.drawVersion
        c.interaction = interaction(n.state)
        c.valid = true
        c.generation = KitCapture.generation
    }

    private fun readPose() {
        val m = g.pose()
        poseNow[0] = m.m00(); poseNow[1] = m.m01(); poseNow[2] = m.m10()
        poseNow[3] = m.m11(); poseNow[4] = m.m20(); poseNow[5] = m.m21()
    }

    /** Records what [draw] submits into [into]; returns whether it also submitted something a recording cannot hold. */
    private inline fun record(into: ArrayList<GuiElementRenderState>, draw: () -> Unit): Boolean {
        into.clear()
        val outer = KitCapture.sink
        val outerLive = KitCapture.live
        KitCapture.sink = into
        KitCapture.live = false
        try {
            draw()
        } finally {
            KitCapture.sink = outer
        }
        val live = KitCapture.live
        KitCapture.live = outerLive || live
        // An enclosing recorder (none today: nodes record only their own phases) would miss these otherwise.
        outer?.addAll(into)
        return live
    }

    private fun replay(list: ArrayList<GuiElementRenderState>) {
        val state = g.guiRenderState
        val p = probe
        val before = p?.invoke() ?: 0L
        for (i in list.indices) state.addGuiElement(list[i])
        if (p != null) replayBytes += p() - before
    }

    /** Nodes drawn afresh and replayed in the last frame, and bytes allocated while replaying (needs [probe]). */
    internal var recordedNodes = 0
    internal var replayedNodes = 0
    internal var replayBytes = 0L

    /** The thread's allocated bytes, for [replayBytes]; null measures nothing. */
    internal var probe: (() -> Long)? = null

    private fun focusRing(n: Node, amount: Float) {
        val o = FOCUS_OFFSET
        val r = SoulPanel.outer(n.radius, o.toFloat())
        SoulPanel.draw(
            g, n.x - o, n.y - o, n.x + n.w + o, n.y + n.h - n.ringInsetBottom + o, r, 0,
            color(theme.focusRing, amount), Tokens.Stroke.HAIRLINE * 2f, scissor,
        )
    }

    // ---------------------------------------------------------------- helpers

    /** A rounded panel (fill and optional ring) with the inherited opacity. */
    public fun panel(x0: Int, y0: Int, x1: Int, y1: Int, radius: Float, fill: Int, ring: Int = 0, ringWidth: Float = Tokens.Stroke.HAIRLINE) {
        SoulPanel.draw(g, x0, y0, x1, y1, radius, color(fill), color(ring), ringWidth, scissor)
    }

    /** A glass surface or tile ([Surfaces.draw]) with the inherited opacity. */
    public fun surface(
        x0: Int, y0: Int, x1: Int, y1: Int, radius: Float, fill: Int, ring: Int = 0, highlight: Int = 0,
        tint: Int = 0, light: Float = 0f, lightX: Float = 0f, lightY: Float = 0f,
    ) {
        Surfaces.draw(g, x0, y0, x1, y1, radius, color(fill), color(ring), color(highlight), tint, light * alpha, lightX, lightY, scissor)
    }

    /** A drop shadow of [style] under the box, [amount] (0..1) of its strength. */
    public fun shadow(x0: Int, y0: Int, x1: Int, y1: Int, radius: Float, style: ShadowStyle, amount: Float = 1f) {
        if (amount <= 0.001f) return
        Shadows.box(g, x0, y0, x1, y1, radius, style.blur, color(style.color, amount), offsetY = style.offsetY, scissor = scissor)
    }

    /** A soft glow of [color] around the box, [blur] px wide. */
    public fun glow(x0: Int, y0: Int, x1: Int, y1: Int, radius: Float, blur: Float, color: Int) {
        if ((color ushr 24) == 0) return
        Shadows.box(g, x0, y0, x1, y1, radius, blur, color(color), scissor = scissor)
    }

    /** [icon] at ([x], [y]), [size] px, in [color]. */
    public fun icon(icon: KitIcon, x: Float, y: Float, size: Float, color: Int, stroke: Float = Tokens.Stroke.ICON) {
        val f = fade
        KitIcons.draw(g, icon, x, y, size, color(if (f == null) color else f.apply(color, x + size / 2f)), stroke, scissor)
    }

    /**
     * One line of [text] in [style] with its line box's top-left at ([x], [y]): the cap height is centered in the
     * style's line height, as a browser centers a line.
     */
    public fun text(text: String, x: Float, y: Float, style: TypeStyle, color: Int) {
        KitText.draw(g, text, x, y, style, color(color), scissor, fade)
    }

    /** The width of [text] in [style]. */
    public fun textWidth(text: String, style: TypeStyle): Float = KitText.width(text, style)

    /**
     * [sprite] over ([x0], [y0])-([x1], [y1]), [tint]ed, with the inherited opacity and clip; [scale] is logical px per
     * texture pixel for nine-slice borders and tiles ([KitSprites.draw]). Returns false, drawing nothing, when the
     * texture is missing ([KitSprites.exists]), so a caller can draw a fallback.
     */
    public fun sprite(sprite: KitSprite, x0: Float, y0: Float, x1: Float, y1: Float, tint: Int = KitSprites.WHITE, scale: Float = 1f): Boolean =
        KitSprites.draw(g, sprite, x0, y0, x1, y1, color(tint), scale, scissor)

    /**
     * One line of [text] in Minecraft's own font ([VanillaText]) with its top-left at ([x], [y]), in [color] with the
     * inherited opacity and clip.
     */
    public fun vanillaText(text: Component, x: Float, y: Float, style: VanillaTextStyle, color: Int) {
        VanillaText.draw(g, text, x, y, style, color(color), scissor)
    }

    /** A line laid out by [VanillaText.split] or [VanillaText.ellipsize]; see the [Component] form. */
    public fun vanillaText(line: FormattedCharSequence, x: Float, y: Float, style: VanillaTextStyle, color: Int) {
        VanillaText.draw(g, line, x, y, style, color(color), scissor)
    }

    private companion object {
        const val DISABLED_ALPHA = 0.45f
        const val FOCUS_OFFSET = 2
    }
}
