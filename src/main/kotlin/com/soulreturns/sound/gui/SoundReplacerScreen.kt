package com.soulreturns.sound.gui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Button
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.DropdownOption
import com.soulreturns.soulkit.ui.Enter
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.banner
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.enter
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.flash
import com.soulreturns.soulkit.ui.flow
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.openMenu
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.virtualList
import com.soulreturns.sound.RecentSound
import com.soulreturns.sound.RecentSounds
import com.soulreturns.sound.ReplaceRule
import com.soulreturns.sound.SoundLibrary
import com.soulreturns.sound.SoundNames
import com.soulreturns.sound.SoundRef
import com.soulreturns.sound.SoundReplacer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundSource

class SoundReplacerScreen(
    private val parent: Screen?,
) : KitScreen(Component.literal("Sound replacer")) {
    companion object {
        fun open(parent: Screen? = null) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(SoundReplacerScreen(parent)) }
        }
    }

    override val minLayoutWidth = 974
    override val minLayoutHeight = 430
    private val preview = SoundPreview()
    private val active = state(SoundReplacer.enabled)
    private val rules = state(SoundReplacer.rules())
    private val libraryVersion = state(SoundLibrary.version)
    private val editing = state<Editor?>(null)
    private val categories = listOf(DropdownOption("", "Any category")) + SoundSource.entries.map {
        val name = it.getName()
        DropdownOption(name, SoundNames.groupTitle(name))
    }
    private var heardPane: Node? = null
    private var heardVersion = RecentSounds.version
    private val heard = state(RecentSounds.snapshot())
    private val paused = state(false)

    private class Editor(val index: Int)

    init {
        SoundNames.clearCache()
    }

    override fun KitBuilder.build() {
        center {
            surface(SurfaceStyle.WINDOW, gap = 14) {
                row(gap = 10) {
                    icon(icon("sound"), 22, Tokens.Accent.LIGHT)
                    text("Sound replacer", Tokens.Type.PAGE_TITLE)
                    spacer()
                    scope { text(if (active.value) "Replacer on" else "Replacer off", Tokens.Type.LABEL) }
                    toggle(active, "Sound replacer") { SoundReplacer.enabled = it }
                }
                row(gap = 14, align = Align.STRETCH) {
                    column(gap = 8) {
                        row(gap = 6) {
                            caption("Rules")
                            scope { text(rules.select { it.size }.toString(), Tokens.Type.DETAIL, Tokens.Text.SECONDARY) }
                            spacer()
                            button("Add rule", icon("plus"), ButtonVariant.ACCENT, ::pickMatch)
                        }
                        scope(gap = 8) { ruleList() }.grow()
                    }.grow()
                    heardPane = surface(SurfaceStyle.TILE, gap = 8) {
                        heardHeader()
                        separator()
                        scope { heardList() }.grow()
                    }.fixedWidth(387).pad(10)
                }.grow()
                separator()
                row(gap = 8) {
                    button("Sound library", icon("music"), ButtonVariant.GHOST) {
                        if (parent is SoundLibraryScreen) onClose()
                        else minecraft.setScreenAndShow(SoundLibraryScreen(this@SoundReplacerScreen))
                    }
                    spacer()
                    button("Done", onClick = ::onClose)
                }
            }.pad(16).sized(minOf(tree.width - 24, 1080), minOf(tree.height - 24, 660)).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.ruleList() {
        val current = rules.value
        if (current.isEmpty()) {
            emptyState(icon("sliders"), "No rules yet", "Use + beside a sound you just heard to mute it or play another sound in its place.").grow()
            return
        }
        if (!active.value) {
            banner("The replacer is off", "Your rules are saved but won’t affect sounds.", icon("mute"), Tokens.State.WARN) {
                button("Turn on") { SoundReplacer.enabled = true }
            }
        }
        val edit = editing.value
        libraryVersion.value
        scroll {
            column(gap = 7) {
                for ((index, rule) in current.withIndex()) {
                    val open = edit?.index == index
                    flash(if (open) edit else null) {
                        surface(SurfaceStyle.TILE) {
                            ruleHeader(index, rule, open)
                            if (open) editor(index, rule)
                        }.pad(4)
                    }.key("$index:${rule.match}")
                }
            }.pad(4, 4, 10, 4)
        }.grow()
    }

    private fun KitBuilder.ruleHeader(index: Int, rule: ReplaceRule, open: Boolean) {
        val title = ruleTitle(rule)
        val category = rule.sourceFilter?.let { " · ${SoundNames.groupTitle(it)} only" }.orEmpty()
        val replacement = rule.replacement?.takeIf { rule.action == ReplaceRule.REPLACE }
        val result = replacement?.let(SoundNames::title) ?: "Muted"
        box(Tokens.Radius.CONTROL, 0, hoverFill = Tokens.Surface.ROW_HOVER, gap = 9) {
            toggle(rule.enabled, "Rule for $title") { update(index, rule, rule.copy(enabled = it)) }
            column(gap = 2) {
                text(title, color = if (rule.enabled) Tokens.Text.PRIMARY else Tokens.Text.FAINT)
                text(rule.match + category, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
            }.grow()
            icon(icon("right"), 14)
            if (replacement == null) {
                chip("Muted", Tokens.State.DANGER, style = ChipStyle.STATUS)
            } else {
                preview.button(this, replacement, result)
                val detail = SoundNames.idLine(replacement)
                val tuning = "${volumeText(replacement.volume)} · ${pitchText(replacement.pitch)}"
                column(gap = 2) {
                    text(result, color = if (rule.enabled) Tokens.Text.PRIMARY else Tokens.Text.FAINT)
                    text(if (replacement.volume == 1f && replacement.pitch == 1f) detail else tuning, Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                }.grow().tooltip("$result\n$detail\n$tuning")
            }
            icon(icon(if (open) "collapse" else "expand"), 14, Tokens.Text.SECONDARY)
            iconButton(icon("trash"), "Delete rule for $title") { delete(index, rule) }
        }.pad(8, 3, 0, 3).label("$title to $result, ${if (open) "collapse" else "edit"} rule")
            .tooltip("$title\n${rule.match}$category\n→ $result")
            .onClick { editing.value = if (open) null else Editor(index) }
    }

    private fun KitBuilder.editor(index: Int, rule: ReplaceRule) {
        val mute = rule.action == ReplaceRule.MUTE
        flow(gap = 16, rowGap = 8) {
            row(gap = 5) {
                button("Mute", icon("mute"), if (mute) ButtonVariant.ACCENT else ButtonVariant.DEFAULT) {
                    update(index, rule, rule.copy(action = ReplaceRule.MUTE))
                }
                button("Replace…", variant = if (mute) ButtonVariant.DEFAULT else ButtonVariant.ACCENT) {
                    chooseReplacement(rule.match, index, rule)
                }
            }
            row(gap = 8) {
                text("In", color = Tokens.Text.SECONDARY)
                dropdown(rule.sourceFilter.orEmpty().lowercase(), categories, "Sound category") { filter ->
                    update(index, rule, rule.copy(sourceFilter = filter.ifBlank { null }))
                }.fixedWidth(158)
            }
        }.pad(8, 6, 8, 8)
    }

    private fun KitBuilder.heardHeader() {
        row(gap = 6) {
            text("Heard just now", Tokens.Type.TITLE)
            scope { text(heard.select { it.size }.toString(), Tokens.Type.SMALL, Tokens.Text.DIM) }
            spacer()
            scope {
                if (paused.value) {
                    chip("Paused", Tokens.Tint.AMBER).tooltip("Move the pointer and keyboard focus away to refresh the list. Sounds are still recorded.")
                } else {
                    chip("Live", Tokens.State.OK, dot = true)
                }
            }
            scope {
                button("Clear", variant = ButtonVariant.GHOST) {
                    RecentSounds.clear()
                    refreshHeard()
                }.enabled(heard.select { it.isNotEmpty() })
            }
        }
    }

    private fun KitBuilder.heardList() {
        val sounds = heard.value
        val current = rules.value
        virtualList(
            sounds.size, estimate = 40,
            key = { i -> "${sounds[i].id}:${sounds[i].category}" },
            empty = { emptyState(icon("sound"), "Nothing heard yet", "Sounds from the game appear here, newest first.") },
        ) { i ->
            val sound = sounds[i]
            val title = SoundNames.vanillaTitle(sound.id)
            val detail = "${sound.id} · ${sound.category}"
            val ref = SoundRef(SoundRef.VANILLA, sound.id)
            listRow(
                title, detail,
                leading = { preview.button(this, ref, title) },
                trailing = {
                    text("${sound.count}×", Tokens.Type.SMALL, Tokens.Text.SECONDARY)
                    val index = current.indexOfFirst {
                        SoundRef.normalizeVanillaId(it.match) == sound.id &&
                            (it.sourceFilter.isNullOrBlank() || it.sourceFilter.equals(sound.category, ignoreCase = true))
                    }
                    if (index >= 0) {
                        val muted = sound.outcome == RecentSound.MUTED
                        val label = if (sound.outcome == RecentSound.PLAYED) "Rule" else sound.outcome
                        chip(label, if (muted) Tokens.State.DANGER else Tokens.Accent.LIGHT, style = ChipStyle.STATUS)
                            .onClick { editing.value = Editor(index) }.label("Edit rule for $title").tooltip("Edit rule for $title")
                    } else {
                        val add = add(Button("", icon("plus"), ButtonVariant.ICON)).label("Add rule for $title").tooltip("Add rule for $title")
                        add.onClick {
                            tree.openMenu(add) {
                                item("Mute", icon("mute")) { addRule(ReplaceRule(match = sound.id)) }
                                item("Replace…", icon("music")) { chooseReplacement(sound.id) }
                            }
                        }
                    }
                },
            ).tooltip("$title\n$detail\n${volumeText(sound.volume)} · ${pitchText(sound.pitch)}")
        }.pad(0, 0, 9, 0).grow()
    }

    private fun ruleTitle(rule: ReplaceRule) = SoundNames.vanillaTitle(SoundRef.normalizeVanillaId(rule.match))

    private fun update(index: Int, old: ReplaceRule, next: ReplaceRule) {
        if (SoundReplacer.rules().getOrNull(index) == old) SoundReplacer.updateRule(index, next)
    }

    private fun delete(index: Int, rule: ReplaceRule) {
        tree.confirm("Delete this rule?", "${ruleTitle(rule)} will sound like normal again.", "Delete", danger = true) {
            if (SoundReplacer.rules().getOrNull(index) == rule && SoundReplacer.removeRule(index)) {
                val open = editing.peek()?.index ?: return@confirm
                if (open >= index) editing.value = if (open == index) null else Editor(open - 1)
            }
        }
    }

    private fun addRule(rule: ReplaceRule) {
        SoundReplacer.addRule(rule)
        if (!SoundReplacer.enabled) SoundReplacer.enabled = true
        editing.value = Editor(SoundReplacer.rules().lastIndex)
    }

    private fun pickMatch() {
        val pick = SoundPick("Sound replacer", "Sound to change", null, allowNone = false, minecraftOnly = true, onPick = { ref ->
            if (ref != null) addRule(ReplaceRule(match = ref.id))
        })
        minecraft.setScreenAndShow(SoundPickerScreen(this, pick))
    }

    private fun chooseReplacement(id: String, index: Int = -1, rule: ReplaceRule? = null) {
        val title = SoundNames.vanillaTitle(SoundRef.normalizeVanillaId(id))
        val pick = SoundPick(title, "Replace with", rule?.replacement, allowNone = false, onPick = { ref ->
            if (ref != null) {
                val next = (rule ?: ReplaceRule(match = id)).copy(action = ReplaceRule.REPLACE, replacement = ref)
                if (rule == null) addRule(next) else update(index, rule, next)
            }
        })
        minecraft.setScreenAndShow(SoundPickerScreen(this, pick))
    }

    private fun refreshHeard() {
        heardVersion = RecentSounds.version
        heard.value = RecentSounds.snapshot()
    }

    private fun holdingList(): Boolean {
        val panel = heardPane ?: return false
        if (tree.hasOverlay || tree.hasPointer && panel.contains(tree.pointerX, tree.pointerY)) return true
        var focus = if (tree.focusVisible) tree.focused else null
        while (focus != null) {
            if (focus === panel) return true
            focus = focus.parent
        }
        return false
    }

    override fun isPauseScreen(): Boolean = parent?.isPauseScreen ?: false

    override fun beforeFrame() {
        if (minecraft.gui.screen() !== this) return
        preview.update()
        val current = SoundReplacer.rules()
        if (current !== rules.peek()) rules.value = current
        if (active.peek() != SoundReplacer.enabled) active.value = SoundReplacer.enabled
        if (libraryVersion.peek() != SoundLibrary.version) libraryVersion.value = SoundLibrary.version
        // Keep the row under a click stable, including while its anchored menu has focus.
        val hold = holdingList()
        if (paused.peek() != hold) paused.value = hold
        if (!hold && heardVersion != RecentSounds.version) refreshHeard()
    }

    override fun removed() {
        preview.stop()
        super.removed()
    }

    override fun onClose() {
        if (parent == null) super.onClose() else minecraft.setScreenAndShow(parent)
    }
}
