package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.CountUp
import com.soulreturns.soulkit.motion.Easing
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Spring
import com.soulreturns.soulkit.render.Orb
import com.soulreturns.soulkit.render.Progress
import com.soulreturns.soulkit.render.PulseDot
import com.soulreturns.soulkit.render.Shadows
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.Forced
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitOverlay
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.choiceChip
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.windowRail
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.span
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tooltip
import java.util.Locale

private val CODE = TypeStyle(10f, 400, 0f, false, 13f)
private const val CODE_COLOR = 0xFF8FA6C8.toInt()

/** A sample with its code line; its scope keeps live inputs from rebuilding the page around them. */
internal fun KitBuilder.specimen(code: String, align: Align = Align.START, block: KitBuilder.() -> Unit) {
    // A row too narrow for its specimens narrows them: the code lines wrap.
    scope(gap = 6, align = align) {
        block()
        text(code, CODE, CODE_COLOR, wrap = true)
    }.shrinks()
}

/** A titled group on a page. */
internal fun KitBuilder.section(title: String, block: KitBuilder.() -> Unit) {
    column(gap = 10) {
        caption(title)
        block()
    }.enter(Enter.RISE)
}

/**
 * A component's states row, held without a pointer: each of [states] is a name and a block adding the component in
 * that state (held with `force(…)`, `enabled(false)` or its value), shown side by side in columns of at most [perRow],
 * the name under each, then [code], the line that holds a state.
 */
internal fun KitBuilder.statesRow(code: String, vararg states: Pair<String, KitBuilder.() -> Unit>, perRow: Int = 6) {
    section("States") {
        grid(Track.repeat(minOf(states.size, perRow)), gap = 14) {
            for ((name, block) in states) {
                val cell = column(gap = 6, align = Align.START) {
                    block()
                    text(name, Tokens.Type.SMALL)
                }.shrinks()
                // A states row shows pictures: its specimens hold still (and input tests skip them).
                cell.children.firstOrNull()?.let(::holdStill)
            }
        }
        text(code, CODE, CODE_COLOR, wrap = true)
    }
}

/** Holds [n] and everything in it in its own state ([Forced] with nothing set where none is): it takes no input. */
private fun holdStill(n: Node) {
    if (n.forced == null) n.forced = Forced()
    for (c in n.children) holdStill(c)
}

private fun hex(c: Int): String =
    if ((c ushr 24) == 0xFF) String.format(Locale.ROOT, "#%06X", c and 0xFFFFFF) else String.format(Locale.ROOT, "#%06X @%.2f", c and 0xFFFFFF, (c ushr 24) / 255f)

private fun KitBuilder.swatches(items: List<Pair<String, Int>>) {
    grid(Track.repeat(4), gap = 10) {
        for ((name, c) in items) {
            row(gap = 10) {
                custom(44, 32, Redraw.ON_CHANGE) { d, n ->
                    d.panel(n.x, n.y, n.x + n.w, n.y + n.h, 8f, CHECKER, 0x1AFFFFFF)
                    d.panel(n.x, n.y, n.x + n.w, n.y + n.h, 8f, d.color(c), 0x14FFFFFF)
                }
                column {
                    text(name, Tokens.Type.LABEL, Tokens.Text.BODY)
                    text(hex(c), Tokens.Type.SMALL)
                }.grow()
            }
        }
    }
}

private const val CHECKER = 0xFF1B1D23.toInt()

private val EASINGS: List<Pair<String, Easing>> = listOf(
    "STANDARD (.2,.8,.2,1)" to Easings.STANDARD,
    "OUT_CUBIC" to Easings.OUT_CUBIC,
    "IN_OUT_CUBIC" to Easings.IN_OUT_CUBIC,
    "EASE" to Easings.EASE,
    "EASE_OUT" to Easings.EASE_OUT,
    "LINEAR" to Easings.LINEAR,
    "POP" to Easings.POP,
)

internal val CORE_PAGES: List<Page> = listOf(
    Page("colors", "Colors", "spark", "Foundations") { g ->
        val t = g.tree.theme
        section("Surfaces") {
            swatches(
                listOf(
                    "Window" to t.surfaceWindow, "Tile" to t.surfaceTile, "Tile hover" to t.surfaceTileHover, "Control" to t.surfaceControl,
                    "Control hover" to t.surfaceControlHover, "Row hover" to t.surfaceRowHover, "Field" to t.surfaceField, "Kbd" to t.surfaceKbd,
                    "Tooltip" to t.surfaceTooltip, "Popup" to t.surfacePopup, "Scrim" to t.surfaceScrim, "Switch off" to t.surfaceSwitchOff,
                ),
            )
        }
        section("Borders") {
            swatches(listOf("Window" to t.borderWindow, "Highlight" to t.borderWindowHighlight, "Tile" to t.borderTile, "Tile hover" to t.borderTileHover, "Control" to t.borderControl, "Tooltip" to t.borderTooltip))
        }
        section("Text") {
            swatches(
                listOf(
                    "Strong" to t.textStrong, "Primary" to t.textPrimary, "Body" to t.textBody, "Secondary" to t.textSecondary, "Heading" to t.textHeading,
                    "Dim" to t.textDim, "Faint" to t.textFaint, "On badge" to t.textOnBadge,
                ),
            )
        }
        section("Accent (the theme's knob: KitTheme.withAccent)") {
            swatches(listOf("Accent" to t.accent, "Light" to t.accentLight, "Label" to t.accentLabel, "Hover" to t.accentHover, "Dim" to t.accentDim))
        }
        section("Tints and states") {
            swatches(
                listOf(
                    "Blue" to t.tintBlue, "Green" to t.tintGreen, "Amber" to t.tintAmber, "Violet" to t.tintViolet, "Pink" to t.tintPink, "Cyan" to t.tintCyan,
                    "Ok" to t.stateOk, "Warn" to t.stateWarn, "Danger" to t.stateDanger,
                ),
            )
        }
    },
    Page("type", "Type", "book", "Foundations") { _ ->
        val levels = listOf(
            "DISPLAY" to Tokens.Type.DISPLAY, "PAGE_TITLE" to Tokens.Type.PAGE_TITLE, "HEADING" to Tokens.Type.HEADING, "TITLE" to Tokens.Type.TITLE,
            "TOOL_TITLE" to Tokens.Type.TOOL_TITLE, "LABEL" to Tokens.Type.LABEL, "BODY" to Tokens.Type.BODY, "DETAIL" to Tokens.Type.DETAIL,
            "SMALL" to Tokens.Type.SMALL, "CAPTION" to Tokens.Type.CAPTION,
        )
        section("Type scale (menu font, sizes in px of the mock)") {
            for ((name, s) in levels) {
                row(gap = 16) {
                    column {
                        text(name, Tokens.Type.LABEL, Tokens.Text.BODY)
                        text(String.format(Locale.ROOT, "%.1f px · %d · line %.1f", s.px, s.weight, s.lineHeight), Tokens.Type.SMALL)
                    }.fixedWidth(150)
                    text(if (s.px >= 30f) "2nd of 5" else "Good evening, SoulReturns", s).grow()
                }
            }
        }
    },
    Page("space", "Radii and spacing", "grid", "Foundations") { _ ->
        section("Radii") {
            row(gap = 14, align = Align.END) {
                for ((name, r) in listOf("WINDOW" to Tokens.Radius.WINDOW, "TILE" to Tokens.Radius.TILE, "ICON_BOX" to Tokens.Radius.ICON_BOX, "CONTROL" to Tokens.Radius.CONTROL, "ROW" to Tokens.Radius.ROW, "TOOLTIP" to Tokens.Radius.TOOLTIP, "KBD" to Tokens.Radius.KBD, "PILL" to Tokens.Radius.PILL)) {
                    specimen("${name.lowercase(Locale.ROOT)} ${if (r < 0) "pill" else Gallery.fmt(r)}", Align.CENTER) {
                        custom(64, 48, Redraw.ON_CHANGE) { d, n -> d.panel(n.x, n.y, n.x + n.w, n.y + n.h, r, d.theme.surfaceTileHover, d.theme.borderTileHover) }
                    }
                }
            }
        }
        section("Spacing scale") {
            for (s in Tokens.Space.ALL) {
                row(gap = 12) {
                    text("S$s", Tokens.Type.LABEL, Tokens.Text.BODY).fixedWidth(50)
                    custom(s * 8, 10, Redraw.ON_CHANGE) { d, n -> d.panel(n.x, n.y, n.x + n.w, n.y + n.h, 3f, d.color(d.theme.accent, 0.6f)) }
                    text("$s px", Tokens.Type.SMALL)
                }
            }
        }
    },
    Page("surfaces", "Surfaces", "layout", "Foundations") { _ ->
        section("Glass window, tile, lit border") {
            row(gap = 18, align = Align.START) {
                specimen("surface(SurfaceStyle.WINDOW) { … }") {
                    surface(SurfaceStyle.WINDOW) {
                        text("Glass window", Tokens.Type.TITLE)
                        text("Blurred world, hairline ring, top highlight, deep shadow", Tokens.Type.DETAIL, wrap = true)
                    }.pad(18).sized(240, 110)
                }
                specimen("tile(tint, icon, title) — hover it") {
                    tile(Tokens.Tint.BLUE, icon("sliders"), "Hover me", "The light follows the pointer", onClick = {}).sized(260, 110)
                }
                specimen("Surfaces.draw(…, light = 1f) — the lit border held") {
                    custom(240, 110, Redraw.EVERY_FRAME) { d, n ->
                        val lx = 40f + 160f * (0.5f + 0.5f * kotlin.math.sin(d.now / 900.0).toFloat())
                        d.surface(n.x, n.y, n.x + n.w, n.y + n.h, Tokens.Radius.TILE, d.theme.surfaceTileHover, d.theme.borderTileHover, tint = Tokens.Tint.PINK, light = 1f, lightX = lx, lightY = 0f)
                    }
                }
            }
        }
        section("Glow, icon box, pulse, progress") {
            row(gap = 28, align = Align.CENTER) {
                specimen("Orb.draw(g, cx, cy, 20f, accent, breath)", Align.CENTER) {
                    custom(60, 60, Redraw.EVERY_FRAME) { d, n -> Orb.draw(d.g, n.x + 30f, n.y + 30f, 28f, d.theme.accent, Motion.pingPong(4000, d.now)) }
                }
                specimen("icon box with glow (deck card)", Align.CENTER) {
                    custom(72, 72, Redraw.ON_CHANGE) { d, n ->
                        val c = Tokens.Tint.VIOLET
                        Shadows.box(d.g, n.x + 10, n.y + 10, n.x + 62, n.y + 62, 15f, 26f, d.color(c, 0.28f))
                        d.panel(n.x + 10, n.y + 10, n.x + 62, n.y + 62, 15f, d.color(c, 0.13f), d.color(c, 0.25f))
                        d.icon(icon("chat"), n.x + 23f, n.y + 23f, 26f, c)
                    }
                }
                specimen("PulseDot.draw(g, cx, cy, 3f, tint, phase)", Align.CENTER) {
                    custom(40, 40, Redraw.EVERY_FRAME) { d, n ->
                        PulseDot.draw(d.g, n.x + 20f, n.y + 20f, 3f, Tokens.Tint.GREEN, if (Motion.reduced) -1f else Motion.loop(Tokens.Motion.PULSE.toLong(), d.now))
                    }
                }
                specimen("Progress.bar(g, …, 0.62f, track, fill)", Align.START) {
                    custom(220, 24, Redraw.ON_CHANGE) { d, n ->
                        Progress.bar(d.g, n.x, n.y + 2, n.x + n.w, n.y + 22, 0.62f, d.color(Tokens.Tint.AMBER, 0.09f), d.color(Tokens.Tint.AMBER, 0.2f), 6f)
                    }
                }
                specimen("Shadows.circle(g, cx, cy, r, blur, color)", Align.CENTER) {
                    custom(80, 60, Redraw.ON_CHANGE) { d, n -> Shadows.circle(d.g, n.x + 40f, n.y + 30f, 12f, 24f, d.color(Tokens.Tint.CYAN, 0.6f)) }
                }
            }
        }
        section("Backdrop") {
            text("The screen's backdrop (behind this window): the world blurred once per frame, a radial dim and two slow lights in blue and violet. On the title screen the panorama shows through instead of the world.", Tokens.Type.BODY, wrap = true)
        }
    },
    Page("motion", "Motion", "run", "Foundations") { g ->
        val start = g.motionStart.value
        section("Easings (one cycle, replay to run again)") {
            row(gap = 10) {
                button("Replay", icon("spark"), ButtonVariant.ACCENT) { g.motionStart.value = Motion.now() }
                text("Duration ${Tokens.Motion.ENTER} ms, frame-rate independent; reduce motion makes every transition instant.", Tokens.Type.DETAIL)
            }
            grid(Track.repeat(4), gap = 12) {
                for ((name, e) in EASINGS) {
                    specimen(name) {
                        custom(170, 96, Redraw.EVERY_FRAME) { d, n -> curve(d, n.x, n.y, n.w, n.h, e, start) }
                    }
                }
                specimen("Spring(170, 26)") {
                    custom(170, 96, Redraw.EVERY_FRAME) { d, n -> springCurve(d, n.x, n.y, n.w, n.h, start) }
                }
            }
        }
        section("Staggered entrance (Enter.RISE, 40 ms apart)") {
            row(gap = 8) {
                for (i in 0 until 8) {
                    custom(56, 40, Redraw.EVERY_FRAME) { d, n ->
                        val t = ((d.now - start - 140 - i * Tokens.Motion.STAGGER) / Tokens.Motion.ENTER.toFloat()).coerceIn(0f, 1f)
                        val p = if (Motion.reduced) 1f else Easings.STANDARD.ease(t)
                        val dy = (14f * (1 - p)).toInt()
                        d.panel(n.x, n.y + dy, n.x + n.w, n.y + n.h + dy, 10f, d.color(d.theme.accent, 0.25f * p), d.color(d.theme.accent, 0.5f * p))
                    }
                }
            }
        }
        section("Counting number (CountUp, 700 ms after 300 ms)") {
            val count = CountUp(212).also { it.start(start) }
            custom(200, 40, Redraw.EVERY_FRAME) { d, n -> d.text(count.value(d.now).toString(), n.x.toFloat(), n.y.toFloat(), Tokens.Type.DISPLAY, d.theme.textStrong) }
        }
    },
    Page("icons", "Icons", "gem", "Foundations") { _ ->
        section("${KitIcons.all.size} icons · KitIcons[\"name\"]") {
            grid(Track.repeat(6), gap = 10) {
                for (ic in KitIcons.all) {
                    row(gap = 10) {
                        icon(ic, 20, Tokens.Text.BODY)
                        text(ic.name, Tokens.Type.SMALL, Tokens.Text.SECONDARY).grow()
                    }.fixedHeight(28)
                }
            }
        }
    },
    Page("text", "Text", "page", "Foundations") { _ ->
        section("Levels") {
            specimen("text(\"Good evening\", Tokens.Type.HEADING)") { text("Good evening", Tokens.Type.HEADING) }
            specimen("text(\"Contests\", Tokens.Type.TITLE)") { text("Contests", Tokens.Type.TITLE) }
            specimen("text(\"Nucleus profit · 50 runs\", Tokens.Type.DETAIL)") { text("Nucleus profit · 50 runs", Tokens.Type.DETAIL) }
            specimen("caption(\"Right now · Crystal Hollows\")") { caption("Right now · Crystal Hollows") }
        }
        section("Wrap and ellipsis") {
            row(gap = 24, align = Align.START) {
                specimen("text(long, wrap = true).fixedWidth(260)") {
                    text("Race your friends for the most loot value from Crystal Nucleus runs. Words wrap at spaces; a word longer than the line is cut.", wrap = true).fixedWidth(260)
                }
                specimen("text(long).fixedWidth(160) — one line, ellipsis") {
                    text("Crystal Hollows · Precursor Remnants", Tokens.Type.DETAIL).fixedWidth(160)
                }
                specimen("text(long, wrap = true, maxLines = 2).fixedWidth(200)") {
                    text("Features and tools work as usual. Friends, contests and messages wait for the connection.", wrap = true, maxLines = 2).fixedWidth(200)
                }
            }
        }
        section("Rich runs") {
            specimen("rich(listOf(Run(\"Ghost Vision\", bold = true), Run(\": see the invisible ghosts in The Mist\")))") {
                rich(listOf(Run("Ghost Vision", Tokens.Text.STRONG, bold = true), Run(": see the invisible ghosts in The Mist as a glowing model, "), Run("new", Tokens.Accent.LIGHT, bold = true), Run(" in 0.3.6.")), color = Tokens.Text.SECONDARY).fixedWidth(380)
            }
        }
    },
    Page("icon", "Icon", "target", "Foundations") { _ ->
        section("Sizes") {
            row(gap = 18, align = Align.END) {
                for (s in intArrayOf(12, 15, 18, 24, 32, 48)) specimen("icon(icon(\"trophy\"), $s)", Align.CENTER) { icon(icon("trophy"), s, Tokens.Text.STRONG) }
            }
        }
        section("Colors and stroke") {
            row(gap = 18) {
                specimen("color = tint", Align.CENTER) { icon(icon("users"), 24, Tokens.Tint.GREEN) }
                specimen("color = accent", Align.CENTER) { icon(icon("chat"), 24, Tokens.Accent.BASE) }
                specimen("stroke = 1.2f", Align.CENTER) { icon(icon("cape"), 24, Tokens.Text.BODY, 1.2f) }
                specimen("stroke = 2.4f", Align.CENTER) { icon(icon("cape"), 24, Tokens.Text.BODY, 2.4f) }
            }
        }
    },
    Page("button", "Button", "cursor", "Inputs") { g ->
        section("Variants") {
            row(gap = 18) {
                specimen("button(\"What's new\") { }") { button("What's new") {} }
                specimen("button(\"Update now\", variant = ACCENT)") { button("Update now", variant = ButtonVariant.ACCENT) {} }
                specimen("button(\"New contest\", icon(\"plus\"), ACCENT)") { button("New contest", icon("plus"), ButtonVariant.ACCENT) {} }
                specimen("button(\"Home\", icon(\"left\"), GHOST)") { button("Home", icon("left"), ButtonVariant.GHOST) {} }
                specimen("iconButton(icon(\"close\"), \"Close\", spin = true)") { iconButton(icon("close"), "Close", spin = true) {} }
            }
        }
        section("Live: click it, or Tab to it and press Enter or Space") {
            specimen("val presses = state(0)  …  button(\"Press me\") { presses.update { it + 1 } }") {
                row(gap = 14) {
                    button("Press me", variant = ButtonVariant.ACCENT) { g.presses.update { it + 1 } }
                    scope { text(if (g.presses.value == 1) "Pressed once" else "Pressed ${g.presses.value} times", Tokens.Type.BODY) }
                }
            }
        }
        statesRow(
            "button(…).force(hover = true) · force(press = true) · force(focus = true) · enabled(false)",
            "rest" to { button("What's new") {} },
            "hover" to { button("What's new") {}.force(hover = true) },
            "pressed" to { button("What's new") {}.force(hover = true, press = true) },
            "focused" to { button("What's new") {}.force(focus = true) },
            "disabled" to { button("What's new") {}.enabled(false) },
            "rest" to { button("Update now", variant = ButtonVariant.ACCENT) {} },
            "hover" to { button("Update now", variant = ButtonVariant.ACCENT) {}.force(hover = true) },
            "pressed" to { button("Update now", variant = ButtonVariant.ACCENT) {}.force(hover = true, press = true) },
            "focused" to { button("Update now", variant = ButtonVariant.ACCENT) {}.force(focus = true) },
            "disabled" to { button("Update now", variant = ButtonVariant.ACCENT) {}.enabled(false) },
            "icon, rest" to { iconButton(icon("close"), "Close", spin = true) {} },
            "icon, hover" to { iconButton(icon("close"), "Close", spin = true) {}.force(hover = true) },
            "icon, pressed" to { iconButton(icon("close"), "Close", spin = true) {}.force(hover = true, press = true) },
            "icon, focused" to { iconButton(icon("close"), "Close", spin = true) {}.force(focus = true) },
            "icon, disabled" to { iconButton(icon("download"), "Download") {}.enabled(false) },
            perRow = 5,
        )
        section("Keyboard") {
            text("Tab and Shift+Tab move focus, arrows move it to the nearest control in that direction, Enter or Space presses.", Tokens.Type.BODY, wrap = true)
        }
    },
    Page("toggle", "Toggle", "sliders", "Inputs") { g ->
        statesRow(
            "toggle(on, label) { … }.force(hover = true) · force(press = true) · force(focus = true) · enabled(false)",
            "off" to { toggle(false, "Off") {} },
            "off, hover" to { toggle(false, "Off") {}.force(hover = true) },
            "off, pressed" to { toggle(false, "Off") {}.force(hover = true, press = true) },
            "off, focused" to { toggle(false, "Off") {}.force(focus = true) },
            "off, disabled" to { toggle(false, "Off") {}.enabled(false) },
            "on" to { toggle(true, "On") {} },
            "on, hover" to { toggle(true, "On") {}.force(hover = true) },
            "on, pressed" to { toggle(true, "On") {}.force(hover = true, press = true) },
            "on, focused" to { toggle(true, "On") {}.force(focus = true) },
            "on, disabled" to { toggle(true, "On") {}.enabled(false) },
            perRow = 5,
        )
        section("Live: the value lives in a state, the knob slides by itself on the rebuild") {
            specimen("val run = state(true)  …  toggle(run.value, \"Nucleus run tracker\") { run.value = it }") {
                for ((i, name) in listOf("Nucleus run tracker", "Metal Detector solver", "Commissions HUD").withIndex()) {
                    row(gap = 10) {
                        text(name, Tokens.Type.BODY)
                        text(if (g.live[i].value) "On" else "Off", Tokens.Type.DETAIL)
                        toggle(g.live[i].value, name) { g.live[i].value = it }
                    }.fixedHeight(28)
                }
            }
        }
    },
    Page("tile", "Tile", "panel", "Structure") { _ ->
        statesRow(
            "tile(…).force(hover = true) · force(press = true) · force(focus = true)",
            "rest" to { tile(Tokens.Tint.BLUE, icon("keys"), "Keybinds", "7 commands", compact = true, onClick = {}) },
            "hover" to { tile(Tokens.Tint.BLUE, icon("keys"), "Keybinds", "7 commands", compact = true, onClick = {}).force(hover = true) },
            "pressed" to { tile(Tokens.Tint.BLUE, icon("keys"), "Keybinds", "7 commands", compact = true, onClick = {}).force(hover = true, press = true) },
            "focused" to { tile(Tokens.Tint.BLUE, icon("keys"), "Keybinds", "7 commands", compact = true, onClick = {}).force(focus = true) },
            perRow = 4,
        )
        section("Tile: header, chip, arrow on hover, lit border, lift, press") {
            grid(listOf(Track.fr(), Track.fr()), gap = 10) {
                specimen("tile(AMBER, icon(\"trophy\"), \"Contests\", \"Nucleus profit · 50 runs\", chip = { chip(\"LIVE\", AMBER, dot = true) })") {
                    tile(Tokens.Tint.AMBER, icon("trophy"), "Contests", "Nucleus profit · 50 runs", chip = { chip("LIVE", Tokens.Tint.AMBER, dot = true) }, onClick = {}).fixedHeight(112)
                }
                specimen("tile(GREEN, icon(\"users\"), \"Friends\", chip = { chip(\"1 REQUEST\", GREEN) }) { body }") {
                    tile(Tokens.Tint.GREEN, icon("users"), "Friends", "3 online", chip = { chip("1 REQUEST", Tokens.Tint.GREEN) }, onClick = {}) {
                        text("Kibo_, Lumiya · Tarnished in Dungeon Hub", Tokens.Type.SMALL).pad(0, 12, 0, 0)
                    }.fixedHeight(112)
                }
                specimen("tile(…, compact = true) — the tools grid") {
                    tile(Tokens.Tint.BLUE, icon("keys"), "Keybinds", "7 commands on keys", compact = true, onClick = {})
                }
                specimen("tile without an action: no hover, no lift") {
                    tile(Tokens.Tint.VIOLET, icon("chat"), "Messages", "Soul · encrypted")
                }
            }
        }
    },
    Page("chip", "Chip and badge", "tag", "Inputs") { _ ->
        statesRow(
            "choiceChip(\"Labels\", on) { on = it }",
            "off" to { choiceChip("Labels", false) {} },
            "hover" to { choiceChip("Labels", false) {}.force(hover = true) },
            "on" to { choiceChip("Labels", true) {} },
            "on, hover" to { choiceChip("Labels", true) {}.force(hover = true) },
            "focused" to { choiceChip("Labels", true) {}.force(focus = true) },
            "disabled" to { choiceChip("Labels", false) {}.enabled(false) },
        )
        section("Choice chip extras, prefixed field, window rail") {
            row(gap = 16) {
                specimen("choiceChip(\"Dwarven Mines\", true, icon(\"check\"))") { choiceChip("Dwarven Mines", true, icon("check")) {} }
                specimen("choiceChip(\"Garden\", false, note = \"Farming\")") { choiceChip("Garden", false, note = "Farming") {} }
                specimen("choiceChip(\"Hub\", false, icon(\"pin\")).also { it.marked = true }") { choiceChip("Hub", false, icon("pin")) {}.also { it.marked = true } }
            }
            row(gap = 16) {
                specimen("textField(\"storage\", \"command\").also { it.prefix = \"/\" }") {
                    textField("storage", "command") {}.also { it.prefix = "/" }.fixedWidth(220)
                }
                specimen("windowRail(220) { railItem(\"Default\", null, true, sub = \"everywhere else\") {} }") {
                    windowRail(220) {
                        railItem("Default", null, true, sub = "everywhere else") {}
                        railItem("Mining", null, sub = "Dwarven Mines") {}
                    }.fixedHeight(100)
                }
            }
        }
        section("Chips") {
            row(gap = 16) {
                specimen("chip(\"LIVE\", AMBER, dot = true)") { chip("LIVE", Tokens.Tint.AMBER, dot = true) }
                specimen("chip(\"1 REQUEST\", GREEN)") { chip("1 REQUEST", Tokens.Tint.GREEN) }
                specimen("chip(\"NEW\", textColor = accentLight)") { chip("NEW", Tokens.Tint.BLUE, textColor = Tokens.Accent.LIGHT) }
                specimen("chip(\"Connected\", GREEN, dot = true, PLAIN)") { chip("Connected", Tokens.State.OK, dot = true, style = ChipStyle.PLAIN) }
                specimen("chip(\"Offline\", AMBER, style = STATUS)") { chip("Offline · retrying in 12 s", Tokens.State.WARN, style = ChipStyle.STATUS) }
            }
        }
        section("Badges and dots") {
            row(gap = 16) {
                specimen("badge(2, VIOLET)") { badge(2, Tokens.Tint.VIOLET) }
                specimen("badge(3, GREEN, solid = false)") { badge(3, Tokens.Tint.GREEN, solid = false) }
                specimen("badge(128)") { badge(128) }
                specimen("dot(GREEN)") { dot(Tokens.Tint.GREEN) }
                specimen("dot(AMBER, pulse = false)") { dot(Tokens.Tint.AMBER, pulse = false) }
            }
        }
    },
    Page("tooltip", "Tooltip and overlays", "chat", "Feedback") { g ->
        section("Tooltip (.tooltip(text) on any node)") {
            row(gap = 14) {
                for ((name, ic) in listOf("Dungeons" to "skull", "Mining" to "pick", "Foraging" to "leaf", "Fishing" to "fish", "Combat" to "sword")) {
                    box(8f, 0x0BFFFFFF, hoverFill = 0x40_3B82F6) { icon(icon(ic), 15, Tokens.Text.SECONDARY) }.sized(28, 28).tooltip(name).also { it.padding = com.soulreturns.soulkit.ui.Insets.all(6) }
                }
            }
        }
        section("Overlays (drawn last, Esc closes the top one)") {
            row(gap = 14) {
                specimen("tree.open(KitOverlay(\"demo\", modal = true) { … })") {
                    button("Open a modal", variant = ButtonVariant.ACCENT) {
                        g.tree.open(KitOverlay("demo", modal = true) {
                            surface(SurfaceStyle.POPUP, gap = 10) {
                                text("A modal overlay", Tokens.Type.TITLE)
                                text("It takes all input and Tab focus until Esc or Close.", Tokens.Type.BODY, wrap = true)
                                row(gap = 8) {
                                    spacer()
                                    button("Close", variant = ButtonVariant.ACCENT) { g.tree.close("demo") }
                                }
                            }.pad(18).fixedWidth(320)
                        })
                    }
                }
            }
        }
    },
    Page("scroll", "Scroll", "list", "Structure") { _ ->
        section("scroll { … }.fixedHeight(220): wheel, drag the thumb, click the track") {
            scroll {
                column(gap = 4) {
                    for (i in 1..40) {
                        row(gap = 10) {
                            icon(icon(if (i % 3 == 0) "pick" else if (i % 3 == 1) "fish" else "sword"), 14)
                            text("Row $i", Tokens.Type.BODY)
                            spacer()
                            text("${i * 37} k", Tokens.Type.SMALL)
                        }.fixedHeight(26).pad(8, 0, 12, 0)
                    }
                }
            }.fixedHeight(220).fixedWidth(360)
        }
    },
    Page("examples", "Examples", "home", "Examples") { g -> examples(g) },
)

private fun curve(d: com.soulreturns.soulkit.ui.KitDraw, x: Int, y: Int, w: Int, h: Int, e: Easing, start: Long) {
    d.panel(x, y, x + w, y + h, 8f, 0x08FFFFFF, 0x10FFFFFF)
    val pad = 10
    val gw = w - pad * 2
    val gh = h - pad * 2 - 8
    for (i in 0..40) {
        val t = i / 40f
        val v = e.ease(t)
        val px = x + pad + (gw * t).toInt()
        val py = y + pad + 8 + (gh * (1f - v)).toInt()
        d.panel(px - 1, py - 1, px + 1, py + 1, 1f, 0x66FFFFFF)
    }
    val t = ((d.now - start) / Tokens.Motion.ENTER.toFloat()).coerceIn(0f, 1f)
    val p = if (Motion.reduced) 1f else e.ease(t)
    val dx = x + pad + (gw * t).toInt()
    val dy = y + pad + 8 + (gh * (1f - p)).toInt()
    d.panel(dx - 3, dy - 3, dx + 3, dy + 3, -1f, d.theme.accent)
    val bx = x + pad + (gw * p.coerceIn(0f, 1.3f)).toInt()
    d.panel(bx - 4, y + 4, bx + 4, y + 8, 2f, d.theme.accentLight)
}

/** The default spring's curve over 0..1000 ms, sampled once. */
private val SPRING_CURVE = FloatArray(41).also { a ->
    val s = Spring(0f)
    s.to(1f, 0L)
    for (i in a.indices) a[i] = s.value((i * 25).toLong())
}

private val liveSpring = Spring(0f)
private var liveStart = Long.MIN_VALUE

private fun springCurve(d: com.soulreturns.soulkit.ui.KitDraw, x: Int, y: Int, w: Int, h: Int, start: Long) {
    d.panel(x, y, x + w, y + h, 8f, 0x08FFFFFF, 0x10FFFFFF)
    val pad = 10
    val gw = w - pad * 2
    val gh = h - pad * 2 - 8
    for (i in SPRING_CURVE.indices) {
        val px = x + pad + gw * i / 40
        val py = y + pad + 8 + (gh * (1f - SPRING_CURVE[i])).toInt()
        d.panel(px - 1, py - 1, px + 1, py + 1, 1f, 0x66FFFFFF)
    }
    if (liveStart != start) {
        liveStart = start
        liveSpring.snap(0f)
        liveSpring.to(1f, start)
    }
    val v = liveSpring.value(d.now)
    val t = ((d.now - start) / 1000f).coerceIn(0f, 1f)
    val dx = x + pad + (gw * t).toInt()
    val dy = y + pad + 8 + (gh * (1f - v)).toInt()
    d.panel(dx - 3, dy - 3, dx + 3, dy + 3, -1f, d.theme.accent)
}
