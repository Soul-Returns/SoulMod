package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.DropdownOption
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitClipboard
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.SliderMath
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.maxLength
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import java.util.Locale

private val CODE = TypeStyle(10f, 400, 0f, false, 13f)
private const val CODE_COLOR = 0xFF8FA6C8.toInt()
private const val OPTION_LABEL_W = 110

private val COMPONENTS = listOf("Button", "Toggle", "Chip", "Slider")
private val ICON_NAMES = listOf("check", "download", "search", "spark", "trash", "users", "plus", "play")
private val ICON_OPTIONS = ICON_NAMES.map { DropdownOption(it, it, icon(it)) }
private val VARIANTS = ButtonVariant.entries.map { DropdownOption(it, it.name.lowercase(Locale.ROOT)) }
// Lazy: the gallery class (a screen) loads only once the page is built, never with the page list.
private val TINTS by lazy { Tokens.Tint.ALL.indices.map { DropdownOption(it, Gallery.TINT_NAMES[it]) } }
private val CHIP_STYLES = ChipStyle.entries.map { DropdownOption(it, it.name.lowercase(Locale.ROOT)) }
private val STEPS = listOf("continuous", "1", "5", "10", "25")

// The playground's options: they outlive the page, so switching pages keeps what was set.
private val component = state(0)
private val buttonLabel = state("Save")
private val variant = state(ButtonVariant.ACCENT)
private val withIcon = state(true)
private val iconName = state("check")
private val toggleLabel = state("Notifications")
private val toggleOn = state(true)
private val chipText = state("Live")
private val chipTint = state(2)
private val chipStyle = state(ChipStyle.WASH)
private val chipDot = state(true)
private val sliderLabel = state("Volume")
private val sliderValue = state(40.0)
private val sliderStep = state("5")
private val sliderTicks = state(false)
private val sliderRelease = state(false)
private val disabled = state(false)
private val forceHover = state(false)
private val forcePress = state(false)
private val forceFocus = state(false)
private val lastEvent = state("Try it: the result reacts like the real thing.")
private var clicks = 0

/** The playground: one component, its options as live controls, the result and the code line that makes it. */
internal val PLAYGROUND_PAGES: List<Page> = listOf(
    Page("playground", "Playground", "tools", "Examples") { g ->
        section("Component") {
            segmented(COMPONENTS, component.value, "Component") { component.value = it }
        }
        val c = component.value
        val code = codeFor(c)
        // Side by side when the page is wide (UI scale 1.5 and below on 1080p), else the result under the options.
        if (g.tree.width >= 1000) {
            grid(listOf(Track.fr(), Track.fr()), gap = 22) {
                column(gap = 10) {
                    caption("Options")
                    options(c)
                }
                column(gap = 10) {
                    caption("Result")
                    result(c, code)
                }
            }
        } else {
            section("Options") { options(c) }
            section("Result") { result(c, code) }
        }
    },
)

private fun KitBuilder.option(label: String, block: KitBuilder.() -> Unit) {
    row(gap = 10) {
        text(label, Tokens.Type.BODY, Tokens.Text.SECONDARY).fixedWidth(OPTION_LABEL_W)
        block()
    }.fixedHeight(30)
}

private fun KitBuilder.switch(label: String, value: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) {
    option(label) { toggle(value, label) { set(it) }.enabled(enabled) }
}

private fun KitBuilder.options(c: Int) {
    if (c == 0) {
        val iconOnly = variant.value == ButtonVariant.ICON
        option(if (iconOnly) "Label (tooltip)" else "Label") { textField(buttonLabel.value, "Label") { buttonLabel.value = it }.maxLength(24).fixedWidth(180).key("label") }
        option("Variant") { dropdown(variant.value, VARIANTS, "Variant") { variant.value = it } }
        // An icon button always has its icon.
        switch("Icon", withIcon.value || iconOnly, enabled = !iconOnly) { withIcon.value = it }
        if (withIcon.value || iconOnly) option("Which icon") { dropdown(iconName.value, ICON_OPTIONS, "Icon") { iconName.value = it } }
    } else if (c == 1) {
        option("Label") { textField(toggleLabel.value, "Narration label") { toggleLabel.value = it }.maxLength(24).fixedWidth(180).key("label") }
        switch("On", toggleOn.value) { toggleOn.value = it }
    } else if (c == 2) {
        option("Text") { textField(chipText.value, "Chip text") { chipText.value = it }.maxLength(20).fixedWidth(180).key("label") }
        option("Tint") { dropdown(chipTint.value, TINTS, "Tint") { chipTint.value = it } }
        option("Style") { dropdown(chipStyle.value, CHIP_STYLES, "Style") { chipStyle.value = it } }
        switch("Pulsing dot", chipDot.value) { chipDot.value = it }
    } else {
        option("Label") { textField(sliderLabel.value, "Narration label") { sliderLabel.value = it }.maxLength(24).fixedWidth(180).key("label") }
        option("Step") { dropdown(sliderStep.value, STEPS, "Step") { sliderStep.value = it } }
        switch("Tick marks", sliderTicks.value, enabled = sliderStep.value != "continuous") { sliderTicks.value = it }
        switch("Apply on release", sliderRelease.value) { sliderRelease.value = it }
    }
    // A chip takes no input: it has no interaction states.
    if (c != 2) {
        switch("Disabled", disabled.value) { disabled.value = it }
        switch("Force hover", forceHover.value) { forceHover.value = it }
        switch("Force press", forcePress.value) { forcePress.value = it }
        switch("Force focus", forceFocus.value) { forceFocus.value = it }
    }
}

private fun KitBuilder.result(c: Int, code: String) {
    surface(SurfaceStyle.FIELD) {
        center { live(c) }.grow()
    }.fixedHeight(120)
    text(if (c != 2 && forced()) "Forced states hold the look and take no input." else lastEvent.value, Tokens.Type.DETAIL, wrap = true)
    surface(SurfaceStyle.FIELD, gap = 6) {
        row(gap = 8, align = Align.START) {
            text(code, CODE, CODE_COLOR, wrap = true).grow()
            iconButton(icon("copy"), "Copy the code") {
                KitClipboard.write(code)
                lastEvent.value = "Code copied."
            }
        }
    }.pad(10, 8, 6, 8)
}

private fun forced(): Boolean = forceHover.value || forcePress.value || forceFocus.value

private fun <T : Node> T.states(): T {
    enabled(!disabled.value)
    if (forced()) force(forceHover.value, forcePress.value, forceFocus.value)
    return this
}

private fun stepOf(s: String): Double = s.toDoubleOrNull() ?: 0.0

private fun KitBuilder.live(c: Int) {
    if (c == 0) {
        val label = buttonLabel.value.ifBlank { "Button" }
        val onClick = {
            clicks++
            lastEvent.value = if (clicks == 1) "Clicked once." else "Clicked $clicks times."
        }
        if (variant.value == ButtonVariant.ICON) {
            iconButton(icon(iconName.value), label, onClick = onClick).states()
        } else {
            button(label, if (withIcon.value) icon(iconName.value) else null, variant.value, onClick).states()
        }
    } else if (c == 1) {
        toggle(toggleOn.value, toggleLabel.value) {
            toggleOn.value = it
            lastEvent.value = "onChange(" + it + ")"
        }.states()
    } else if (c == 2) {
        chip(chipText.value.ifBlank { "Chip" }, Tokens.Tint.ALL[chipTint.value], dot = chipDot.value, style = chipStyle.value)
    } else {
        slider(sliderValue.value, 0.0, 100.0, step = stepOf(sliderStep.value), label = sliderLabel.value, ticks = sliderTicks.value, applyOnRelease = sliderRelease.value) {
            sliderValue.value = it
            lastEvent.value = "onChange(" + SliderMath.format(it) + ")"
        }.fixedWidth(240).states()
    }
}

private fun quoted(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

private fun statesCode(): String {
    val sb = StringBuilder()
    if (disabled.value) sb.append(".enabled(false)")
    if (forced()) {
        val parts = ArrayList<String>(3)
        if (forceHover.value) parts.add("hover = true")
        if (forcePress.value) parts.add("press = true")
        if (forceFocus.value) parts.add("focus = true")
        sb.append(".force(").append(parts.joinToString(", ")).append(")")
    }
    return sb.toString()
}

private fun codeFor(c: Int): String {
    if (c == 0) {
        val label = quoted(buttonLabel.value.ifBlank { "Button" })
        val ic = "icon(" + quoted(iconName.value) + ")"
        if (variant.value == ButtonVariant.ICON) return "iconButton($ic, $label) { }" + statesCode()
        val args = StringBuilder(label)
        if (withIcon.value) args.append(", ").append(ic)
        if (variant.value != ButtonVariant.DEFAULT) {
            args.append(if (withIcon.value) ", " else ", variant = ").append("ButtonVariant.").append(variant.value.name)
        }
        return "button($args) { }" + statesCode()
    }
    if (c == 1) return "toggle(on, " + quoted(toggleLabel.value) + ") { on = it }" + statesCode()
    if (c == 2) {
        val sb = StringBuilder("chip(").append(quoted(chipText.value.ifBlank { "Chip" }))
        sb.append(", Tokens.Tint.").append(Gallery.TINT_NAMES[chipTint.value].uppercase(Locale.ROOT))
        if (chipDot.value) sb.append(", dot = true")
        if (chipStyle.value != ChipStyle.WASH) sb.append(", style = ChipStyle.").append(chipStyle.value.name)
        return sb.append(")").toString()
    }
    val sb = StringBuilder("slider(value, 0.0, 100.0")
    val step = stepOf(sliderStep.value)
    if (step > 0) sb.append(", step = ").append(String.format(Locale.ROOT, "%.1f", step))
    sb.append(", label = ").append(quoted(sliderLabel.value))
    if (sliderTicks.value && step > 0) sb.append(", ticks = true")
    if (sliderRelease.value) sb.append(", applyOnRelease = true")
    return sb.append(") { value = it }").append(statesCode()).toString()
}
