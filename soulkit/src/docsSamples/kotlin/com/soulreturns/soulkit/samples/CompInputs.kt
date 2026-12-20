package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.CheckValue
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.DropdownOption
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitKeyCombo
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.StripItem
import com.soulreturns.soulkit.ui.allow
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.colorButton
import com.soulreturns.soulkit.ui.colorPanel
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.formField
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.keyCapture
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.maxLength
import com.soulreturns.soulkit.ui.numberField
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.passwordField
import com.soulreturns.soulkit.ui.radioGroup
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.segmentedItems
import com.soulreturns.soulkit.ui.shortcutCapture
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.steppedField
import com.soulreturns.soulkit.ui.tabLabels
import com.soulreturns.soulkit.ui.tabs
import com.soulreturns.soulkit.ui.textArea
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.validate

// The samples of components-inputs.md. Each region is one complete piece: the state it binds to and the build code.
// In a real mod the state lives in your screen or your own config object; here it sits at file level to keep each
// sample self-contained.

// region button
private val saves = state(0)

fun KitBuilder.saveButtons(close: () -> Unit) {
    row(gap = 8) {
        button("Save", icon("check"), ButtonVariant.ACCENT) { saves.update { it + 1 } }
        button("Cancel", variant = ButtonVariant.GHOST, onClick = close)
        iconButton(icon("close"), "Close", spin = true, onClick = close)
        // Only this scope rebuilds when the count changes.
        scope { text("Saved ${saves.value} times", Tokens.Type.DETAIL) }
    }
}
// endregion

// region buttonStates
fun KitBuilder.buttonStates() {
    row(gap = 8) {
        button("Rest") {}
        button("Hover") {}.force(hover = true)
        button("Pressed") {}.force(hover = true, press = true)
        button("Focused") {}.force(focus = true)
        button("Disabled") {}.enabled(false)
    }
}
// endregion

// region toggle
private val tracker = state(true)

fun KitBuilder.trackerSwitch() {
    row(gap = 10) {
        // The switch itself has no visible text: the label is what the narrator reads.
        toggle(tracker, "Run tracker")
        text("Run tracker", Tokens.Type.BODY)
    }
}
// endregion

// region toggleUnbound
fun KitBuilder.switchFor(on: Boolean, name: String, set: (Boolean) -> Unit) {
    toggle(on, name) { set(it) }
}
// endregion

// region segmented
private val range = state(1)
private val RANGES = listOf("Day", "Week", "Month")

fun KitBuilder.rangePicker() {
    scope {
        segmented(RANGES, range.value, "Range") { range.value = it }
        text("Showing the last ${RANGES[range.value].lowercase()}", Tokens.Type.DETAIL)
    }
}
// endregion

// region segmentedIcons
private val view = state(0)

fun KitBuilder.viewPicker() {
    scope {
        segmentedItems(
            listOf(StripItem("Grid", icon("grid")), StripItem("List", icon("list")), StripItem("Chart", icon("chart"), enabled = false)),
            view.value, "View",
        ) { view.value = it }
    }
}
// endregion

// region tabs
private val mailTab = state(0)

fun KitBuilder.mailTabs() {
    scope {
        tabs(
            listOf(StripItem("Inbox", icon("chat"), count = 12), StripItem("Sent", icon("upload")), StripItem("Archive", enabled = false)),
            mailTab.value, "Mail",
        ) { mailTab.value = it }
        if (mailTab.value == 0) text("12 unread messages") else text("Nothing sent yet")
    }
}
// endregion

// region tabLabels
private val section = state(0)

fun KitBuilder.sectionTabs() {
    scope {
        tabLabels(listOf("Overview", "Stats", "Settings"), section.value, "Section") { section.value = it }.fixedWidth(300)
    }
}
// endregion

// region checkbox
private val autoJoin = state(false)

fun KitBuilder.autoJoinBox() {
    checkbox(autoJoin, "Join parties automatically")
}
// endregion

// region checkboxMixed
private val parts = state(listOf(true, false, true))
private val PART_NAMES = listOf("Run tracker", "Solver", "Commissions")

fun KitBuilder.partBoxes() {
    scope {
        val on = parts.value
        val count = on.count { it }
        val all = if (count == 0) CheckValue.OFF else if (count == on.size) CheckValue.ON else CheckValue.MIXED
        checkbox(all, "Select all") { v -> parts.value = List(on.size) { v } }
        for (i in on.indices) {
            checkbox(on[i], PART_NAMES[i]) { v -> parts.value = on.mapIndexed { j, b -> if (j == i) v else b } }
        }
    }
}
// endregion

// region radio
private val density = state(1)

fun KitBuilder.densityPicker() {
    scope {
        radioGroup(listOf("Compact", "Normal", "Roomy"), density.value, label = "Density") { density.value = it }
    }
}
// endregion

// region slider
private val volume = state(40.0)
private val zoom = state(2.0)
private val opacity = state(0.65)

fun KitBuilder.sliders() {
    slider(volume, 0.0, 100.0, label = "Volume").fixedWidth(300)
    slider(zoom, 1.0, 6.0, step = 1.0, label = "Zoom", ticks = true, format = { "x" + it.toInt() }).fixedWidth(300)
    slider(opacity, 0.0, 1.0, step = 0.05, label = "Opacity", format = { (it * 100 + 0.5).toInt().toString() + " %" }).fixedWidth(300)
}
// endregion

// region sliderRelease
private val fontSize = state(12.0)

fun KitBuilder.fontSizeSlider(apply: (Double) -> Unit) {
    // The knob follows the pointer; the state and apply() get the value once, on release.
    slider(fontSize, 8.0, 24.0, step = 0.5, label = "Font size", applyOnRelease = true) { apply(it) }.fixedWidth(300)
}
// endregion

// region keyCapture
private val openKey = state<KitKeyCombo?>(KitKeyCombo.of(Keys.A + ('K' - 'A'), Keys.CTRL))

fun KitBuilder.openKeyRow() {
    scope {
        row(gap = 10) {
            text("Open the menu", Tokens.Type.BODY).grow()
            keyCapture(openKey.value, "Open the menu") { openKey.value = it }
        }
    }
}

// Store a binding as text and read it back.
fun storedKey(): String? = openKey.peek()?.serialize()

fun restoreKey(text: String) {
    openKey.value = KitKeyCombo.parse(text)
}
// endregion

// region shortcutCapture
private val editorKey = state<KitKeyCombo?>(KitKeyCombo.of(Keys.A + ('M' - 'A'), Keys.CTRL))
private val searchKey = KitKeyCombo.of(Keys.A + ('K' - 'A'), Keys.CTRL)

fun KitBuilder.editorShortcut() {
    shortcutCapture(editorKey, "Open HUD editor", conflict = { if (it == searchKey) "Search" else null })
}
// endregion

// region textField
private val playerName = state("")

fun KitBuilder.nameField(submit: (String) -> Unit) {
    formField("Player name", "Press Enter to look up this player.") {
        textField(playerName, "Name", icon("user"))
            .validate { if (it.length < 3) "At least 3 characters" else null }
            .maxLength(16)
            .onSubmit(submit)
    }
    scope {
        val n = playerName.value
        if (n.isNotEmpty()) text("Looking up $n", Tokens.Type.DETAIL)
    }
}
// endregion

// region textFieldKinds
private val password = state("")
private val pin = state("")
private val notes = state("")

fun KitBuilder.otherFields() {
    passwordField(password, "Password")
    textField(pin, "PIN").maxLength(6).allow { it in '0'.code..'9'.code }
    textArea(notes, "Notes", minRows = 3, maxRows = 6).maxLength(280).fixedWidth(380)
}
// endregion

// region numberField
private val runs = state(50.0)

fun KitBuilder.runsField() {
    scope {
        numberField(runs.value, min = 1.0, max = 500.0, step = 5.0) { runs.value = it }.label("Runs")
    }
}
// endregion

// region steppedField
private val hudScale = state(125.0)

fun KitBuilder.scaleField() {
    steppedField(hudScale, min = 75.0, max = 225.0, step = 25.0, label = "HUD scale", unit = "%")
}
// endregion

// region colorButton
private val glow = state(ChromaColor(Tokens.Accent.BASE))

fun KitBuilder.glowColor() {
    scope {
        row(gap = 10) {
            text("Glow color", Tokens.Type.BODY).grow()
            colorButton(glow.value) { glow.value = it }.label("Glow color")
        }
    }
}
// endregion

// region colorPanel
private val tint = state(ChromaColor(Tokens.Tint.GREEN))

fun KitBuilder.inlinePicker() {
    scope {
        colorPanel(tint.value, alpha = false, chroma = false) { tint.value = it }
    }
}
// endregion

// region dropdown
private val AREAS = listOf(
    DropdownOption("mining", "Mining", icon("pick")),
    DropdownOption("fishing", "Fishing", icon("fish")),
    DropdownOption("combat", "Combat (soon)", icon("sword"), enabled = false),
)
private val area = state("mining")
private val sound = state("Bell")

fun KitBuilder.areaAndSound() {
    scope {
        dropdown(area.value, AREAS, "Area") { area.value = it }
        // Plain strings: each is its own value and label.
        dropdown(sound.value, listOf("Bell", "Chime", "Pling", "Bass"), "Sound") { sound.value = it }
            .also { it.maxListHeight = 180 }
    }
}
// endregion

// region chips
fun KitBuilder.statusParts() {
    row(gap = 8) {
        chip("LIVE", Tokens.Tint.AMBER, dot = true)
        chip("Connected", Tokens.State.OK, dot = true, style = ChipStyle.PLAIN)
        chip("Offline · retrying", Tokens.State.WARN, style = ChipStyle.STATUS)
        badge(3, Tokens.Tint.GREEN)
        badge(128, solid = false)
        dot(Tokens.Tint.GREEN)
        kbd("Ctrl K")
    }
}
// endregion
