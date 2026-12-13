package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.Backdrop
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.KitTheme
import net.minecraft.client.Minecraft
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

    /** False: a SoulKit screen never pauses a single-player game. Override to pause. */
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
    /*/** Draws the frame: backdrop, then the tree laid out at the SoulKit UI scale ([KitTree.update], [KitTree.draw]). */
    override fun extractRenderState(g: GuiGraphicsExtractor) {
        frame(g, g.mouseX(), g.mouseY())
    }
    *///?} else {
    /** Draws the frame: backdrop, then the tree laid out at the SoulKit UI scale ([KitTree.update], [KitTree.draw]). */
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
        if (backdrop) {
            val world = if (minecraft?.level != null) Backdrop.WORLD_DIM else 0f
            Backdrop.draw(g, w, h, if (Motion.reduced) 0L else Motion.now() - opened, BACKDROP_A, BACKDROP_B, worldDim = world)
        }
        val t0 = System.nanoTime()
        val a0 = stats.allocated()
        val now = Motion.now()
        tree.update(w, h)
        if (mouseX >= 0 && mouseY >= 0) tree.pointerMoved(mouseX / s, mouseY / s) else tree.pointerLeft()
        tree.updateHover(now)
        tree.draw(g, now)
        syncTextInput()
        stats.add(System.nanoTime() - t0, stats.allocated() - a0)
        pose.popMatrix()
    }

    // ---------------------------------------------------------------- input

    /**
     * The last input event as Minecraft reported it and as the tree got it ([KitInput]), e.g.
     * `press button 1 -> 0, mods 0 -> 0`: for debug dumps and input tests.
     */
    public var lastInput: String = ""
        private set

    /**
     * What this screen holds outside its nodes, for debug dumps and input tests (a HUD editor's selection and HUD boxes);
     * plain values, lists and maps. Empty by default.
     */
    public open fun inspectState(): Map<String, Any?> = emptyMap()

    // Whether this screen asked the platform for text input (a focused node takes text).
    private var textInput = false

    /** Asks Minecraft for text input while the focused node takes typed text and stops it after (SDL sends none unasked). */
    private fun syncTextInput() {
        val want = tree.focused?.takesText == true
        if (want == textInput) return
        textInput = want
        Minecraft.getInstance().onTextInputFocusChange(this, want)
    }

    /** Releases the text input this screen asked Minecraft for when the screen goes away. */
    override fun removed() {
        if (textInput) {
            textInput = false
            Minecraft.getInstance().onTextInputFocusChange(this, false)
        }
        super.removed()
    }

    /** Routes Minecraft's pointer movement into the tree (see [KitTree.pointerMoved]). */
    override fun mouseMoved(mouseX: Double, mouseY: Double) {
        tree.pointerMoved(logical(mouseX), logical(mouseY))
    }

    /** Routes Minecraft's mouse press into the tree (see [KitTree.pointerDown]); a press no node takes goes to [Screen]. */
    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val button = KitInput.button(click.button())
        val mods = KitInput.mods(click.modifiers())
        lastInput = "press button ${click.button()} -> $button, mods ${click.modifiers()} -> $mods"
        val taken = tree.pointerDown(logical(click.x()), logical(click.y()), button, mods)
        syncTextInput()
        return taken || super.mouseClicked(click, doubleClick)
    }

    /** Routes Minecraft's mouse release into the tree (see [KitTree.pointerUp]). */
    override fun mouseReleased(click: MouseButtonEvent): Boolean =
        tree.pointerUp(logical(click.x()), logical(click.y()), KitInput.button(click.button())) || super.mouseReleased(click)

    /** Routes Minecraft's mouse drag into the tree (see [KitTree.pointerDragged]). */
    override fun mouseDragged(click: MouseButtonEvent, dragX: Double, dragY: Double): Boolean =
        tree.pointerDragged(logical(click.x()), logical(click.y())) || super.mouseDragged(click, dragX, dragY)

    /** Routes the mouse wheel into the tree (see [KitTree.scroll]) with Shift as a modifier (a table scrolls sideways then). */
    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double): Boolean =
        tree.scroll(logical(mouseX), logical(mouseY), horizontal.toFloat(), vertical.toFloat(), if (minecraft?.hasShiftDown() == true) Keys.SHIFT else 0)

    /** Routes a key press into the tree as a [Keys] code (see [KitTree.key]); a key no node takes goes to [Screen]. */
    override fun keyPressed(event: KeyEvent): Boolean {
        val key = KitInput.key(event.key())
        val mods = KitInput.mods(event.modifiers())
        lastInput = "key ${event.key()} -> $key, mods ${event.modifiers()} -> $mods"
        val taken = tree.key(key, mods)
        syncTextInput()
        return taken || super.keyPressed(event)
    }

    /** Routes a key release into the tree (see [KitTree.keyUp]). */
    override fun keyReleased(event: KeyEvent): Boolean = tree.keyUp(KitInput.key(event.key())) || super.keyReleased(event)

    /** Routes a typed character into the focused node (see [KitTree.char]). */
    override fun charTyped(event: CharacterEvent): Boolean {
        lastInput = "char ${event.codepoint()}"
        return tree.char(event.codepoint()) || super.charTyped(event)
    }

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
