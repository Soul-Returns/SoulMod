package com.soulreturns.features.keybinds

import com.soulreturns.config.CommandBinding
import com.soulreturns.config.PresetBinding
import com.soulreturns.config.cfg
import com.soulreturns.features.keybinds.KeybindImport.Change
import com.soulreturns.features.keybinds.KeybindImport.Line
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitClipboard
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.virtualList
import com.soulreturns.util.KeyCombo

internal class KeybindShareView(
    private val tree: KitTree,
    private val onBack: () -> Unit,
    private val onApply: (share: CommandKeybindShare, replace: Boolean, message: String) -> Unit,
) {
    private val mine: Result<String> = try {
        Result.success(CommandBindingShareCode.encode(cfg.commandBindings, cfg.commandKeybinds.presets))
    } catch (error: IllegalArgumentException) {
        Result.failure(error)
    }
    private val code = state(KitClipboard.read().trim().takeIf {
        (it.startsWith("SK1:") || it.startsWith("SK2:")) && it != mine.getOrNull()
    }.orEmpty())
    private val copied = state(false)
    private val theme get() = tree.theme

    fun render(ui: KitBuilder, width: Int, height: Int) {
        val w = minOf(740, width)
        val padding = 16
        val inner = w - padding * 2
        ui.surface(SurfaceStyle.WINDOW, gap = 8) {
            row(gap = 7) {
                iconButton(icon("left"), "Back to bindings", onClick = onBack).sized(28, 28).key("share-back")
                text("Share bindings", Tokens.Type.TITLE).grow()
                scope {
                    val done = copied.value
                    button(if (done) "Copied" else "Copy mine", icon(if (done) "check" else "copy")) {
                        KitClipboard.write(mine.getOrThrow())
                        copied.value = true
                    }.enabled(mine.isSuccess).key("copy-mine")
                }
            }
            mine.exceptionOrNull()?.let { text(it.message ?: "Could not make a share code.", Tokens.Type.DETAIL, theme.stateDanger, wrap = true) }
            row(gap = 6) {
                scope {
                    // The single-line editor measures every prefix. Keep large payloads intact without quadratic layout.
                    val large = code.select { it.length > 2048 }
                    textField(code, "Paste an SK1 or SK2 code", icon("download")).label("Share code").key("share-code").also {
                        it.autoFocus = true
                        it.masked = large
                        it.revealable = false
                    }
                }.grow()
                button("Paste") { code.value = KitClipboard.read().trim() }.key("paste-code")
            }
            scope(gap = 8) { comparison(inner) }.grow()
        }.pad(padding).sized(w, minOf(520, height)).key("share-view")
    }

    private fun KitBuilder.comparison(width: Int) {
        val raw = code.value
        val share = if (raw.isBlank()) null else try {
            CommandBindingShareCode.decode(raw)
        } catch (_: IllegalArgumentException) {
            null
        }
        val preview = share?.let(::Preview)
        if (preview == null) {
            val invalid = raw.isNotBlank()
            virtualList(0, empty = {
                column(gap = 8, align = Align.CENTER) {
                    icon(icon(if (invalid) "warn" else "download"), 24, if (invalid) theme.stateWarn else theme.accentLight)
                    text(if (invalid) "That code could not be read." else "Paste a share code to compare.", Tokens.Type.LABEL, wrap = true)
                    text("Your bindings haven't changed.", color = theme.textSecondary, wrap = true)
                    button("Load example") { code.value = example() }.key("load-example")
                }
            }) { }.grow()
        } else {
            virtualList(preview.lines.size + 1, estimate = 32, gap = 2) { index ->
                if (index == 0) summary(preview) else difference(preview, index - 1, width - 8)
            }.pad(2, 2, 6, 4).grow().key("comparison:${raw.hashCode()}")
        }
        separator()
        val add = preview?.added ?: 0
        row(gap = 6) {
            text(
                if (add > 0) "Add only new bindings. Keep all your existing keys." else "No new bindings to add.",
                Tokens.Type.DETAIL, theme.textSecondary, wrap = true, maxLines = 2,
            ).grow().breakAnywhere = true
            flow(gap = 6) {
                button("${preview?.action ?: "Replace all"}…") {
                    if (preview != null && code.peek() == raw) confirm(preview, width)
                }.enabled(preview != null && preview.changed + preview.removed > 0).key("replace")
                button(if (add > 0) "Add to mine ($add)" else "Add to mine", variant = ButtonVariant.ACCENT) {
                    if (preview != null && code.peek() == raw) onApply(preview.share, false, "Added ${bindings(add)}")
                }.enabled(add > 0).key("add-mine")
            }.limits(maxW = (width - 106).coerceAtLeast(140))
        }
    }

    private class Preview(val share: CommandKeybindShare) {
        private val diff = KeybindImport.diff(cfg.commandBindings, cfg.commandKeybinds.presets, share)
        val lines = diff.lines.sortedBy { it.change }
        val added = lines.count { it.change == Change.ADD }
        val changed = lines.count { it.change == Change.CHANGE }
        val removed = lines.size - added - changed
        val unchanged = diff.unchanged
        val empty = KeybindImport.isEmpty(share)
        val legacy = share.presets == null
        val action = if (empty) "Clear all" else "Replace all"
        val keep = if (legacy) "Menu, screen and feature keys stay as they are." else "Soul feature keys stay as they are."
    }

    private fun KitBuilder.summary(p: Preview) {
        column(gap = 8) {
            row(gap = 7) {
                chip(
                    if (p.empty) "Empty code" else if (p.legacy) "SK1 · Commands only" else "SK2",
                    if (p.empty || p.legacy) theme.stateWarn else theme.accentLight, style = ChipStyle.STATUS,
                )
                val scope = if (p.legacy) "custom commands" else "menu, screen and command bindings"
                val counts = "${p.added} new · ${p.changed} changed · ${p.removed} removed · ${p.unchanged} unchanged"
                text(if (p.empty) "No $scope in this code." else counts, Tokens.Type.LABEL, wrap = true).grow().breakAnywhere = true
            }
            val older = if (p.legacy) "This older code only affects custom commands. " else ""
            text("$older${p.keep} Importing never runs commands.", Tokens.Type.DETAIL, theme.textSecondary, wrap = true)
            if (p.lines.isEmpty()) text("These bindings already match yours.", Tokens.Type.LABEL, wrap = true)
        }.pad(0, 0, 0, 6)
    }

    private fun KitBuilder.difference(p: Preview, index: Int, width: Int) {
        val line = p.lines[index]
        val color = when (line.change) {
            Change.ADD -> theme.stateOk
            Change.CHANGE -> theme.stateWarn
            Change.REMOVE -> theme.stateDanger
        }
        if (index == p.added) {
            separator().pad(0, 6, 0, 0)
            text("Only if you choose ${p.action}", Tokens.Type.LABEL, wrap = true).pad(0, 8, 0, 8)
        }
        if (p.lines.getOrNull(index - 1)?.change != line.change) {
            val heading = when (line.change) {
                Change.ADD -> "Add · ${p.added}"
                Change.CHANGE -> "Change · ${p.changed}"
                Change.REMOVE -> "Remove · ${p.removed}"
            }
            caption(heading, color).pad(6, 6, 6, 4)
        }
        val preset = line.presetId?.let(CommandPresets::byId)
        val name = preset?.name ?: "/${line.command}"
        val keySpace = (width - 16 - 14 - 16 - 98).coerceAtLeast(80)
        box(7f, (color and 0xFFFFFF) or 0x0F000000, gap = 8) {
            icon(icon(if (preset == null) "chat" else if (preset.screen != null) "layout" else "chest"), 14, color)
            text(name, Tokens.Type.LABEL, wrap = name.length <= 256).grow().breakAnywhere = true
            flow(gap = 4) {
                if (line.change == Change.CHANGE) {
                    keys(line.oldKey, line.oldEnabled, keySpace)
                    icon(icon("right"), 12)
                }
                keys(line.key, line.enabled, keySpace)
            }.limits(maxW = keySpace)
        }.pad(8, 6, 8, 6)
    }

    private fun KitBuilder.keys(key: String, enabled: Boolean, width: Int) {
        val parts = KeyCombo.cached(key)?.shortParts()
        if (parts == null) {
            text(if (key.isBlank()) "Unbound" else "Invalid key", Tokens.Type.DETAIL, theme.textSecondary)
        } else {
            for ((i, part) in parts.withIndex()) {
                if (i > 0) text("+", Tokens.Type.SMALL)
                if (tree.metrics.textWidth(part, Tokens.Type.LABEL) + 10 <= width) kbd(part)
                else text(part, Tokens.Type.DETAIL, theme.textSecondary, wrap = true).breakAnywhere = true
            }
        }
        if (!enabled) chip("Off", theme.textSecondary)
    }

    private fun confirm(p: Preview, width: Int) {
        val target = if (p.legacy) "custom commands" else "bindings"
        val detail = if (p.empty) "This code is empty. You'll remove ${bindings(p.removed)}."
        else "You'll add ${p.added}, change ${p.changed} and remove ${p.removed}."
        tree.dialog(
            "${p.action} $target?", "$detail ${p.keep}", icon("warn"), theme.stateDanger, minOf(390, width),
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL),
                DialogAction(p.action, DialogRole.DANGER) {
                    onApply(p.share, true, if (p.empty) "Cleared $target" else "Replaced $target")
                    true
                },
            ),
        )
    }

    private fun bindings(count: Int) = "$count binding${if (count == 1) "" else "s"}"

    private fun example(): String {
        fun alt(key: String) = "key.keyboard.left.alt+key.keyboard.$key"
        return CommandBindingShareCode.encode(
            listOf(CommandBinding("warp dungeon_hub", alt("d")), CommandBinding("warp hub", alt("h"))),
            mapOf("storage" to PresetBinding(alt("s")), "pets" to PresetBinding(alt("p")),
                "soul_gui" to PresetBinding("key.keyboard.left.control+key.keyboard.g")),
        )
    }
}
