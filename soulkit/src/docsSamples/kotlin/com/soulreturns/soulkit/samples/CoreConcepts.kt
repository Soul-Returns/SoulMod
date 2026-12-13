package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.draw
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import kotlin.concurrent.thread

// region screen
class CounterScreen : KitScreen(Component.literal("Counter")) {
    // State lives in the screen object, outside the build: the build runs again, the state does not.
    private val count = state(0)

    override fun KitBuilder.build() {
        column(gap = 8) {
            text("A counter")
            // The value is read inside a scope: a click rebuilds this scope only.
            scope { text("Clicked ${count.value} times") }
            button("Click") { count.value += 1 }
        }
    }
}
// endregion

// region tree
/** A tree drawn by a host of your own (a HUD layer, part of another screen): the same calls a KitScreen makes. */
class Panel {
    private val clock = state("--:--")
    private val tree = KitTree(KitTheme.DEFAULT) {
        column(gap = 4) {
            caption("Clock")
            scope { text(clock.value, Tokens.Type.TITLE) }
        }
    }

    fun setTime(text: String) {
        clock.value = text
    }

    /** Once per frame on the client thread; [width] and [height] in SoulKit px. */
    fun draw(g: GuiGraphicsExtractor, width: Int, height: Int) {
        val s = SoulUi.factor()
        g.pose().pushMatrix()
        g.pose().scale(s, s)
        tree.update(width, height)
        tree.updateHover()
        tree.draw(g, Motion.now())
        g.pose().popMatrix()
    }
}
// endregion

class StateExamples(private val query: KitState<String>, private val volume: KitState<Double>) {
    // region scope
    fun KitBuilder.page(items: List<String>) {
        column(gap = 6) {
            text("Search") // never rebuilds when the query changes
            textField(query, placeholder = "Filter") // bound: the field updates itself, nothing rebuilds
            scope(gap = 2) {
                // Reads the query: typing rebuilds this scope (the list), not the page.
                val q = query.value
                for (item in items) if (item.contains(q, ignoreCase = true)) listRow(item).key(item)
            }
            slider(volume, 0.0, 100.0, label = "Volume") // bound too
            scope { text("Volume ${volume.value.toInt()} %") } // the one label that shows the value
        }
    }
    // endregion

    // region select
    fun KitBuilder.clearButton() {
        scope {
            // Subscribes to "is the query empty", not to the query: typing a second letter rebuilds nothing.
            val empty = query.select { it.isEmpty() }
            if (!empty) button("Clear") { query.value = "" }
        }
    }
    // endregion

    // region peek
    fun onTyped(extra: String) {
        // Event handlers and draw code read without subscribing.
        if (query.peek().length < 32) query.update { it + extra } // atomic read-modify-write
    }
    // endregion
}

// region threads
class OnlineFriends {
    val names = state(emptyList<String>())

    fun refresh() {
        thread(name = "friends-fetch") {
            val fetched = listOf("Alex", "Sam") // a network call in real code
            names.value = fetched // safe from any thread: the rebuild runs on the client thread, next frame
        }
    }
}
// endregion

// region invalidate
/** Data that is not in a KitState (a config object of your own) asks for a full rebuild instead. */
fun onConfigChanged(tree: KitTree) {
    tree.invalidate()
}
// endregion

// region custom
fun KitBuilder.swatch(color: Int) {
    // Static drawing: recorded once and replayed until the tree lays out or rebuilds again.
    custom(24, 24, Redraw.ON_CHANGE) { d, n ->
        d.panel(n.x, n.y, n.x + n.w, n.y + n.h, Tokens.Radius.CONTROL, color)
    }
}

fun KitBuilder.blink() {
    // Reads the time while drawing, so it must draw every frame.
    custom(8, 8, Redraw.EVERY_FRAME) { d, n ->
        val a = Motion.pingPong(600L, d.now)
        d.panel(n.x, n.y, n.x + n.w, n.y + n.h, Tokens.Radius.PILL, d.color(d.theme.accent, a))
    }
}
// endregion

// region nodes
/** A dot that follows the pointer: its drawing changes without any state transition, so it is dynamic. */
class PointerDot : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(120, 40)

    override fun dynamic(now: Long): Boolean = true

    override fun drawSelf(d: KitDraw) {
        if (!d.hasPointer) return
        val px = d.pointerX.toInt().coerceIn(x, x + w - 4)
        d.panel(px, y + h / 2 - 2, px + 4, y + h / 2 + 2, Tokens.Radius.PILL, d.theme.accent)
    }
}

/** A label whose text changes without a rebuild: bump drawVersion so the recording is not replayed. */
class LiveLabel : Node() {
    var text: String = ""
        set(value) {
            if (value == field) return
            field = value
            drawVersion++
        }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(80, 15)

    override fun drawSelf(d: KitDraw) {
        d.text(text, x.toFloat(), y.toFloat(), Tokens.Type.BODY, d.theme.textBody)
    }
}
// endregion
