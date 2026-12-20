package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitColor
import com.soulreturns.soulkit.ui.PaletteItem
import com.soulreturns.soulkit.ui.PaletteRow
import com.soulreturns.soulkit.ui.PalettePreview
import com.soulreturns.soulkit.ui.choiceChip
import com.soulreturns.soulkit.ui.PaletteState
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.allow
import com.soulreturns.soulkit.ui.colorButton
import com.soulreturns.soulkit.ui.colorPanel
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.formField
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.invalid
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.maxLength
import com.soulreturns.soulkit.ui.numberField
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.openPalette
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.palette
import com.soulreturns.soulkit.ui.passwordField
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.steppedField
import com.soulreturns.soulkit.ui.textArea
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.validate
import java.util.Locale

/** The live values of the text pages (they outlive page switches, like a screen's own state would). */
private object TextDemo {
    val name = state("")
    val password = state("")
    val pin = state("")
    val submitted = state("")
    val note = state("Features and tools work as usual. Friends, contests and messages wait for the connection.")
    val volume = state(40.0)
    val scale = state(1.5)
    val hudScale = state(125.0)
    val accent = state(ChromaColor(Tokens.Accent.BASE))
    val glow = state(ChromaColor(0xB3A78BFA.toInt()))
    val inline = state(ChromaColor(0xCC69A5FF.toInt()))
    val ran = state("")
    val greeting = state("Hello ")
    val preview = PaletteState("nuc")
    val tracker = state(true)
    val filter = state("All")
}

private const val NOTE_MAX = 280

private val HIGHLIGHTS = mapOf(0x69A5FF to "Sky", 0x63D9AE to "Mint", 0xF4BE68 to "Gold", 0xFF8F9D to "Rose", 0xF2F4FF to "Snow")
private val HIGHLIGHT_COLORS = HIGHLIGHTS.keys.toList()

/** Minecraft's sixteen chat colors, the quick swatches of the presets specimen. */
private val QUICK_COLORS = listOf(
    0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
    0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF,
)

private fun minThree(text: String): String? = if (text.isNotEmpty() && text.length < 3) "At least 3 characters" else null

/** The palette entries of the gallery: the dashboard mock's, plus a profile lookup built from the query. */
private fun paletteItems(query: String): List<PaletteItem> {
    val ran = TextDemo.ran
    val base = listOf(
        PaletteItem("Nucleus run tracker", "Features", "Mining › Crystal Hollows", icon("pick")) { ran.value = "Nucleus run tracker" },
        PaletteItem("Nucleus chat compaction", "Features", "Mining › Crystal Hollows", icon("chat")) { ran.value = "Nucleus chat compaction" },
        PaletteItem("Metal Detector solver", "Features", "Mining › Mines of Divan", icon("target")) { ran.value = "Metal Detector solver" },
        PaletteItem("Nucleus profit", "Jump to", "Running contest · you're 2nd", icon("trophy")) { ran.value = "Nucleus profit" },
        PaletteItem("Friends", "Jump to", "3 online", icon("users"), keywords = "party players") { ran.value = "Friends" },
        PaletteItem("Settings", "Jump to", "Every option", icon("sliders"), shortcut = "Ctrl ,") { ran.value = "Settings" },
        PaletteItem("Keybinds", "Jump to", "7 commands on keys", icon("keys"), shortcut = "Ctrl B") { ran.value = "Keybinds" },
    )
    if (query.isBlank()) return base
    return base + PaletteItem("/sp ${query.trim()}", "Players", "Profile Viewer", icon("user")) { ran.value = "/sp ${query.trim()}" }
}

/** Rows with a description, an example drawn at the right and a note: the palette of an "add a line" button. */
private fun detailItems(): List<PaletteItem> {
    fun example(text: String, color: Int) = PalettePreview(96) { d, x, y, w, h ->
        d.panel(x, y, x + w, y + h, 6f, 0x40000000)
        d.text(text, x + 8f, y + (h - 13f) / 2f, Tokens.Type.SMALL, color)
    }
    return listOf(
        PaletteItem("Purse", "Money", detail = "Your coins, with a gain since a moment ago", tag = "SOUL", note = "\u2713 added", noteTint = Tokens.State.OK, preview = example("1,204,330", 0xFFFFAA00.toInt())) { TextDemo.ran.value = "Purse" },
        PaletteItem("Bank", "Money", detail = "Coins in your bank and the interest timer", preview = example("8.2M", 0xFFFFAA00.toInt())) { TextDemo.ran.value = "Bank" },
        PaletteItem("Time", "Time", detail = "The in-game time of day", preview = example("7:40pm", 0xFFAAAAAA.toInt())) { TextDemo.ran.value = "Time" },
    )
}

private fun KitBuilder.keyHelp(text: String) {
    text(text, Tokens.Type.DETAIL, wrap = true)
}

/** Gallery pages: text field, text area, number field, color picker, search palette. */
internal val TEXT_PAGES: List<Page> = listOf(
    Page("textfield", "Text field", "lock", "Inputs") { _ ->
        statesRow(
            "textField(value, \"Search\", icon(\"search\")) { }.force(focus = true) · .enabled(false) · .invalid(\"…\") · passwordField(…)",
            "rest" to { textField("", "Search features", icon("search")) {} },
            "hover" to { textField("", "Search features", icon("search")) {}.force(hover = true) },
            "focused, caret" to { textField("Nucleus", "Search features", icon("search")) {}.force(focus = true) },
            "filled" to { textField("SoulReturns", "Name") {} },
            "placeholder" to { textField("", "Your name") {} },
            "disabled" to { textField("Read only", "Name") {}.enabled(false) },
            "error" to { textField("ab", "Name") {}.invalid("At least 3 characters") },
            "masked" to { passwordField("hunter22", "Password") {} },
            perRow = 4,
        )
        section("Live: the value lives in a state") {
            grid(Track.repeat(2), gap = 18) {
                specimen("textField(name, \"Your name\").validate { … }.onSubmit { … } — state-bound field + scoped greeting") {
                    formField("Player name", "Press Enter to submit.") {
                        textField(TextDemo.name, "Your name", icon("user"))
                            .validate(::minThree)
                            .onSubmit { TextDemo.submitted.value = it }
                    }
                    scope {
                        val n = TextDemo.name.value
                        if (n.isNotEmpty()) text("Hello, $n", Tokens.Type.SMALL)
                        if (TextDemo.submitted.value.isNotEmpty()) text("Submitted: ${TextDemo.submitted.value}", Tokens.Type.SMALL, Tokens.State.OK)
                    }
                }
                specimen("passwordField(password, \"Password\") — the eye reveals, copy is off") {
                    formField("Export passphrase (optional)", "Used only when you export this preset.") {
                        passwordField(TextDemo.password, "Passphrase")
                    }
                }
                specimen("textField(pin, \"PIN\").maxLength(6).allow { it in '0'.code..'9'.code }") {
                    formField("PIN", "Up to 6 digits only.") {
                        textField(TextDemo.pin, "PIN").maxLength(6).allow { it in '0'.code..'9'.code }
                    }
                }
                specimen("field.insert(\"{name}\") — a toolbar puts text at the caret") {
                    val field = textField(TextDemo.greeting, "Greeting")
                    row(gap = 6) {
                        button("Insert {name}") { field.insert("{name}") }
                        button("Insert !") { field.insert("!") }
                    }
                }
            }
        }
        section("Keyboard and mouse") {
            keyHelp(
                "Ctrl+A selects all, Ctrl+C/X/V copy, cut and paste, Ctrl+Z undoes a word at a time (Ctrl+Y or Ctrl+Shift+Z redo). " +
                    "Ctrl+←/→ jump by word, Ctrl+Backspace/Delete delete one; Shift extends. Click places the caret, drag or Shift+click " +
                    "selects, a double click takes a word, a triple click everything.",
            )
        }
    },
    Page("textarea", "Text area", "pin", "Inputs") { _ ->
        val sample = "Features and tools work as usual.\nFriends, contests and messages wait for the connection."
        statesRow(
            "textArea(value, \"Notes\", minRows = 3) { }",
            "rest" to { textArea("", "Notes for this profile") {}.fixedWidth(250) },
            "hover" to { textArea("", "Notes for this profile") {}.fixedWidth(250).force(hover = true) },
            "focused, caret" to { textArea(sample, "Notes") {}.fixedWidth(250).force(focus = true) },
            "disabled" to { textArea(sample, "Notes") {}.fixedWidth(250).enabled(false) },
            "error" to { textArea("x", "Notes") {}.fixedWidth(250).invalid("Write at least a sentence") },
            "scrolls past maxRows" to { textArea("$sample\n$sample\n$sample", "Notes", maxRows = 4) {}.fixedWidth(250) },
            perRow = 2,
        )
        section("Live: wraps to the width, grows to 6 rows, then scrolls") {
            specimen("textArea(note, \"Notes\", maxRows = 6).maxLength($NOTE_MAX)") {
                formField("Notes") {
                    textArea(TextDemo.note, "When do you use this layout?", minRows = 3, maxRows = 6).maxLength(NOTE_MAX)
                }.limits(maxW = 380)
                scope { text("${TextDemo.note.value.length} / $NOTE_MAX", Tokens.Type.SMALL) }
            }
            keyHelp("Enter starts a new line, Up/Down move by visual line, Home/End go to the line's ends (with Ctrl: the text's), Page Up/Down by a screen; the wheel scrolls.")
        }
    },
    Page("number", "Number field", "plus", "Inputs") { _ ->
        statesRow(
            "numberField(40.0, min = 0.0, max = 100.0, step = 5.0) { }",
            "rest" to { numberField(40.0, 0.0, 100.0, 5.0) {} },
            "hover" to { numberField(40.0, 0.0, 100.0, 5.0) {}.force(hover = true) },
            "focused, caret" to { numberField(40.0, 0.0, 100.0, 5.0) {}.force(focus = true) },
            "disabled" to { numberField(40.0, 0.0, 100.0, 5.0) {}.enabled(false) },
            "out of range" to { numberField(150.0, 0.0, 100.0, 5.0) {} },
            "decimals = 2" to { numberField(1.25, 0.0, 3.0, 0.05, decimals = 2) {} },
            perRow = 3,
        )
        section("Exact entry and slider") {
            specimen("steppedField(scale, 75.0, 225.0, 25.0, \"HUD scale\", unit = \"%\")") {
                steppedField(TextDemo.hudScale, 75.0, 225.0, 25.0, "HUD scale", unit = "%")
                scope { text("Applied: ${TextDemo.hudScale.value.toInt()}%", Tokens.Type.DETAIL) }
            }
        }
        section("Live: arrows, the stepper and the wheel (while focused) step; Shift steps ten") {
            grid(Track.repeat(2), gap = 18) {
                specimen("numberField(volume.value, 0.0, 100.0, step = 5.0) { volume.value = it }") {
                    numberField(TextDemo.volume.value, 0.0, 100.0, 5.0) { TextDemo.volume.value = it }.label("Volume")
                    text(String.format(Locale.ROOT, "Volume %.0f %%", TextDemo.volume.value), Tokens.Type.SMALL)
                }
                specimen("numberField(scale.value, 0.5, 3.0, step = 0.1, decimals = 1) { … }") {
                    numberField(TextDemo.scale.value, 0.5, 3.0, 0.1, decimals = 1) { TextDemo.scale.value = it }.label("Scale")
                    text(String.format(Locale.ROOT, "Scale %.1f×", TextDemo.scale.value), Tokens.Type.SMALL)
                }
            }
            keyHelp("Hold either stepper half or Up/Down: the first repeat follows after 400 ms, then 60 ms between steps, accelerating to 20 ms. Release, move off that half, or leave the field to stop.")
            keyHelp("Exact entry applies on Enter or when you leave the field. Fix an invalid value or press Esc to restore the applied value.")
        }
    },
    Page("color", "Color picker", "eye", "Inputs") { _ ->
        statesRow(
            "colorButton(ChromaColor(argb)) { }.force(press = true) holds it open-looking",
            "closed" to { colorButton(ChromaColor(Tokens.Accent.BASE)) {} },
            "hover" to { colorButton(ChromaColor(Tokens.Accent.BASE)) {}.force(hover = true) },
            "focused" to { colorButton(ChromaColor(Tokens.Accent.BASE)) {}.force(focus = true) },
            "open" to { colorButton(ChromaColor(Tokens.Accent.BASE)) {}.force(press = true) },
            "translucent" to { colorButton(ChromaColor(0x80F472B6.toInt())) {} },
            "chroma" to { colorButton(ChromaColor(Tokens.Accent.BASE, chroma = true)) {} },
            "disabled" to { colorButton(ChromaColor(Tokens.Tint.AMBER)) {}.enabled(false) },
            "inherited" to { colorButton(ChromaColor(Tokens.Tint.AMBER), placeholder = "Default") {} },
            "unset" to { colorButton(ChromaColor(0x00FFFFFF), placeholder = "None") {} },
            perRow = 5,
        )
        section("Open: the popover's panel, inline") {
            flow(gap = 18, align = Align.START) {
                specimen("colorPanel(color, presets = colors) { … }") {
                    surface(SurfaceStyle.POPUP) {
                        colorPanel(TextDemo.inline.value, presets = HIGHLIGHT_COLORS) { TextDemo.inline.value = it }
                            .limits(maxW = 260).presetNames = HIGHLIGHTS
                    }.pad(12)
                }
                specimen("colorPanel(…, alpha = false, chroma = false)") {
                    surface(SurfaceStyle.POPUP) { colorPanel(TextDemo.inline.value, alpha = false, chroma = false) { TextDemo.inline.value = it } }.pad(12)
                }
                specimen("colorPanel(…, presets = listOf(0xFF5555, …))") {
                    surface(SurfaceStyle.POPUP) { colorPanel(TextDemo.inline.value, alpha = false, presets = QUICK_COLORS) { TextDemo.inline.value = it } }.pad(12)
                }
            }
        }
        section("Live: click a button, the picker opens below it") {
            grid(Track.repeat(2), gap = 18) {
                specimen("colorButton(accent.value) { accent.value = it }") {
                    row(gap = 10) {
                        colorButton(TextDemo.accent.value, presets = HIGHLIGHT_COLORS) { TextDemo.accent.value = it }
                            .label("Accent").presetNames = HIGHLIGHTS
                        text(if (TextDemo.accent.value.chroma) "chroma" else KitColor.hex(TextDemo.accent.value.argb), Tokens.Type.SMALL)
                    }
                }
                specimen("colorButton(glow.value, alpha = true) { … }") {
                    row(gap = 10) {
                        colorButton(TextDemo.glow.value) { TextDemo.glow.value = it }.label("Glow")
                        text(KitColor.hex(TextDemo.glow.value.argb, alpha = true), Tokens.Type.SMALL)
                    }
                }
            }
            keyHelp("Drag or use arrows (Shift: ten steps). Enter applies a hex color; Esc restores it. Chroma keeps opacity editable. Pick a preset to switch back to a solid color.")
        }
    },
    Page("palette", "Search palette", "search", "Feedback") { g ->
        statesRow(
            "PaletteItem(title, group, sub, icon, shortcut) { action }",
            "rest" to { add(PaletteRow(paletteItems("")[1], 0, false, null) {}).alignSelf(Align.STRETCH) },
            "hover" to { add(PaletteRow(paletteItems("")[1], 0, false, null) {}).alignSelf(Align.STRETCH).force(hover = true) },
            "selected" to { add(PaletteRow(paletteItems("")[0], 0, true, null) {}).alignSelf(Align.STRETCH) },
            "with shortcut" to { add(PaletteRow(paletteItems("")[5], 0, false, null) {}).alignSelf(Align.STRETCH) },
            "detail, preview, note" to { add(PaletteRow(detailItems()[0], 0, false, null) {}).alignSelf(Align.STRETCH) },
            "detail, selected" to { add(PaletteRow(detailItems()[1], 0, true, null) {}).alignSelf(Align.STRETCH) },
            perRow = 2,
        )
        section("Open (the panel inline; type, Up/Down, Enter, hover and click work here too)") {
            palette(TextDemo.preview, "Search features, players, pages") { paletteItems(it) }.fixedWidth(520)
            if (TextDemo.ran.value.isNotEmpty()) text("Ran: ${TextDemo.ran.value}", Tokens.Type.SMALL, Tokens.State.OK)
        }
        section("Live: as an overlay") {
            specimen("tree.openPalette(placeholder = \"Search\") { query -> items }") {
                row(gap = 10) {
                    button("Open the palette", icon("search"), ButtonVariant.ACCENT) {
                        g.tree.openPalette(placeholder = "Search features, players, pages") { paletteItems(it) }
                    }
                    kbd("Ctrl K")
                }
            }
            specimen("openPalette(keepOpen = { it.group == \"Switches\" }) { … }: Enter flips, the palette stays") {
                row(gap = 10) {
                    button("Open with a switch", icon("sliders")) {
                        g.tree.openPalette(placeholder = "Search features", keepOpen = { it.group == "Switches" }) {
                            val on = TextDemo.tracker.peek()
                            val toggle = PaletteItem(
                                "Show tracker", "Switches", "Crystal Hollows", icon("pick"),
                                note = if (on) "On" else "Off", noteTint = if (on) Tokens.State.OK else Tokens.Text.SECONDARY,
                                verb = if (on) "Turn off" else "Turn on",
                            ) { TextDemo.tracker.update { !it } }
                            listOf(toggle) + paletteItems("")
                        }
                    }
                    text(if (TextDemo.tracker.value) "Tracker on" else "Tracker off", Tokens.Type.SMALL)
                }
            }
            specimen("openPalette(width = 640, header = { chips }, footer = { … }) { … }: detail rows, filter chips") {
                button("Open with filters", icon("plus")) {
                    g.tree.openPalette(
                        placeholder = "Search lines",
                        width = 640,
                        header = {
                            row(gap = 6) {
                                for (f in listOf("All", "Money", "Time")) choiceChip(f, TextDemo.filter.value == f) { TextDemo.filter.value = f }
                            }
                        },
                        footer = { text("Adds under the selected line · Enter add · Esc close", Tokens.Type.SMALL, Tokens.Text.DIM) },
                    ) { detailItems().filter { TextDemo.filter.value == "All" || it.group == TextDemo.filter.value } }
                }
            }
            keyHelp(
                "Results rank exact > prefix > word start > letters in order (ties keep the caller's order); pass a PaletteRanker to rank " +
                    "your own way. Groups follow their best result. The host binds its own shortcut (Ctrl K) to openPalette. An item keepOpen " +
                    "accepts runs without closing the palette, which then asks for its items again (PaletteState.refresh()).",
            )
        }
    },
)
