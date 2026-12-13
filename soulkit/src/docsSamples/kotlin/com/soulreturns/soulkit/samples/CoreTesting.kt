package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.settings.KitSettings
import com.soulreturns.soulkit.settings.KitSettingsFile
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Button
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Toggle
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.state
import net.minecraft.network.chat.Component
import java.nio.file.Files

// The functions below use check() so they compile here without a test framework; in your test source set write
// them as @Test functions with kotlin.test's assertEquals and friends.

// region metrics
/** Text measurement without fonts: every character 6 px wide. Layout needs nothing else from the game. */
val FIXED_METRICS: LayoutContext = object : LayoutContext {
    override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
}

fun testTree(content: KitBuilder.() -> Unit): KitTree = KitTree(content = content).also { it.metrics = FIXED_METRICS }
// endregion

// region layout
fun aGrowingTextPushesTheButtonToTheRightEdge() {
    lateinit var save: Button
    val tree = testTree {
        row(gap = 8) {
            text("Name").grow()
            save = button("Save") {}
        }
    }
    tree.update(300, 40) // builds and lays out in a 300 x 40 box
    check(save.x + save.w == 300)
}
// endregion

// region input
fun spaceFlipsAFocusedToggleWithoutARebuild() {
    val on = state(false)
    var builds = 0
    lateinit var toggle: Toggle
    val tree = testTree {
        builds++
        toggle = toggle(on, "Sounds")
    }
    tree.update(200, 40)
    tree.setFocus(toggle, visible = true)
    check(tree.key(Keys.SPACE, 0))
    tree.update(200, 40)
    check(on.peek())
    check(builds == 1) // a bound control redraws itself; nothing rebuilt
    check(toggle.narration() == "Sounds, switch, on")
}
// endregion

// region inspect
fun aClickReachesTheButtonFoundByItsText() {
    val tree = testTree {
        column(gap = 8) {
            text("Hello")
            button("Save") {}
        }
    }
    tree.update(300, 100)
    // What a test driver sees: every node that says something, with its box.
    val save = tree.inspect().first { it.kind == "Button" && it.text.startsWith("Save") }
    tree.pointerDown(save.x + 2f, save.y + 2f, Keys.MOUSE_LEFT)
    tree.pointerUp(save.x + 2f, save.y + 2f, Keys.MOUSE_LEFT)
    check(tree.lastClicked?.contains("Save") == true)
}
// endregion

// region motion
fun aTweenIsAPureFunctionOfTime() {
    val t = Tween(0f)
    t.to(1f, 500, now = 1000) // pass the time: no clock, no frames
    check(t.value(1000) == 0f)
    check(t.value(1250) in 0f..1f)
    check(t.value(1500) == 1f)
    check(t.running(1499) && !t.running(1500))
}
// endregion

// region settings
fun settingsRoundTrip() {
    val file = KitSettingsFile(Files.createTempDirectory("mymod-test").resolve("config.json"))
    check(file.save(KitSettings(uiScale = 2f)))
    check(file.load().uiScale == 2f)
}
// endregion

// region forced
/** A states row: each button held in one state without input, for a screenshot or a gallery page. */
fun KitBuilder.heldButtonStates() {
    row(gap = 8) {
        button("Rest") {}
        button("Hover") {}.force(hover = true)
        button("Pressed") {}.force(press = true)
        button("Focused") {}.force(focus = true)
        button("Disabled") {}.enabled(false)
    }
}
// endregion

// region inspectstate
class PickerScreen : KitScreen(Component.literal("Picker")) {
    private val picked = state<String?>(null)

    override fun KitBuilder.build() {
        row(gap = 8) {
            for (c in listOf("Red", "Green", "Blue")) button(c) { picked.value = c }
        }
    }

    /** What this screen holds outside its nodes, for debug dumps and input tests. */
    override fun inspectState(): Map<String, Any?> = mapOf("picked" to picked.peek())
}
// endregion
