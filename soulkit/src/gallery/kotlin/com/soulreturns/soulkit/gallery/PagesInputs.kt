package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.CheckValue
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitKeyCombo
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.SliderMath
import com.soulreturns.soulkit.ui.StripItem
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.formField
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.keyCapture
import com.soulreturns.soulkit.ui.radioGroup
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.segmentedItems
import com.soulreturns.soulkit.ui.shortcutCapture
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tabLabels
import com.soulreturns.soulkit.ui.tabs
import com.soulreturns.soulkit.ui.textField
import java.util.Locale

// Live values of the pages below; they live as long as the game does, so a page keeps its state when revisited.
private val segLive = state(1)
private val segWide = state(2)
private val segIcons = state(0)
private val tabLive = state(0)
private val tabIcons = state(1)
private val tabWide = state(3)
private val checkLive = state(listOf(true, false, true))
private val radioV = state(1)
private val radioH = state(0)
private val sliderPlain = state(40.0)
private val sliderStep = state(3.0)
private val sliderDense = state(150.0)
private val sliderPercent = state(0.65)
private val sliderRelease = state(50.0)
private val sliderApplied = state(0)
private val keyLive = state<KitKeyCombo?>(KitKeyCombo.of(Keys.A + 10, Keys.CTRL))
private val keyMouse = state<KitKeyCombo?>(null)
private val editorKey = state<KitKeyCombo?>(KitKeyCombo.of(Keys.A + ('M' - 'A'), Keys.CTRL))
private val editorCommand = state("soul gui")

private val DAYS = listOf("Day", "Week", "Month")
private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September")
private val PAGES_TABS = listOf("Overview", "Stats", "Settings")

// Shorter labels for the states row: three strips side by side fit at UI scale 2.
private val STATE_TABS = listOf("Home", "Stats", "Log")

private fun fmt1(v: Double): String = String.format(Locale.ROOT, "%.1f", v)

/** Gallery pages: segmented control, tabs, checkbox, radio, slider, key capture. */
internal val INPUT_PAGES: List<Page> = listOf(
    Page("segmented", "Segmented control", "bar", "Inputs") { _ ->
        statesRow(
            "segmented(options, selected) { }.force(hover = true, pointerX = 0.15f)   .enabled(false)",
            "hover first" to { segmented(DAYS, 1) {}.force(hover = true, pointerX = 0.15f) },
            "hover middle" to { segmented(DAYS, 0) {}.force(hover = true, pointerX = 0.5f) },
            "hover last" to { segmented(DAYS, 1) {}.force(hover = true, pointerX = 0.85f) },
            "rest" to { segmented(DAYS, 1) {} },
            "pressed" to { segmented(DAYS, 1) {}.force(press = true) },
            "focused" to { segmented(DAYS, 1) {}.force(focus = true) },
            "disabled" to { segmented(DAYS, 1) {}.enabled(false) },
            "icons" to { segmentedItems(listOf(StripItem("Grid", icon("grid")), StripItem("List", icon("list"))), 0) {} },
            perRow = 3,
        )
        section("Live: arrows move the choice while it is focused, the marker slides") {
            specimen("val range = state(1)  …  segmented(listOf(\"Day\", \"Week\", \"Month\"), range.value) { range.value = it }") {
                segmented(DAYS, segLive.value, "Range") { segLive.value = it }
                text("Selected: ${DAYS[segLive.value]}", Tokens.Type.DETAIL)
            }
            specimen("segmentedItems(listOf(StripItem(\"Grid\", icon(\"grid\")), StripItem(\"Off\", enabled = false), …), …)") {
                segmentedItems(
                    listOf(StripItem("Grid", icon("grid")), StripItem("List", icon("list")), StripItem("Chart", icon("chart")), StripItem("Locked", icon("lock"), enabled = false)),
                    segIcons.value, "View",
                ) { segIcons.value = it }
            }
        }
        section("Too many for the width: wheel or drag scrolls, the choice stays in view") {
            specimen("segmented(months, selected, …).fixedWidth(280)  — try the arrow keys") {
                segmented(MONTHS, segWide.value, "Month") { segWide.value = it }.fixedWidth(280)
            }
        }
    },
    Page("tabs", "Tabs", "move", "Inputs") { _ ->
        val withCounts = listOf(StripItem("Inbox", icon("chat"), 12), StripItem("Sent", icon("upload")), StripItem("Spam", count = 3), StripItem("Archive", enabled = false))
        statesRow(
            "tabLabels(labels, selected) { }.force(hover = true)   .enabled(false)",
            "rest" to { tabLabels(STATE_TABS, 0) {} },
            "hover" to { tabLabels(STATE_TABS, 0) {}.force(hover = true) },
            "pressed" to { tabLabels(STATE_TABS, 0) {}.force(press = true) },
            "focused" to { tabLabels(STATE_TABS, 0) {}.force(focus = true) },
            "disabled" to { tabLabels(STATE_TABS, 0) {}.enabled(false) },
            "icon + count" to { tabs(withCounts, 0) {} },
            perRow = 3,
        )
        section("Live: the underline slides and resizes") {
            specimen("val tab = state(0)  …  tabLabels(listOf(\"Overview\", \"Stats\", \"Settings\"), tab.value) { tab.value = it }") {
                tabLabels(PAGES_TABS, tabLive.value, "Section") { tabLive.value = it }.fixedWidth(300)
                text("Showing ${PAGES_TABS[tabLive.value]}", Tokens.Type.DETAIL)
            }
            specimen("tabs(listOf(StripItem(\"Inbox\", icon(\"chat\"), 12), …), …)  — icons, counts, a disabled tab") {
                tabs(withCounts, tabIcons.value, "Mail") { tabIcons.value = it }.fixedWidth(380)
            }
        }
        section("Too many for the width: scrolls like the segmented control") {
            specimen("tabLabels(months, selected, …).fixedWidth(260)") {
                tabLabels(MONTHS, tabWide.value, "Month") { tabWide.value = it }.fixedWidth(260)
            }
        }
    },
    Page("checkbox", "Checkbox", "checklist", "Inputs") { _ ->
        statesRow(
            "checkbox(checked, \"Label\") { }.force(hover = true)   checkbox(CheckValue.MIXED, …)",
            "off" to { checkbox(false, "Off") {} },
            "on" to { checkbox(true, "On") {} },
            "mixed" to { checkbox(CheckValue.MIXED, "Mixed") {} },
            "hover" to { checkbox(false, "Hover") {}.force(hover = true) },
            "pressed" to { checkbox(false, "Pressed") {}.force(press = true) },
            "focused" to { checkbox(true, "Focused") {}.force(focus = true) },
            "disabled" to { checkbox(true, "Disabled") {}.enabled(false) },
            perRow = 4,
        )
        section("Live: the check is stroked in; a parent box shows the mixed dash") {
            specimen("checkbox(all, \"Select all\") { … }  — mixed while some are on") {
                val on = checkLive.value
                val count = on.count { it }
                row(gap = 8) {
                    checkbox(if (count == 0) CheckValue.OFF else if (count == on.size) CheckValue.ON else CheckValue.MIXED, "Select all") { turnOn -> checkLive.value = List(on.size) { turnOn } }
                    text("$count of ${on.size}", Tokens.Type.DETAIL)
                }
                val names = listOf("Nucleus run tracker", "Metal Detector solver", "Commissions HUD")
                for (i in names.indices) {
                    checkbox(on[i], names[i]) { v -> checkLive.value = on.mapIndexed { j, b -> if (j == i) v else b } }
                }
            }
        }
    },
    Page("radio", "Radio group", "check", "Inputs") { _ ->
        val options = listOf("Small", "Medium", "Large")
        statesRow(
            "radioGroup(options, selected) { }.force(hover = true)",
            "rest" to { radioGroup(options, 1) {} },
            "hover" to { radioGroup(options, 1) {}.force(hover = true) },
            "pressed" to { radioGroup(options, 1) {}.force(press = true) },
            "focused" to { radioGroup(options, 1) {}.force(focus = true) },
            "disabled" to { radioGroup(options, 1) {}.enabled(false) },
            "none chosen" to { radioGroup(options, -1) {} },
            perRow = 3,
        )
        section("Live: one Tab stop, arrows move the choice (wrapping), the dot pops in") {
            row(gap = 40, align = Align.START) {
                specimen("radioGroup(areas, visibility.value) { … }") {
                    text("Show tracker in", Tokens.Type.LABEL)
                    radioGroup(listOf("Everywhere", "Mining islands only", "Crystal Hollows and Glacite Mineshafts only"),
                        radioV.value, label = "Show tracker in") { radioV.value = it }.fixedWidth(200)
                }
                specimen("radioGroup(options, selected, horizontal = true)") {
                    radioGroup(options, radioH.value, horizontal = true, label = "Density") { radioH.value = it }
                }
            }
        }
    },
    Page("slider", "Slider", "sun", "Inputs") { _ ->
        statesRow(
            "slider(value, 0.0, 100.0) { }.force(hover = true)   .fixedWidth(150)",
            "rest" to { slider(40.0, 0.0, 100.0) {}.fixedWidth(150) },
            "hover" to { slider(40.0, 0.0, 100.0) {}.fixedWidth(150).force(hover = true) },
            "pressed" to { slider(40.0, 0.0, 100.0) {}.fixedWidth(150).force(press = true) },
            "focused" to { slider(40.0, 0.0, 100.0) {}.fixedWidth(150).force(focus = true) },
            "disabled" to { slider(40.0, 0.0, 100.0) {}.fixedWidth(150).enabled(false) },
            "ticks" to { slider(3.0, 0.0, 6.0, step = 1.0, ticks = true) {}.fixedWidth(150) },
            perRow = 3,
        )
        section("Live: drag, click the track, or use the keyboard (arrows, PageUp/PageDown, Home/End)") {
            specimen("slider(volume, 0.0, 100.0) — bound state; dragging redraws only the control") {
                slider(sliderPlain, 0.0, 100.0, label = "Volume").fixedWidth(300)
            }
            specimen("slider(zoom, 0.0, 6.0, step = 1.0, ticks = true, format = { \"x\" + it.toInt() })") {
                slider(sliderStep, 0.0, 6.0, step = 1.0, label = "Zoom", ticks = true, format = { "x" + it.toInt() }).fixedWidth(300)
            }
            specimen("25–400% in steps of 5%, on a 200 px control") {
                slider(sliderDense, 25.0, 400.0, step = 5.0, label = "Scale", ticks = true, format = { "${it.toInt()}%" }).fixedWidth(200)
            }
            specimen("slider(opacity, 0.0, 1.0, step = 0.05, format = { (it * 100).toInt().toString() + \" %\" })") {
                slider(sliderPercent, 0.0, 1.0, step = 0.05, label = "Opacity", format = { (it * 100 + 0.5).toInt().toString() + " %" }).fixedWidth(300)
            }
        }
        section("applyOnRelease: the knob follows, onChange fires once when you let go") {
            specimen("slider(size, 10.0, 90.0, step = 0.5, applyOnRelease = true) { applied++ }") {
                slider(sliderRelease, 10.0, 90.0, step = 0.5, label = "Size", applyOnRelease = true, format = ::fmt1) {
                    sliderApplied.update { it + 1 }
                }.fixedWidth(300)
                scope { text("applied ${sliderApplied.value} times, last ${SliderMath.format(sliderRelease.value)}", Tokens.Type.DETAIL) }
            }
        }
    },
    Page("keycapture", "Key capture", "keys", "Inputs") { _ ->
        val combo = KitKeyCombo.of(Keys.A + 10, Keys.CTRL)
        statesRow(
            "keyCapture(combo) { }.force(hover = true)   .also { it.holdListening = true }",
            "bound" to { keyCapture(combo) {} },
            "hover" to { keyCapture(combo) {}.force(hover = true) },
            "pressed" to { keyCapture(combo) {}.force(press = true) },
            "focused" to { keyCapture(combo) {}.force(focus = true) },
            "listening" to { keyCapture(combo) {}.also { it.holdListening = true }.force(focus = true) },
            "unbound" to { keyCapture(null) {} },
            "mouse" to { keyCapture(KitKeyCombo.mouse(3)) {} },
            "disabled" to { keyCapture(combo) {}.enabled(false) },
            perRow = 4,
        )
        section("Shortcut conflicts: Ctrl + K already opens Soul search") {
            row(gap = 24, align = Align.START) {
                specimen("shortcutCapture(key, label, conflict = { … })") {
                    shortcutCapture(editorKey, "Open HUD editor", conflict = { if (it == combo) "Open Soul search" else null })
                }
                specimen("formField(label, hint) { textField(command) }") {
                    formField("Command", "The slash is added for you.") {
                        textField(editorCommand, "soul gui").also { it.prefix = "/" }
                    }
                }
            }
        }
        section("Compact: Esc cancels recording. When idle, press Delete or right-click and choose Clear.") {
            specimen("val key = state<KitKeyCombo?>(…)  …  keyCapture(key.value) { key.value = it }") {
                keyCapture(keyLive.value, "Open palette") { keyLive.value = it }
                text("Value: " + (keyLive.value?.serialize() ?: "none") + "   ·   " + (keyLive.value?.label() ?: "unbound"), Tokens.Type.DETAIL)
            }
            specimen("keyCapture(null) { … }  — an unbound one") {
                keyCapture(keyMouse.value, "Attack") { keyMouse.value = it }
                text("Value: " + (keyMouse.value?.serialize() ?: "none"), Tokens.Type.DETAIL)
            }
        }
        section("KitKeyCombo: names and the text form (KitKeyCombo.parse reads it back)") {
            val samples = listOf(
                KitKeyCombo.of(Keys.A + 10, Keys.CTRL),
                KitKeyCombo.of(Keys.F1 + 4, Keys.CTRL or Keys.SHIFT),
                KitKeyCombo.of(Keys.SPACE, Keys.ALT),
                KitKeyCombo.of(Keys.PAGE_UP, 0),
                KitKeyCombo.of(Keys.DIGIT_0 + 7, Keys.SUPER),
                KitKeyCombo.mouse(0),
                KitKeyCombo.mouse(4),
            )
            for (c in samples) {
                row(gap = 10) {
                    keyCapture(c) {}.force()
                    text(c.serialize(), Tokens.Type.SMALL)
                }
            }
        }
    },
)
