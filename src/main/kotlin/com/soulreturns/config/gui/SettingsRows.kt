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
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitKeyCombo
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.KitText
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.colorButton
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flash
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.keyCapture
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.checkbox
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
}

/** The visible rows of [options], each a label with its description and its control. */
internal fun KitBuilder.optionRows(options: List<ConfigOption>, host: RowHost) {
    for (opt in options) if (opt.visible()) optionRow(opt, host)
}

/**
 * One option: label and description at the left, the control (and a reset button while changed) at the right; a
 * checkbox group lists its boxes below. A disabled option shows its control greyed out.
 */
internal fun KitBuilder.optionRow(opt: ConfigOption, host: RowHost) {
    val off = opt.disabled()
    flash(host.flashOf(opt), radius = Tokens.Radius.ROW) {
        column(gap = 2) {
            val toggle = opt as? ToggleOption
            listRow(
                opt.label, opt.description, wrap = true,
                trailing = {
                    row(gap = 6) {
                        if (opt in ConfigRegistry.hudTagged) chip("HUD", Tokens.Tint.VIOLET)
                        if (opt.isModified && !off && opt !is ActionOption) {
                            iconButton(icon("restart"), "Reset to default") {
                                opt.reset()
                                if (opt is SliderOption) host.pending.update { it - opt }
                            }.sized(24, 24)
                        }
                        control(opt, off, host)
                    }
                },
                onClick = if (toggle != null && !off) ({ toggle.toggle() }) else null,
            ).label(opt.label)
            if (opt is CheckboxGroupOption) {
                flow(gap = 6, rowGap = 4, align = com.soulreturns.soulkit.ui.Align.CENTER) {
                    for (item in opt.items) checkbox(item.get(), item.label) { item.set(it) }.enabled(!off)
                }.pad(10, 0, 10, 6)
            }
        }
    }
}

private fun KitBuilder.control(opt: ConfigOption, off: Boolean, host: RowHost) {
    if (opt is ToggleOption) {
        toggle(opt.get(), opt.label) { opt.set(it) }.enabled(!off)
    } else if (opt is TextOption) {
        textField(opt.get()) { opt.set(it) }.label(opt.label).fixedWidth(TEXT_W).enabled(!off)
    } else if (opt is SliderOption) {
        val value = host.pending.value[opt] ?: opt.get()
        slider(value, opt.min, opt.max, opt.step, opt.label, ticks = true, applyOnRelease = !opt.applyImmediately, format = { formatSlider(opt, it) }) { v ->
            if (opt.applyImmediately) opt.set(v)
            else if (abs(v - opt.get()) < 1e-9) host.pending.update { it - opt }
            else host.pending.update { it + (opt to v) }
        }.fixedWidth(SLIDER_W).enabled(!off)
    } else if (opt is CycleOption) {
        if (segmented(opt.labels)) {
            segmented(opt.labels, opt.get(), opt.label) { opt.set(it) }.enabled(!off)
        } else {
            dropdown(opt.display, opt.labels, opt.label) { s -> opt.labels.indexOf(s).takeIf { it >= 0 }?.let(opt.set) }.enabled(!off)
        }
    } else if (opt is ColorOption) {
        colorButton(opt.get(), alpha = opt.hasAlpha, note = CHROMA_NOTE) { opt.set(it) }.label(opt.label).enabled(!off)
    } else if (opt is ActionOption) {
        button(opt.buttonLabel) { host.action(opt) }.enabled(!off)
    } else if (opt is KeybindOption) {
        keyCapture(SoulKeys.toKit(opt.get()), opt.label) { SoulKeys.write(opt, it) }.enabled(!off)
    } else if (opt is SoundOption) {
        soundField(opt, off, host)
    }
}

/** The sound field: a play button for the stored sound, its name, and a click anywhere else opens the picker. */
private fun KitBuilder.soundField(opt: SoundOption, off: Boolean, host: RowHost) {
    val ref = opt.get()
    box(
        Tokens.Radius.CONTROL, Tokens.Surface.CONTROL, Tokens.Border.CONTROL,
        hoverFill = Tokens.Surface.CONTROL_HOVER, gap = 4,
    ) {
        if (ref != null) {
            iconButton(icon("play"), "Play") {
                if (SoulSounds.isPreviewing()) SoulSounds.stopPreview() else SoulSounds.preview(ref)
            }.sized(22, 22)
        }
        val name = if (ref == null) "None" else SoundNames.title(ref)
        val color = if (ref == null) Tokens.Text.FAINT else if (SoulSounds.canPlay(ref)) Tokens.Text.BODY else Tokens.State.DANGER
        text(name, Tokens.Type.LABEL, color).grow().shrinks()
        icon(icon("expand"), 12)
    }.sized(SOUND_W, 28).pad(if (ref == null) 9 else 3, 0, 8, 0).onClickIf(!off) { host.pickSound(opt) }
        .label("${opt.label}: ${if (ref == null) "None" else SoundNames.title(ref)}").tooltip("Pick a sound").enabled(!off)
}

private fun <T : com.soulreturns.soulkit.ui.Node> T.onClickIf(on: Boolean, action: () -> Unit): T = apply { if (on) onClick = action }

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
private const val TEXT_W = 170
private const val SLIDER_W = 150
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
