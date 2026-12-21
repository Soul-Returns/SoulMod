package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.scale.PixelRounding
import com.soulreturns.soulkit.scale.PixelScale
import com.soulreturns.soulkit.scale.SoulUi
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent

/**
 * Hosts a [KitTree] in a Minecraft screen at the SoulKit UI scale: lays it out and draws it, and turns Minecraft's
 * mouse, keyboard and wheel events into the tree's ([KitInput]). [KitScreen] is built on it; a screen of another kind
 * (a container screen that keeps vanilla slot handling) hosts a tree for its chrome the same way and decides per event
 * whether the tree or its own handling gets it: each input method returns whether the tree took the event.
 *
 * Coordinates in and out are Minecraft's GUI coordinates; the tree works in logical px (GUI / [factor]: the UI scale,
 * or its whole-pixel form with [pixelScale]).
 * [owner] is the screen asking Minecraft for text input while a node that takes typed text is focused.
 */
public class KitHost(
    /** The hosted tree. */
    public val tree: KitTree,
    private val owner: GuiEventListener,
) {
    /**
     * The last input event as Minecraft reported it and as the tree got it ([KitInput]), e.g.
     * `press button 1 -> 0, mods 0 -> 0`: for debug dumps and input tests.
     */
    public var lastInput: String = ""
        private set

    // Whether this host asked the platform for text input (a focused node takes text).
    private var textInput = false
    private val activationKeys = ActivationKeys()

    /**
     * Null (the default): the tree draws at the UI scale ([SoulUi.scale]). A rounding: at the UI scale snapped to a
     * whole number of physical px per logical px ([PixelScale]), so sprites and Minecraft's font stay crisp; layout,
     * drawing and input all follow it. Set it before the frame that should use it.
     */
    public var pixelScale: PixelRounding? = null

    /**
     * Upper bound on GUI pixels per logical pixel for both drawing and input. Set this before layout to fit a
     * minimum canvas in a native screen. Positive infinity leaves the UI scale alone; [pixelScale] takes priority.
     */
    public var maxFactor: Float = Float.POSITIVE_INFINITY
        set(value) {
            require(value > 0f) { "Scale limit must be positive" }
            field = value
        }

    /** The pose factor for both drawing and input: the fitted UI scale, or [PixelScale.factor] for pixel art. */
    public fun factor(): Float {
        val r = pixelScale
        return if (r == null) minOf(SoulUi.factor(), maxFactor) else PixelScale.factor(r)
    }

    private fun logical(v: Double): Float = (v / factor()).toFloat()

    /**
     * Draws the tree on a screen of [screenWidth] x [screenHeight] GUI px with the pointer at ([mouseX], [mouseY]) GUI
     * px (negative: no pointer): pushes the UI-scale pose ([factor]), then [drawScaled].
     */
    public fun frame(g: GuiGraphicsExtractor, screenWidth: Int, screenHeight: Int, mouseX: Int, mouseY: Int) {
        val s = factor()
        val pose = g.pose()
        pose.pushMatrix()
        pose.scale(s, s)
        drawScaled(g, (screenWidth / s).toInt(), (screenHeight / s).toInt(), mouseX, mouseY)
        pose.popMatrix()
    }

    /**
     * Lays the tree out in [width] x [height] logical px, updates hover from the pointer at ([mouseX], [mouseY]) GUI px
     * (negative: no pointer) and draws it under the current pose, which the caller already scaled by [factor].
     */
    public fun drawScaled(g: GuiGraphicsExtractor, width: Int, height: Int, mouseX: Int, mouseY: Int) {
        val s = factor()
        val now = Motion.now()
        tree.update(width, height)
        if (mouseX >= 0 && mouseY >= 0) tree.pointerMoved(mouseX / s, mouseY / s) else tree.pointerLeft()
        tree.updateHover(now)
        tree.draw(g, now)
        syncTextInput()
    }

    /** Asks Minecraft for text input while the focused node takes typed text and stops it after (SDL sends none unasked). */
    public fun syncTextInput() {
        val want = tree.focused?.takesText == true
        if (want == textInput) return
        textInput = want
        Minecraft.getInstance().onTextInputFocusChange(owner, want)
    }

    /** Releases the text input this host asked for; call it when the screen goes away. */
    public fun removed() {
        activationKeys.clear()
        if (textInput) {
            textInput = false
            Minecraft.getInstance().onTextInputFocusChange(owner, false)
        }
    }

    /** The pointer moved (see [KitTree.pointerMoved]). */
    public fun mouseMoved(mouseX: Double, mouseY: Double) {
        tree.pointerMoved(logical(mouseX), logical(mouseY))
    }

    /** A mouse press (see [KitTree.pointerDown]); true when the tree took it. */
    public fun mouseClicked(click: MouseButtonEvent): Boolean {
        val button = KitInput.button(click.button())
        val mods = KitInput.mods(click.modifiers())
        lastInput = "press button ${click.button()} -> $button, mods ${click.modifiers()} -> $mods"
        val taken = tree.pointerDown(logical(click.x()), logical(click.y()), button, mods)
        syncTextInput()
        return taken
    }

    /** A mouse release (see [KitTree.pointerUp]); true when it ended a press the tree had taken. */
    public fun mouseReleased(click: MouseButtonEvent): Boolean =
        tree.pointerUp(logical(click.x()), logical(click.y()), KitInput.button(click.button()))

    /** A drag with a button held (see [KitTree.pointerDragged]); true while the tree holds the press. */
    public fun mouseDragged(click: MouseButtonEvent): Boolean = tree.pointerDragged(logical(click.x()), logical(click.y()))

    /** The wheel (see [KitTree.scroll]); [shift] turns a vertical wheel sideways. True when taken. */
    public fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double, shift: Boolean): Boolean =
        tree.scroll(logical(mouseX), logical(mouseY), horizontal.toFloat(), vertical.toFloat(), if (shift) Keys.SHIFT else 0)

    /** A key press as a [Keys] code (see [KitTree.key]); true when taken. */
    public fun keyPressed(event: KeyEvent): Boolean {
        val key = KitInput.key(event.key())
        val mods = KitInput.mods(event.modifiers())
        lastInput = "key ${event.key()} -> $key, mods ${event.modifiers()} -> $mods"
        if (activationKeys.repeated(key)) return true
        val taken = tree.key(key, mods)
        syncTextInput()
        return taken
    }

    /** A key release (see [KitTree.keyUp]); true when taken. */
    public fun keyReleased(event: KeyEvent): Boolean {
        val key = KitInput.key(event.key())
        activationKeys.release(key)
        return tree.keyUp(key)
    }

    /** A typed character for the focused node (see [KitTree.char]); true when taken. */
    public fun charTyped(event: CharacterEvent): Boolean {
        lastInput = "char ${event.codepoint()}"
        return tree.char(event.codepoint())
    }
}

/** One physical press may activate or dismiss only one layer. Text input arrives separately. */
internal class ActivationKeys {
    private var held = 0

    fun repeated(key: Int): Boolean {
        val bit = bit(key)
        if (bit == 0) return false
        if (held and bit != 0) return true
        held = held or bit
        return false
    }

    fun release(key: Int) { held = held and bit(key).inv() }
    fun clear() { held = 0 }

    private fun bit(key: Int): Int = when (key) {
        Keys.ESCAPE -> 1
        Keys.ENTER -> 2
        Keys.KP_ENTER -> 4
        Keys.SPACE -> 8
        else -> 0
    }
}
