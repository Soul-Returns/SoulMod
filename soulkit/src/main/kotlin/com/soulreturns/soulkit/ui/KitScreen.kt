package com.soulreturns.soulkit.ui

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.Backdrop
import com.soulreturns.soulkit.scale.SoulUi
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

    /** Whether the backdrop (dim and two slow lights) is drawn behind the content. */
    protected open val backdrop: Boolean = true

    /** Declares the screen's content (runs again whenever a state it read changes). */
    protected abstract fun KitBuilder.build()

    /** Library time and allocation of the last frames (see [FrameStats]). */
    public val stats: FrameStats = FrameStats()

    private val opened = Motion.now()

    init {
        tree.onEscape = { onClose() }
    }

    override fun isPauseScreen(): Boolean = false

    private fun logical(v: Double): Float = (v / SoulUi.factor()).toFloat()

    // ---------------------------------------------------------------- frame

    override fun extractMenuBackground(g: GuiGraphicsExtractor) {
        // The backdrop replaces the menu background's dark texture.
    }

    override fun extractBlurredBackground(g: GuiGraphicsExtractor) {
        // One blur per frame: an overlay that blurs takes it.
        if (!tree.overlayBlur) super.extractBlurredBackground(g)
    }

    //? if >=26.4 {
    /*override fun extractRenderState(g: GuiGraphicsExtractor) {
        frame(g, g.mouseX(), g.mouseY())
    }
    *///?} else {
    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        frame(g, mouseX, mouseY)
    }
    //?}

    private fun frame(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val s = SoulUi.factor()
        val w = (width / s).toInt()
        val h = (height / s).toInt()
        val pose = g.pose()
        pose.pushMatrix()
        pose.scale(s, s)
        if (backdrop) Backdrop.draw(g, w, h, if (Motion.reduced) 0L else Motion.now() - opened, BACKDROP_A, BACKDROP_B)
        val t0 = System.nanoTime()
        val a0 = stats.allocated()
        val now = Motion.now()
        tree.update(w, h)
        if (mouseX >= 0 && mouseY >= 0) tree.pointerMoved(mouseX / s, mouseY / s) else tree.pointerLeft()
        tree.updateHover(now)
        tree.draw(g, now)
        stats.add(System.nanoTime() - t0, stats.allocated() - a0)
        pose.popMatrix()
    }

    // ---------------------------------------------------------------- input

    override fun mouseMoved(mouseX: Double, mouseY: Double) {
        tree.pointerMoved(logical(mouseX), logical(mouseY))
    }

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean =
        tree.pointerDown(logical(click.x()), logical(click.y()), click.button()) || super.mouseClicked(click, doubleClick)

    override fun mouseReleased(click: MouseButtonEvent): Boolean =
        tree.pointerUp(logical(click.x()), logical(click.y()), click.button()) || super.mouseReleased(click)

    override fun mouseDragged(click: MouseButtonEvent, dragX: Double, dragY: Double): Boolean =
        tree.pointerDragged(logical(click.x()), logical(click.y())) || super.mouseDragged(click, dragX, dragY)

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double): Boolean =
        tree.scroll(logical(mouseX), logical(mouseY), horizontal.toFloat(), vertical.toFloat())

    override fun keyPressed(event: KeyEvent): Boolean {
        val key = kitKey(event.key())
        val mods = if (event.modifiers() and InputConstants.MOD_SHIFT != 0) Keys.SHIFT else 0
        return tree.key(key, mods) || super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean = tree.char(event.codepoint()) || super.charTyped(event)

    /** Minecraft's key code (GLFW on 26.2, SDL-mapped later) as [Keys]' codes. */
    private fun kitKey(k: Int): Int =
        if (k == InputConstants.KEY_TAB) Keys.TAB
        else if (k == InputConstants.KEY_RETURN) Keys.ENTER
        else if (k == InputConstants.KEY_NUMPADENTER) Keys.KP_ENTER
        else if (k == InputConstants.KEY_SPACE) Keys.SPACE
        else if (k == InputConstants.KEY_ESCAPE) Keys.ESCAPE
        else if (k == InputConstants.KEY_RIGHT) Keys.RIGHT
        else if (k == InputConstants.KEY_LEFT) Keys.LEFT
        else if (k == InputConstants.KEY_DOWN) Keys.DOWN
        else if (k == InputConstants.KEY_UP) Keys.UP
        else if (k == InputConstants.KEY_PAGEUP) Keys.PAGE_UP
        else if (k == InputConstants.KEY_PAGEDOWN) Keys.PAGE_DOWN
        else if (k == InputConstants.KEY_HOME) Keys.HOME
        else if (k == InputConstants.KEY_END) Keys.END
        else -1000 - k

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
