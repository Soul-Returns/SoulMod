package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.Backdrop
import com.soulreturns.soulkit.scale.PixelRounding
import com.soulreturns.soulkit.scale.PixelScale
import com.soulreturns.soulkit.theme.KitTheme
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.narration.NarratedElementType
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import java.lang.management.ManagementFactory

internal fun layoutScaleLimit(width: Int, height: Int, minWidth: Int, minHeight: Int): Float = minOf(
    if (minWidth > 0 && width > 0) width.toFloat() / minWidth else Float.POSITIVE_INFINITY,
    if (minHeight > 0 && height > 0) height.toFloat() / minHeight else Float.POSITIVE_INFINITY,
)

/**
 * A screen hosting a [KitTree] at the SoulKit UI scale: declare the content in [build]; the screen measures, lays out,
 * draws and routes mouse, keyboard and wheel input, shows the world blurred behind (or the title panorama when there is
 * no world) under the dashboard's backdrop, and reports the focused or hovered node to the narrator.
 *
 * One theme per screen ([theme]), so screens of different mods can differ.
 */
public abstract class KitScreen(title: Component, theme: KitTheme = KitTheme.DEFAULT) : Screen(title) {
    /** The tree of this screen. */
    public val tree: KitTree = KitTree(theme) { build() }

    // Draws the tree and routes Minecraft's input into it.
    private val host = KitHost(tree, this)

    /** Whether the backdrop (dim and two slow lights) is drawn behind the content. */
    protected open val backdrop: Boolean = true

    /** Optional parent drawn below the backdrop without hover. The owner handles its resize and return. */
    protected open val underlay: Screen? get() = null

    /**
     * Null (the default): the screen draws at the UI scale. A rounding: at the UI scale snapped to a whole number of
     * physical px per logical px ([PixelScale]), for pixel-art screens whose sprites and Minecraft-font text must stay
     * crisp at every UI-scale setting. The tree is laid out in the snapped scale's logical px, so it may be larger or
     * smaller than the screens around it (UI scale 1.5 with [PixelRounding.NEAREST] draws at 2).
     */
    protected open val pixelScale: PixelRounding? get() = null

    /**
     * Logical width needed by a fixed desktop layout, including its margins. When the window would be narrower,
     * fit the layout to its width without changing the saved UI scale. Zero keeps the chosen scale; pixel-art
     * screens using [pixelScale] always keep their whole-pixel scale.
     */
    protected open val minLayoutWidth: Int get() = 0

    /** Minimum logical height including margins. Like [minLayoutWidth], fits without stretching or changing settings. */
    protected open val minLayoutHeight: Int get() = 0

    /** Minecraft GUI pixels per logical pixel, including whole-pixel rounding or fitting to the current window. */
    public val layoutFactor: Float get() = host.factor()

    /** Declares the screen's content (runs again whenever a state it read changes). */
    protected abstract fun KitBuilder.build()

    /** Library time and allocation of the last frames (see [FrameStats]). */
    public val stats: FrameStats = FrameStats()

    private val opened = Motion.now()

    init {
        tree.onEscape = { onClose() }
    }

    /** False: a SoulKit screen never pauses a single-player game. Override to pause. */
    override fun isPauseScreen(): Boolean = false

    // ---------------------------------------------------------------- frame

    override fun extractMenuBackground(g: GuiGraphicsExtractor) {
        // The backdrop replaces the menu background's dark texture.
    }

    override fun extractBlurredBackground(g: GuiGraphicsExtractor) {
        // One blur per frame: an overlay that blurs takes it.
        if (!tree.overlayBlur) super.extractBlurredBackground(g)
    }

    //? if >=26.4 {
    /*/** Draws the frame: backdrop, then the tree laid out at the SoulKit UI scale ([KitTree.update], [KitTree.draw]). */
    override fun extractRenderState(g: GuiGraphicsExtractor) {
        underlay?.let { screen ->
            g.extractWithoutMouse { screen.extractRenderState(g) }
            g.nextStratum()
        }
        frame(g, g.mouseX(), g.mouseY())
    }
    *///?} else {
    /** Draws the frame: backdrop, then the tree laid out at the SoulKit UI scale ([KitTree.update], [KitTree.draw]). */
    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        underlay?.let { screen ->
            screen.extractRenderState(g, -10_000, -10_000, partialTick)
            g.nextStratum()
        }
        frame(g, mouseX, mouseY)
    }
    //?}

    /** Synchronize time-sensitive state before layout and drawing, including frames between client ticks. */
    protected open fun beforeFrame() {}

    private fun frame(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        beforeFrame()
        host.pixelScale = pixelScale
        host.maxFactor = layoutScaleLimit(width, height, minLayoutWidth, minLayoutHeight)
        val s = layoutFactor
        val w = (width / s).toInt()
        val h = (height / s).toInt()
        val pose = g.pose()
        pose.pushMatrix()
        pose.scale(s, s)
        if (backdrop) {
            val world = if (minecraft?.level != null) Backdrop.WORLD_DIM else 0f
            Backdrop.draw(g, w, h, if (Motion.reduced) 0L else Motion.now() - opened, BACKDROP_A, BACKDROP_B, worldDim = world)
        }
        val t0 = System.nanoTime()
        val a0 = stats.allocated()
        host.drawScaled(g, w, h, mouseX, mouseY)
        stats.add(System.nanoTime() - t0, stats.allocated() - a0)
        pose.popMatrix()
    }

    // ---------------------------------------------------------------- input

    /**
     * The last input event as Minecraft reported it and as the tree got it ([KitInput]), e.g.
     * `press button 1 -> 0, mods 0 -> 0`: for debug dumps and input tests.
     */
    public val lastInput: String get() = host.lastInput

    /**
     * What this screen holds outside its nodes, for debug dumps and input tests (a HUD editor's selection and HUD boxes);
     * plain values, lists and maps. Empty by default.
     */
    public open fun inspectState(): Map<String, Any?> = emptyMap()

    /** Releases the text input this screen asked Minecraft for when the screen goes away. */
    override fun removed() {
        host.removed()
        super.removed()
    }

    /** Routes Minecraft's pointer movement into the tree (see [KitTree.pointerMoved]). */
    override fun mouseMoved(mouseX: Double, mouseY: Double) {
        host.mouseMoved(mouseX, mouseY)
    }

    /** Routes Minecraft's mouse press into the tree (see [KitTree.pointerDown]); a press no node takes goes to [Screen]. */
    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean =
        host.mouseClicked(click) || super.mouseClicked(click, doubleClick)

    /** Routes Minecraft's mouse release into the tree (see [KitTree.pointerUp]). */
    override fun mouseReleased(click: MouseButtonEvent): Boolean = host.mouseReleased(click) || super.mouseReleased(click)

    /** Routes Minecraft's mouse drag into the tree (see [KitTree.pointerDragged]). */
    override fun mouseDragged(click: MouseButtonEvent, dragX: Double, dragY: Double): Boolean =
        host.mouseDragged(click) || super.mouseDragged(click, dragX, dragY)

    /** Routes the mouse wheel into the tree (see [KitTree.scroll]) with Shift as a modifier (a table scrolls sideways then). */
    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double): Boolean =
        host.mouseScrolled(mouseX, mouseY, horizontal, vertical, minecraft?.hasShiftDown() == true)

    /** Routes a key press into the tree as a [Keys] code (see [KitTree.key]); a key no node takes goes to [Screen]. */
    override fun keyPressed(event: KeyEvent): Boolean = host.keyPressed(event) || super.keyPressed(event)

    /** Routes a key release into the tree (see [KitTree.keyUp]). */
    override fun keyReleased(event: KeyEvent): Boolean = host.keyReleased(event) || super.keyReleased(event)

    /** Routes a typed character into the focused node (see [KitTree.char]). */
    override fun charTyped(event: CharacterEvent): Boolean = host.charTyped(event) || super.charTyped(event)

    /** True: Esc reaches [onClose] once the tree did not use it (an open overlay closes first, then [KitTree.onEscape]). */
    override fun shouldCloseOnEsc(): Boolean = true

    // ---------------------------------------------------------------- narration

    override fun updateNarratedWidget(output: NarrationElementOutput) {
        val n = (if (tree.focusVisible) tree.focused else null) ?: tree.hoverNode ?: return
        val text = n.narration() ?: return
        output.add(NarratedElementType.TITLE, Component.literal(text))
    }

    private companion object {
        const val BACKDROP_A = 0xFF3B82F6.toInt()
        const val BACKDROP_B = 0xFF8B5CF6.toInt()
    }
}

/**
 * Per-frame cost of a [KitScreen]'s library work (update, hover, drawing the tree; not Minecraft's own rendering):
 * nanoseconds and bytes allocated on the render thread, averaged over the last [WINDOW] frames.
 */
public class FrameStats {
    private val nanos = LongArray(WINDOW)
    private val bytes = LongArray(WINDOW)
    private var count = 0
    private val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean

    /** Bytes allocated by this thread so far, or 0 when the JVM cannot tell. */
    internal fun allocated(): Long = bean?.currentThreadAllocatedBytes ?: 0L

    internal fun add(ns: Long, allocated: Long) {
        val i = count % WINDOW
        nanos[i] = ns
        bytes[i] = allocated
        count++
    }

    /** Frames recorded. */
    public val frames: Int get() = count

    /** Average library time per frame over the window, in ms. */
    public val averageMs: Double get() = nanos.take(minOf(count, WINDOW)).average() / 1e6

    /** Largest library time per frame over the window, in ms. */
    public val maxMs: Double get() = (nanos.take(minOf(count, WINDOW)).maxOrNull() ?: 0L) / 1e6

    /** Average bytes allocated per frame over the window. */
    public val averageBytes: Double get() = bytes.take(minOf(count, WINDOW)).average()

    /** Frames with zero allocation in the window. */
    public val zeroAllocFrames: Int get() = bytes.take(minOf(count, WINDOW)).count { it == 0L }

    /** Frames counted in the window. */
    public val windowFrames: Int get() = minOf(count, WINDOW)

    /** Window size. */
    public companion object {
        /** Frames averaged. */
        public const val WINDOW: Int = 240
    }
}
