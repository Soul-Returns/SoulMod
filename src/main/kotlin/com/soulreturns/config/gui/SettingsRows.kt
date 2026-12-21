package com.soulreturns.config.gui

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.config.gui.model.ActionOption
import com.soulreturns.config.gui.model.CheckboxGroupOption
import com.soulreturns.config.gui.model.ColorOption
import com.soulreturns.config.gui.model.ConfigOption
import com.soulreturns.config.gui.model.CycleOption
import com.soulreturns.config.gui.model.KeybindOption
import com.soulreturns.config.gui.model.SliderOption
import com.soulreturns.config.gui.model.SoundOption
import com.soulreturns.config.gui.model.TextOption
import com.soulreturns.config.gui.model.ToggleOption
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitKeyCombo
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.KitText
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.colorButton
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.flash
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.keyCapture
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.sound.SoulSounds
import com.soulreturns.sound.SoundNames
import com.soulreturns.util.KeyCombo
import com.soulreturns.util.WindowSystem
import net.minecraft.client.Minecraft
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What an option row needs from the screen it is on. */
internal interface RowHost {
    /** Values of sliders that apply with the Apply button ([SliderOption.applyImmediately] false), not yet applied. */
    val pending: KitState<Map<SliderOption, Double>>

    /** Runs an action button (its id or its URL). */
    fun action(opt: ActionOption)

    /** Opens the sound picker for [opt]. */
    fun pickSound(opt: SoundOption)

    /** The flash token of [target] (an option), or null when it is not the one pointed at. */
    fun flashOf(target: Any): Any?

    fun focusOption(opt: ConfigOption)
}

/** The visible rows of [options], with controls below their text unless a short switch or action fits beside it. */
internal fun KitBuilder.optionRows(options: List<ConfigOption>, host: RowHost, framed: Boolean = true) {
    for (opt in options) if (opt.visible()) {
        flash(host.flashOf(opt), radius = Tokens.Radius.ROW) {
            if (framed) {
                surface(SurfaceStyle.TILE) { optionRow(opt, host) }.pad(3, 0, 3, 0)
            } else {
                column { optionRow(opt, host) }
            }
        }.key(opt)
    }
}

private fun KitBuilder.optionRow(opt: ConfigOption, host: RowHost) {
    val off = opt.disabled()
    val pendingValue = if (opt is SliderOption && !opt.applyImmediately) host.pending.value[opt] else null
    val changed = if (opt is SliderOption && pendingValue != null) pendingValue != opt.default else opt.isModified
    val inline = opt is ToggleOption || opt is ActionOption
    val hud = opt in ConfigRegistry.hudTagged

    listRow(
        opt.label, opt.description, wrap = true,
        trailing = if (inline || hud) {
            {
                row(gap = 6) {
                    if (hud) chip("HUD", Tokens.Tint.VIOLET)
                    if (inline) {
                        if (changed && !off) resetControl(opt, host)
                        control(opt, null, off, host).key(opt).enabled(!off)
                    }
                }
            }
        } else null,
    )

    if (!inline) {
        row(gap = 6) {
            control(opt, pendingValue, off, host).key(opt).enabled(!off)
            if (changed && !off) resetControl(opt, host)
            else if (opt is SliderOption || opt is TextOption) gap(w = 24)
        }.pad(8, 0, 8, 6)
    }
}

private fun KitBuilder.resetControl(opt: ConfigOption, host: RowHost) {
    iconButton(icon("restart"), "Reset ${opt.label} to default") {
        if (opt is SliderOption && !opt.applyImmediately) host.preview(opt, opt.default) else opt.reset()
        host.focusOption(opt)
    }.sized(24, 24)
}

private fun RowHost.preview(opt: SliderOption, value: Double) {
    val unchanged = abs(value - opt.get()) < 1e-6
    pending.update { if (unchanged) it - opt else it + (opt to value) }
}

private fun KitBuilder.control(opt: ConfigOption, pendingValue: Double?, off: Boolean, host: RowHost): Node =
    when (opt) {
        is ToggleOption -> toggle(opt.get(), opt.label, opt.set)
        is TextOption -> textField(opt.get(), onChange = opt.set).label(opt.label).grow().shrinks()
        is SliderOption -> {
            val value = pendingValue ?: opt.get()
            slider(value, opt.min, opt.max, opt.step, opt.label, ticks = true, applyOnRelease = !opt.applyImmediately, format = { formatSlider(opt, it) }) { v ->
                if (opt.applyImmediately) opt.set(v) else host.preview(opt, v)
            }.grow().shrinks()
        }
        is CycleOption -> {
            if (segmented(opt.labels)) {
                segmented(opt.labels, opt.get(), opt.label, opt.set)
            } else {
                dropdown(opt.display, opt.labels, opt.label) { s -> opt.labels.indexOf(s).takeIf { it >= 0 }?.let(opt.set) }
            }
        }
        is ColorOption -> colorButton(opt.get(), alpha = opt.hasAlpha, note = CHROMA_NOTE, onChange = opt.set).label(opt.label)
        is ActionOption -> button(opt.buttonLabel) { host.action(opt) }.label("${opt.label}: ${opt.buttonLabel}")
        is KeybindOption -> keyCapture(SoulKeys.toKit(opt.get()), opt.label) { SoulKeys.write(opt, it) }
        is SoundOption -> soundField(opt, off, host)
        is CheckboxGroupOption -> flow(gap = 6, rowGap = 4, align = Align.CENTER) {
            for ((i, item) in opt.items.withIndex()) {
                checkbox(item.get(), item.label, item.set).key(if (i == 0) opt else item).enabled(!off)
            }
        }.grow().shrinks()
    }

/** The sound field: a play button for the stored sound, its name, and a click anywhere else opens the picker. */
private fun KitBuilder.soundField(opt: SoundOption, off: Boolean, host: RowHost): Node {
    val ref = opt.get()
    val name = if (ref == null) "None" else SoundNames.title(ref)
    return box(
        Tokens.Radius.CONTROL, Tokens.Surface.CONTROL, Tokens.Border.CONTROL,
        hoverFill = Tokens.Surface.CONTROL_HOVER, gap = 4,
    ) {
        if (ref != null) {
            iconButton(icon("play"), "Play") {
                if (SoulSounds.isPreviewing()) SoulSounds.stopPreview() else SoulSounds.preview(ref)
            }.sized(22, 22).enabled(!off)
        }
        val color = if (ref == null) Tokens.Text.FAINT else if (SoulSounds.canPlay(ref)) Tokens.Text.BODY else Tokens.State.DANGER
        text(name, Tokens.Type.LABEL, color).grow().shrinks()
        icon(icon("expand"), 12)
    }.sized(SOUND_W, 28).pad(if (ref == null) 9 else 3, 0, 8, 0).onClick { host.pickSound(opt) }
        .label("${opt.label}: $name").tooltip("Pick a sound")
}

/**
 * Short choices (2-3 labels that fit 170 px) show as segmented buttons, longer lists as a dropdown (the old menu's
 * rule, `ConfigScreenBase.segmentedW`).
 */
private fun segmented(labels: List<String>): Boolean {
    if (labels.size !in 2..3) return false
    val w = labels.sumOf { KitText.width(it, Tokens.Type.LABEL).toDouble() + SEG_PAD * 2 } + (labels.size - 1) * 2
    return w <= SEG_MAX_W
}

/** Integer-stepped sliders read as whole numbers; others keep one decimal, two when off the tenth grid (Auto's 1.25). */
internal fun formatSlider(opt: SliderOption, value: Double): String =
    if (opt.step >= 1.0) value.roundToInt().toString()
    else if (abs(value * 10 - (value * 10).roundToInt()) > 1e-3) String.format(Locale.ROOT, "%.2f", value)
    else String.format(Locale.ROOT, "%.1f", value)

/** Under a color picker's Chroma toggle: chroma has no per-color settings. */
internal const val CHROMA_NOTE = "Speed and motion: Settings › Interface › Chroma"

private const val SEG_MAX_W = 170
private const val SOUND_W = 150
private const val SEG_PAD = 10

/**
 * Soul's stored key combos ([KeyCombo]: `InputConstants` names, left and right modifiers distinct) as SoulKit's
 * [KitKeyCombo] (modifier bits without a side) and back. Written combos take the side of a modifier that is still held
 * (Right Ctrl), else the left one; a capture equal to the stored combo keeps the stored string.
 */
internal object SoulKeys {
    // Per modifier: the SoulKit bit, then the left and right key codes.
    private val MODS = intArrayOf(
        Keys.SHIFT, InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT,
        Keys.CTRL, InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL,
        Keys.ALT, InputConstants.KEY_LALT, InputConstants.KEY_RALT,
        Keys.SUPER, InputConstants.KEY_LSUPER, InputConstants.KEY_RSUPER,
    )

    fun toKit(stored: String): KitKeyCombo? {
        val c = KeyCombo.parse(stored) ?: return null
        var mods = 0
        for (m in c.modifiers) {
            var i = 0
            while (i < MODS.size) {
                if (m.value == MODS[i + 1] || m.value == MODS[i + 2]) mods = mods or MODS[i]
                i += 3
            }
        }
        return if (c.key.type == InputConstants.Type.MOUSE) KitKeyCombo.mouse(KitInput.button(c.key.value), mods) else KitKeyCombo.of(KitInput.key(c.key.value), mods)
    }

    fun write(opt: KeybindOption, v: KitKeyCombo?) {
        if (v == null) {
            opt.set("")
            return
        }
        if (v == toKit(opt.get())) return
        val key = if (v.isMouse) InputConstants.Type.MOUSE.getOrCreate(KitInput.minecraftButton(v.mouseButton)) else InputConstants.Type.KEYSYM.getOrCreate(KitInput.minecraftKey(v.key))
        val window = Minecraft.getInstance().window
        val mods = HashSet<InputConstants.Key>()
        var i = 0
        while (i < MODS.size) {
            if (v.modifiers and MODS[i] != 0) {
                val code = if (WindowSystem.isKeyDown(window, MODS[i + 2])) MODS[i + 2] else MODS[i + 1]
                mods += InputConstants.Type.KEYSYM.getOrCreate(code)
            }
            i += 3
        }
        opt.set(KeyCombo(key, mods - key).serialize())
    }
}
