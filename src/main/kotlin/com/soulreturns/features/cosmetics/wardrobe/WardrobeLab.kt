package com.soulreturns.features.cosmetics.wardrobe

import com.soulreturns.features.cosmetics.Cosmetic
import com.soulreturns.features.cosmetics.cape.CapeLab
import com.soulreturns.features.cosmetics.cape.CapeSpec
import com.soulreturns.features.cosmetics.cape.ClothKey
import com.soulreturns.features.cosmetics.cape.ClothParams
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import java.util.Locale

/** Lab edits stay local to the player's own cape. Only the preview's motion ends with the wardrobe. */
internal class WardrobeLab(private val toasts: KitToasts) {
    val open = state(CapeLab.open)
    private val motion = state(CapeLab.motion)
    private val tuned = state(CapeLab.tuning != null)
    private val replacement = state(0)
    private var last = CapeLab.tuning

    fun sync() {
        if (open.peek() != CapeLab.open) open.value = CapeLab.open
        if (motion.peek() != CapeLab.motion) motion.value = CapeLab.motion
        if (last !== CapeLab.tuning) {
            last = CapeLab.tuning
            tuned.value = last != null
            replacement.update { it + 1 }
        }
    }

    fun show() {
        CapeLab.open = true
        sync()
    }

    fun close() {
        CapeLab.open = false
        CapeLab.start(CapeLab.Motion.IDLE)
        sync()
    }

    fun tuningNotice(builder: KitBuilder) {
        if (tuned.value) builder.row(gap = 8) {
            chip("Local cape tuning active", Tokens.Tint.VIOLET)
            link("Reset") {
                CapeLab.reset()
                sync()
            }
        }
    }

    fun motionPicker(builder: KitBuilder) = with(builder) {
        val current = motion.value
        grid(Track.repeat(3), gap = 4) {
            for (move in CapeLab.Motion.entries) {
                button(move.label, variant = if (current == move) ButtonVariant.ACCENT else ButtonVariant.DEFAULT) {
                    CapeLab.start(move)
                    motion.value = move
                }.key(move).label("Preview ${move.label}")
            }
        }
    }

    fun controls(builder: KitBuilder, cape: Cosmetic?) = with(builder) {
        val base = cape?.let { CapeSpec.parse(it.params)?.cloth } ?: ClothParams()
        row(gap = 6) {
            text("Cape lab", Tokens.Type.TITLE).grow()
            button("Copy params") {
                val text = CapeLab.copyText(CapeLab.tuning ?: base)
                KitClipboard.write(text)
                toasts.push("Copied cape parameters", text, durationMs = 4000)
            }
            button("Paste params") {
                val parsed = CapeLab.parse(KitClipboard.read())
                if (parsed == null) {
                    toasts.push("The clipboard holds no cloth params", tint = Tokens.State.WARN, durationMs = 4000)
                } else {
                    CapeLab.tuning = parsed
                    sync()
                    toasts.push("Pasted cape parameters", CapeLab.copyText(parsed), durationMs = 4000)
                }
            }
            iconButton(icon("close"), "Close cape lab", onClick = ::close)
        }
        val subject = if (cape == null) "No cape in the preview: pick one or equip one." else "${cape.name} · Your cape on this client only."
        text("$subject Double-click a slider or press Backspace to restore its catalog value.",
            Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
        scroll {
            scope(gap = 4) {
                // Paste, reset and world changes replace the whole cloth. Dragging only updates the bound slider.
                replacement.value
                val params = CapeLab.tuning ?: base
                for (key in ClothKey.entries) {
                    val original = base[key].toDouble()
                    row(gap = 8) {
                        text(key.label, Tokens.Type.BODY).fixedWidth(88)
                        slider(state(params[key].toDouble()), key.min.toDouble(), key.max.toDouble(), step = 0.01,
                            label = key.label, format = { String.format(Locale.ROOT, "%.2f", it) }) { value ->
                            val changed = (CapeLab.tuning ?: base).with(key, value.toFloat())
                            CapeLab.tuning = changed
                            last = changed
                            if (!tuned.peek()) tuned.value = true
                        }.grow().key(key.json).also { it.resetValue = original }.tooltip {
                            title("${key.label} (${key.json})")
                            line(key.hint)
                            line("Range ${key.min}–${key.max} · Catalog ${base[key]}")
                            line("Double-click or press Backspace to restore")
                        }
                    }.key(key.json)
                }
            }.pad(4, 4, 12, 4)
        }.grow().key("cloth")
    }
}
