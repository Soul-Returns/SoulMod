package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.hud.HudAxis
import com.soulreturns.soulkit.hud.HudBox
import com.soulreturns.soulkit.hud.HudEdits
import com.soulreturns.soulkit.hud.HudFontChoice
import com.soulreturns.soulkit.hud.HudFontMode
import com.soulreturns.soulkit.hud.HudLayout
import com.soulreturns.soulkit.hud.HudLink
import com.soulreturns.soulkit.hud.HudLinkHidden
import com.soulreturns.soulkit.hud.HudMenuToggle
import com.soulreturns.soulkit.hud.HudMods
import com.soulreturns.soulkit.hud.HudPlace
import com.soulreturns.soulkit.hud.HudRegistry
import com.soulreturns.soulkit.hud.HudTargets
import com.soulreturns.soulkit.hud.HudTextShadowMode
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.MovableHud
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Floating editor chrome, built with the same components and tokens as the rest of SoulKit. */
internal fun KitBuilder.editorChrome(s: HudEditorScreen) {
    val layer = add(EditorLayer { root, ctx -> placeChrome(s, root, ctx) })
    with(KitBuilder(layer.kids)) {
        add(EditorCanvas(s)).key("canvas")
        slot("keys", fade = { s.keysAlpha }, interactive = s::keysInteractive) { controls(s) }
        val selected = s.sel?.let(s::hud)
        if (s.inspOpen && selected != null) {
            slot("inspector", fade = { if (s.drag?.id == selected.key) 0.32f else if (s.pick != null) 0.3f else 1f }, interactive = { s.drag?.id != selected.key && s.pick == null }) {
                inspector(s, selected)
            }
        }
        slot("bar", interactive = { s.barSlide == 0f }) { topBar(s) }
        if (s.handleShown()) slot("handle", interactive = { s.barSlide >= 1f }) {
            add(BarIcon(KitIcons["arrow_down"], false, 18, s::showHandleBar)).fixedWidth(40).fixedHeight(10).tooltip("Show editor bar")
        }
        if (s.cogOpen) slot("cog") { editorSettings(s) }
        if (s.pick != null) slot("pick") { pickBar(s) }
    }
}

private fun KitBuilder.slot(key: String, fade: () -> Float = { 1f }, interactive: () -> Boolean = { true }, body: KitBuilder.() -> Unit): Slot {
    val slot = add(Slot()).key(key)
    slot.fade = fade
    slot.interactive = interactive
    KitBuilder(slot.kids).body()
    return slot
}

private fun KitBuilder.topBar(s: HudEditorScreen) {
    val mods = s.mods()
    val groupTabs = s.tabs().filter { it.modId == s.activeTab?.modId }
    val available = (s.screenW.roundToInt() - 24).coerceAtLeast(1)
    val tabsWidth = groupTabs.sumOf { (KitText.width(s.tabTitle(it), Tokens.Type.BODY)).roundToInt() + 22 } + 110
    val actionsWidth = 340
    val compact = available < actionsWidth
    val wrapped = tabsWidth + actionsWidth + 18 > available
    surface(SurfaceStyle.POPUP, gap = 5) {
        if (mods.size > 1) {
            tabLabels(mods.map(HudMods::displayName), if (HudEditor.showAll) -1 else mods.indexOf(s.activeTab?.modId), "Mod") { i ->
                s.tabs().firstOrNull { it.modId == mods[i] }?.let(s::chooseTab)
            }.shrinks()
        }
        fun KitBuilder.groups() {
            if (groupTabs.isNotEmpty()) segmented(groupTabs.map(s::tabTitle), if (HudEditor.showAll) -1 else groupTabs.indexOf(s.activeTab), "Group") {
                s.chooseTab(groupTabs[it])
            }.shrinks()
            button("Show all", variant = if (HudEditor.showAll) ButtonVariant.ACCENT else ButtonVariant.GHOST) { s.toggleShowAll() }
                .tooltip("Show every enabled HUD across all mods and groups")
        }
        fun KitBuilder.actions() {
            button(if (compact) "" else "Undo", variant = if (compact) ButtonVariant.ICON else ButtonVariant.GHOST, icon = if (compact) KitIcons["left"] else null) { s.undo() }
                .enabled(s.history.canUndo).tooltip("Undo · Ctrl+Z")
            button(if (compact) "" else "Redo", variant = if (compact) ButtonVariant.ICON else ButtonVariant.GHOST, icon = if (compact) KitIcons["right"] else null) { s.redo() }
                .enabled(s.history.canRedo).tooltip("Redo · Ctrl+Y / Ctrl+Shift+Z")
            button(if (compact) "" else if (s.resetAll()) "Reset all" else "Reset group", variant = if (compact) ButtonVariant.ICON else ButtonVariant.GHOST, icon = if (compact) KitIcons["restart"] else null) { s.confirmReset(s.resetAll()) }
                .enabled(s.resetAll() || s.activeTab != null).tooltip("Reset ${if (s.resetAll()) "all HUDs" else "this group"}; hold Shift to reset every HUD")
            button(if (compact) "" else "Done", variant = if (compact) ButtonVariant.ICON else ButtonVariant.ACCENT, icon = if (compact) KitIcons["check"] else null) { s.onClose() }.tooltip("Done")
            separator().fixedWidth(1).fixedHeight(18)
            add(BarIcon(KitIcons["pushpin"], s.settings().barPinned, 28, s::togglePin)).tooltip("Pin bar · unpin to hide it when not in use")
            add(BarIcon(KitIcons["sliders"], s.cogOpen, 28) {
                s.commitFocusedField()
                s.cogOpen = !s.cogOpen
                s.dirty()
            }).key("cog-button").tooltip("Editor settings")
        }
        if (wrapped) {
            row(gap = 4) { groups() }
            row(gap = 4, justify = Justify.END) { actions() }
        } else row(gap = 4) { groups(); gap(w = 6); actions() }
    }.pad(6)
}

private fun KitBuilder.editorSettings(s: HudEditorScreen) {
    surface(SurfaceStyle.POPUP, gap = 8) {
        text("Editor settings", Tokens.Type.TITLE)
        fun KitBuilder.setting(label: String, id: String, max: Float, get: () -> Float, set: (Float) -> Unit) {
            row(gap = 4) {
                text(label, Tokens.Type.SMALL).grow()
                button("-", variant = ButtonVariant.GHOST) { set(EditorMath.halfPx(get() - 1f, max)) }.fixedWidth(24)
                editorField(s, id, cog = true, arrows = false, get = get, apply = { v, _ -> set(EditorMath.halfPx(v, max)) }).fixedWidth(44)
                button("+", variant = ButtonVariant.GHOST) { set(EditorMath.halfPx(get() + 1f, max)) }.fixedWidth(24)
                text("px", Tokens.Type.SMALL)
            }
        }
        setting("Edge snap", "edge-snap", EditorMath.EDGE_SNAP_MAX, { s.settings().edgeSnap }) { v -> s.updateSettings { it.copy(edgeSnap = v) } }
        setting("Link gap", "link-gap", EditorMath.LINK_GAP_MAX, { s.settings().linkGap }) { v -> s.updateSettings { it.copy(linkGap = v) } }
        separator()
        toggleRow("Confirm before detaching", s.settings().confirmDetach, "Ask when the link icon on a HUD is clicked") { v -> s.updateSettings { it.copy(confirmDetach = v) } }
        toggleRow("Open settings when selecting", s.settings().openOnSelect, "Right-click a HUD to open its settings") { v -> s.updateSettings { it.copy(openOnSelect = v) } }
        separator()
        row(gap = 6) {
            text("Saved for every session", Tokens.Type.SMALL, Tokens.Text.DIM).grow()
            button("Defaults", variant = ButtonVariant.GHOST) {
                s.focusedField()?.let(s::revertField)
                s.updateSettings { it.copy(edgeSnap = 5f, linkGap = 5f, confirmDetach = true, openOnSelect = false) }
            }
        }
    }.pad(12).fixedWidth(min(300, (s.screenW - 12f).roundToInt()).coerceAtLeast(1))
}

private fun KitBuilder.controls(s: HudEditorScreen) {
    surface(SurfaceStyle.POPUP, gap = 6) {
        row(gap = 7) {
            icon(KitIcons["keys"], 13)
            text("Controls", Tokens.Type.LABEL).grow()
            add(BarIcon(KitIcons[if (s.settings().controlsOpen) "arrow_up" else "arrow_down"], false, 18) {
                s.updateSettings { it.copy(controlsOpen = !it.controlsOpen) }
            }).tooltip("Show or hide controls")
        }.apply { onClick = { s.updateSettings { it.copy(controlsOpen = !it.controlsOpen) } } }
        if (s.settings().controlsOpen) {
            fun KitBuilder.hint(label: String, keys: String, note: String? = null) {
                row(gap = 10) {
                    text(label, Tokens.Type.SMALL, Tokens.Text.DIM).grow()
                    text(keys, Tokens.Type.SMALL)
                }
                if (note != null) text(note, Tokens.Type.SMALL, Tokens.Text.FAINT)
            }
            hint("Select", "Click")
            hint("Settings", "Right-click")
            hint("Scale", "Scroll")
            hint("Done", "Esc")
            separator()
            row(gap = 6) {
                text("Advanced", Tokens.Type.SMALL).grow()
                toggle(s.settings().controlsAdvanced, "Advanced controls") { v -> s.updateSettings { it.copy(controlsAdvanced = v) } }
            }
            if (s.settings().controlsAdvanced) {
                hint("Next HUD", "Tab")
                hint("Move", "Drag", "Alt: free")
                hint("Attach", "Drop next to it")
                hint("Detach", "Pull away or link icon")
                hint("Fine scale", "Shift+Scroll")
                hint("Nudge", "Arrows", "Shift: 10 px")
                hint("Undo / Redo", "Ctrl+Z / Ctrl+Y")
            }
        }
    }.pad(10).fixedWidth(min(230, (s.screenW - 12f).roundToInt()).coerceAtLeast(1))
}

private fun KitBuilder.pickBar(s: HudEditorScreen) {
    surface(SurfaceStyle.POPUP) {
        row(gap = 8) {
            icon(KitIcons["target"], 13)
            text("Click what ${s.pick?.let(s::name)} attaches to: any HUD or vanilla element", Tokens.Type.SMALL, wrap = true).shrinks()
            kbd("Esc")
            button("Cancel", variant = ButtonVariant.GHOST) { s.pick = null; s.dirty() }
        }
    }.pad(6)
}

private fun KitBuilder.inspector(s: HudEditorScreen, hud: MovableHud) {
    val id = hud.key
    val t = hud.readTransform()
    val box = s.box(id) ?: return
    val iw = inspectorWidth(s)
    surface(SurfaceStyle.POPUP, gap = 6) {
        row(gap = 6) {
            text(hud.displayName, Tokens.Type.TITLE).grow().shrinks()
            if (!s.settings().openOnSelect) add(BarIcon(KitIcons["close"], false, 22) { s.closeInspector() }).tooltip("Close inspector")
        }
        if (HudEditor.showAll) chip(s.placeOf(id))
        separator()
        scroll {
            column(gap = 7) {
                val i = box.info
                val warnings = ArrayList<String>()
                i.hiddenTarget?.let { warnings += "${s.targetName(it)} is hidden: using the screen anchor." }
                if (i.cycle != null) warnings += "Link cycle: using the screen anchor."
                if (i.flipped && t.link != null) warnings += "No room ${sideWord(t.link).lowercase(Locale.ROOT)} ${s.targetName(t.link.target)}: shown on the opposite side until there is."
                i.tookPlaceOf?.let { warnings += "${s.targetName(it)} is hidden: took its place." }
                if (abs(i.clampX) > 0.5f || abs(i.clampY) > 0.5f) warnings += "Kept on screen: pushed ${i.pushed().roundToInt()} px for now. Its place is kept for when there is room."
                for (w in warnings) text(w, Tokens.Type.SMALL, Tokens.State.WARN, wrap = true)
                column(gap = 4) {
                    text("Position", Tokens.Type.SMALL)
                    row(gap = 4) {
                        text("x", Tokens.Type.SMALL, Tokens.Text.DIM)
                        editorField(s, "x:$id", get = { s.box(id)?.x0?.roundToInt()?.toFloat() ?: 0f }) { value, key ->
                            s.edit(key, id) { s.box(id)?.let { s.edits.moveBy(id, value - it.x0, 0f, true) } }
                        }.grow()
                        text("y", Tokens.Type.SMALL, Tokens.Text.DIM)
                        editorField(s, "y:$id", get = { s.box(id)?.y0?.roundToInt()?.toFloat() ?: 0f }) { value, key ->
                            s.edit(key, id) { s.box(id)?.let { s.edits.moveBy(id, 0f, value - it.y0, true) } }
                        }.grow()
                    }
                }
                row(gap = 6) {
                    text("Scale", Tokens.Type.SMALL).fixedWidth(48)
                    slider(t.scale.toDouble(), 0.25, 4.0, 0.05, format = { "" }) { s.sliderScale(id, it.toFloat()) }.grow()
                    editorField(s, "scale:$id", scale = true, get = { hud.readTransform().scale }) { value, key ->
                        s.edit(key, id) { s.store.set(id, hud.readTransform().copy(scale = EditorMath.typedScale(value))) }
                    }.fixedWidth(64)
                }
                hud.menuToggles().firstOrNull { it.label == "Background" }?.let { menuToggle(s, it) }
                val link = t.link
                if (link == null) text("Drop next to another element to attach", Tokens.Type.SMALL, Tokens.Text.FAINT, wrap = true)
                else {
                    row(gap = 5, align = Align.START) {
                        icon(KitIcons["attach"], 12, Tokens.Accent.LIGHT)
                        text("Attached to ${s.targetName(link.target)} (${linkSummary(link)})", Tokens.Type.SMALL, wrap = true).grow()
                    }
                    button("Detach", variant = ButtonVariant.GHOST) { s.edit(focus = id) { s.edits.detach(id) } }
                }
                if (hud.supportsFontOverride() || hud.supportsTextShadow() || hud.menuToggles().any { it.label != "Background" }) {
                    separator()
                    collapsible("Style", open = HudEditor.styleOpen, onToggle = { HudEditor.styleOpen = it; s.dirty() }, trailing = {
                        text(styleSummary(hud, t), Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                    }) {
                        column(gap = 6) {
                            if (hud.supportsFontOverride()) {
                                labeled("Font") {
                                    choice("font:$id", HudFontChoice.LABELS, t.fontChoice) { v -> s.edit(focus = id) { s.store.set(id, hud.readTransform().copy(fontChoice = v)) } }.grow()
                                }
                                labeled("Weight") {
                                    segmented(HudFontMode.LABELS, t.fontMode, "Weight") { v -> s.edit(focus = id) { s.store.set(id, hud.readTransform().copy(fontMode = v)) } }.shrinks()
                                }
                            }
                            if (hud.supportsTextShadow()) labeled("Shadow") {
                                segmented(HudTextShadowMode.LABELS, t.textShadowMode, "Text shadow") { v -> s.edit(focus = id) { s.store.set(id, hud.readTransform().copy(textShadowMode = v)) } }.shrinks()
                            }
                            for (toggle in hud.menuToggles()) if (toggle.label != "Background") menuToggle(s, toggle)
                        }
                    }
                }
                separator()
                collapsible("Advanced", open = HudEditor.advancedOpen, onToggle = { HudEditor.advancedOpen = it; s.dirty() }, trailing = {
                    text(advancedSummary(t), Tokens.Type.SMALL, Tokens.Text.DIM).shrinks()
                }) { column(gap = 7) { advanced(s, hud, t) } }
                separator()
                row(gap = 6) {
                    button("Settings…", variant = ButtonVariant.GHOST) { s.openSettings(hud) }.grow()
                        .enabled(s.settingsAvailable.getOrPut(id) { hud.settingsScreen(null) != null })
                    button("Reset", variant = ButtonVariant.GHOST) { s.edit(focus = id) { s.store.set(id, hud.defaultTransform()) } }.grow()
                }
            }
        }.apply { step = 20 }.grow()
    }.pad(10).fixedWidth(iw)
}

private fun KitBuilder.advanced(s: HudEditorScreen, hud: MovableHud, t: HudTransform) {
    val id = hud.key
    val link = t.link
    labeled("To") {
        add(EditorSelect(link?.let { s.targetName(it.target) } ?: "Screen") { targetOptions(s, id, hud.readTransform().link?.target) }).key("target:$id").grow()
        add(BarIcon(KitIcons["target"], s.pick == id, 22) { s.togglePick(id) }).tooltip("Pick a HUD or vanilla element on screen")
    }
    if (link != null) {
        val m = link.mainAxis
        if (m != HudAxis.NONE) {
            val along = if (m == HudAxis.X) "y" else "x"
            val mode = HudEdits.followMode(link)
            labeled("Along $along") {
                segmented(listOf("Auto", "Follow", "Fixed"), mode, "Follow mode") { v -> s.edit(focus = id) { s.edits.setFollowMode(id, v) } }.shrinks()
            }
            val why = if (mode == HudEdits.FOLLOW_AUTO) {
                if (link.follow) "Lined up with its ${if ((if (m == HudAxis.X) link.v else link.h) == 1) "center" else "edge"}: follows its moves and its size."
                else "Not lined up: follows its moves, not its size."
            } else if (mode == HudEdits.FOLLOW_ON) "Follows its moves and its size." else "Fixed: stays on its own screen anchor."
            text(why, Tokens.Type.SMALL, Tokens.Text.FAINT, wrap = true)
            linkField(s, hud, "Gap", "gap", HudEdits.GAP, { it.gap ?: 0f }, "px")
            if (link.follow) linkField(s, hud, "Shift", "shift", HudEdits.SHIFT, { if (m == HudAxis.X) it.offsetY else it.offsetX }, "px ${if (along == "y") "down" else "right"}")
        } else {
            linkField(s, hud, "Offset x", "link-x", HudEdits.LINK_X, { it.offsetX }, "px")
            linkField(s, hud, "Offset y", "link-y", HudEdits.LINK_Y, { it.offsetY }, "px")
        }
        labeled("If hidden") {
            choice("hidden:$id", HudLinkHidden.LABELS, link.whenHidden) { v ->
                s.edit(focus = id) { val current = hud.readTransform(); s.store.set(id, current.copy(link = current.link?.copy(whenHidden = v))) }
            }.grow()
        }
    }
    labeled("Screen") {
        add(AnchorGrid(t.hAnchor, t.vAnchor) { h, v -> s.edit(focus = id) { s.edits.setScreenAnchor(id, h, v) } })
            .tooltip("Screen anchor: choose the corner or center it keeps its distance from")
        button("Auto", variant = if (t.autoAnchor) ButtonVariant.ACCENT else ButtonVariant.GHOST) { s.edit(focus = id) { s.edits.toggleAutoAnchor(id) } }
            .tooltip("Pick the nearest screen region each time you drop this HUD")
    }
    text(screenText(t), Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
    if (link != null) text(if (link.fixed) "Used on the fixed axis and while the target is hidden." else "Used only while the target is hidden.", Tokens.Type.SMALL, Tokens.Text.FAINT, wrap = true)
    val followers = s.edits.directFollowers(id, HudRegistry.all().filter { it.configuredOn() }.map { it.key })
    if (followers.isNotEmpty()) text("Followed by ${followers.joinToString(", ", transform = s::name)}", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
}

private fun KitBuilder.linkField(s: HudEditorScreen, hud: MovableHud, label: String, field: String, kind: Int, get: (HudLink) -> Float, unit: String) {
    labeled(label) {
        editorField(s, "$field:${hud.key}", get = { hud.readTransform().link?.let(get) ?: 0f }) { v, key -> s.edit(key, hud.key) { s.edits.setLinkField(hud.key, kind, v) } }.fixedWidth(60)
        text(unit, Tokens.Type.SMALL, Tokens.Text.DIM)
    }
}

private fun targetOptions(s: HudEditorScreen, id: String, current: String?): List<SelectOption> {
    val opts = ArrayList<SelectOption>()
    fun option(label: String, target: String?, note: String? = null, enabled: Boolean = true) {
        opts += SelectOption(label, enabled = enabled, current = current == target, note = note) {
            s.edit(focus = id) { if (s.edits.setLinkTarget(id, target)) s.glow(id) }
        }
    }
    option("Screen", null)
    opts += SelectOption("Vanilla HUD", header = true)
    for (v in s.layout.vanilla.values) {
        if (v.hidden && !v.listedWhenHidden) continue
        option(v.name, HudTargets.vanilla(v.id), if (v.hidden) "hidden now" else null)
    }
    for (tab in s.tabs()) {
        val others = HudRegistry.all().filter { s.tabOf(it) == tab && it.key != id && it.configuredOn() }
        if (others.isEmpty()) continue
        opts += SelectOption("HUDs · ${if (s.multiMod()) HudMods.displayName(tab.modId) + " · " else ""}${s.tabTitle(tab)}", header = true)
        for (o in others) {
            val cycle = s.edits.dependsOn(o.key, id)
            option(o.displayName, HudTargets.hud(o.key), if (cycle) "follows this one" else null, !cycle)
        }
    }
    return opts
}

private fun KitBuilder.choice(key: String, labels: List<String>, current: Int, change: (Int) -> Unit): EditorSelect =
    add(EditorSelect(labels[current.coerceIn(labels.indices)]) {
        labels.mapIndexed { i, label -> SelectOption(label, current = current == i) { change(i) } }
    }).key(key)

private fun KitBuilder.editorField(s: HudEditorScreen, id: String, cog: Boolean = false, arrows: Boolean = true, scale: Boolean = false, get: () -> Float, apply: (Float, String?) -> Unit): EditorField {
    val f = EditorField(FieldSpec(id, cog, arrows, { if (scale) EditorMath.formatScale(get()) else EditorMath.fmt(get()) }, { apply(it, null) }, { dir, shift ->
        val step = EditorMath.fieldStep(scale, shift)
        val v = EditorMath.bump(get(), dir, step)
        apply(v, if (cog) null else "bump:$id")
    }), s)
    s.builtFields += f
    return add(f)
}

private fun KitBuilder.labeled(label: String, body: KitBuilder.() -> Unit) {
    row(gap = 6) { text(label, Tokens.Type.SMALL, Tokens.Text.DIM).fixedWidth(48); body() }
}

private fun KitBuilder.toggleRow(label: String, on: Boolean, sub: String? = null, change: (Boolean) -> Unit) {
    row(gap = 8) {
        column(gap = 2) { text(label, Tokens.Type.SMALL, wrap = true); if (sub != null) text(sub, Tokens.Type.SMALL, Tokens.Text.FAINT, wrap = true) }.grow()
        toggle(on, label, change)
    }
}

private fun KitBuilder.menuToggle(s: HudEditorScreen, toggle: HudMenuToggle) {
    toggleRow(toggle.label, toggle.get()) { toggle.toggle(); s.relayout(); s.dirty() }
}

private fun sideWord(link: HudLink): String =
    if (link.mainAxis == HudAxis.X) (if (link.h == HudPlace.OUT_START) "Left of" else "Right of")
    else if (link.mainAxis == HudAxis.Y) (if (link.v == HudPlace.OUT_START) "Above" else "Below") else "On top of"

private fun linkSummary(link: HudLink): String {
    if (link.mainAxis == HudAxis.NONE) return "on top of it"
    val edge = if (link.mainAxis == HudAxis.X) link.v else link.h
    val alignment = if (!link.follow) "" else if (edge == 1) ", centered" else ", corner"
    val shift = if (link.mainAxis == HudAxis.X) link.offsetY else link.offsetX
    return sideWord(link).lowercase(Locale.ROOT) + alignment + if (link.follow && shift != 0f) " ${if (shift > 0f) "+" else ""}${EditorMath.fmt(shift)} px" else ""
}

private fun styleSummary(hud: MovableHud, t: HudTransform): String {
    val parts = ArrayList<String>()
    if (hud.supportsFontOverride()) {
        if (t.fontChoice != 0) parts += HudFontChoice.LABELS[t.fontChoice.coerceIn(0, 4)]
        if (t.fontMode != 0) parts += HudFontMode.LABELS[t.fontMode.coerceIn(0, 2)]
    }
    if (hud.supportsTextShadow() && t.textShadowMode != 0) parts += if (t.textShadowMode == HudTextShadowMode.ON) "Shadow" else "No shadow"
    val style = parts.joinToString(" · ").ifEmpty { "Default" }
    return (listOf(style) + hud.menuToggles().filter { it.label != "Background" && it.get() }.map { it.label }).joinToString(" · ")
}

private fun advancedSummary(t: HudTransform): String {
    val link = t.link
    if (link == null) {
        val pos = listOf("top", "middle", "bottom")[t.vAnchor.coerceIn(0, 2)] + "-" + listOf("left", "center", "right")[t.hAnchor.coerceIn(0, 2)]
        return "Screen $pos${if (t.autoAnchor) " (auto)" else ""}"
    }
    if (link.mainAxis == HudAxis.NONE) return "On top of it"
    return "Gap ${EditorMath.fmt(link.gap ?: 0f)} px · ${listOf("auto", "follow", "fixed")[HudEdits.followMode(link)]}"
}

private fun screenText(t: HudTransform): String {
    val hx = if (t.hAnchor == 0) "${EditorMath.fmt(t.offsetX)} px from the left" else if (t.hAnchor == 2) "${EditorMath.fmt(-t.offsetX)} px from the right" else "centered${if (t.offsetX == 0f) "" else " ${if (t.offsetX > 0f) "+" else ""}${EditorMath.fmt(t.offsetX)} px"}"
    val vy = if (t.vAnchor == 0) "${EditorMath.fmt(t.offsetY)} px from the top" else if (t.vAnchor == 2) "${EditorMath.fmt(-t.offsetY)} px from the bottom" else "middle${if (t.offsetY == 0f) "" else " ${if (t.offsetY > 0f) "+" else ""}${EditorMath.fmt(t.offsetY)} px"}"
    return "$hx, $vy"
}

private fun inspectorWidth(s: HudEditorScreen): Int = min((s.screenW * 0.3f).roundToInt().coerceIn(230, 280), max(1, s.screenW.roundToInt() - 12))

/** Placement only, never a scale/zoom: HUDs and all snap targets remain at their real game positions. */
private fun placeChrome(s: HudEditorScreen, root: EditorLayer, ctx: LayoutContext) {
    val w = root.w; val h = root.h
    val pad = HudEditorScreen.PAD
    val maxW = max(1, w - pad * 2); val maxH = max(1, h - pad * 2)
    fun put(key: String, r: IntArray): Node? {
        val node = root.child(key) ?: return null
        root.put(node, r[0], r[1], max(1, r[2] - r[0]), max(1, r[3] - r[1]), ctx)
        return node
    }
    root.child("canvas")?.let { root.measure(it, w, h, ctx); root.put(it, 0, 0, w, h, ctx) }
    val bar = root.child("bar")!!
    val bs = root.measure(bar, maxW, maxH, ctx)
    val bx = (w - bs[0]) / 2
    s.barHome = intArrayOf(bx, pad, bx + bs[0], pad + bs[1])
    val eased = s.barSlide * s.barSlide * (3f - 2f * s.barSlide)
    val by = pad - ((bs[1] + 10 + pad) * eased).roundToInt()
    val br = intArrayOf(bx, by, bx + bs[0], by + bs[1])
    put("bar", br)
    s.barRect = br.takeIf { s.barSlide == 0f }
    s.cogButton = root.child("bar")?.let { node -> findKey(node, "cog-button") }?.let { intArrayOf(it.x, it.y, it.x + it.w, it.y + it.h) }
    s.handleRect = null
    root.child("handle")?.let {
        root.measure(it, maxW, 10, ctx)
        val r = intArrayOf((w - 40) / 2, 0, (w + 40) / 2, 10)
        put("handle", r)
        s.handleRect = r.takeIf { s.barSlide >= 1f }
    }
    s.cogRect = null
    root.child("cog")?.let { node ->
        val size = root.measure(node, maxW, maxH, ctx)
        val x = (s.barHome[2] - size[0]).coerceIn(pad, max(pad, w - pad - size[0]))
        val y = (br[3] + 4).coerceIn(pad, max(pad, h - pad - size[1]))
        val r = intArrayOf(x, y, x + size[0], y + size[1])
        put("cog", r); s.cogRect = r
    }
    s.inspRect = null
    root.child("inspector")?.let { node ->
        val b = s.sel?.let(s::box)
        if (b != null) {
            val size = root.measure(node, inspectorWidth(s), maxH, ctx)
            val r = placeInspector(s, b, size[0], size[1], w, h, b.info.target)
            put("inspector", r)
            s.inspRect = r.takeIf { s.drag?.id != s.sel && s.pick == null }
        }
    }
    s.keysHome = null; s.keysRect = null
    root.child("keys")?.let { node ->
        val size = root.measure(node, maxW, maxH, ctx)
        val blocks = listOfNotNull(s.barRect, s.inspRect, s.cogRect)
        val candidates = ArrayList<IntArray>()
        fun candidate(x: Int, y: Int) { candidates += intArrayOf(x, y, x + size[0], y + size[1]) }
        candidate(pad, pad)
        for (r in blocks) candidate(pad, r[3] + pad)
        for (r in blocks) candidate(r[2] + pad, pad)
        val r = candidates.firstOrNull { c -> c[2] <= w - pad && c[3] <= h - pad && blocks.none { overlaps(c, it) } } ?: candidates.first()
        put("keys", r); s.keysHome = r; s.keysRect = r.takeIf { s.keysInteractive() }
    }
    s.pickBarRect = null
    root.child("pick")?.let { node ->
        val size = root.measure(node, maxW, maxH, ctx)
        val y = if (s.settings().barPinned && s.barRect != null) br[3] + pad else pad
        val r = intArrayOf((w - size[0]) / 2, y, (w + size[0]) / 2, y + size[1])
        put("pick", r); s.pickBarRect = r
    }
}

private fun findKey(node: Node, key: String): Node? {
    if (node.key == key) return node
    for (child in node.children) findKey(child, key)?.let { return it }
    return null
}

private fun overlaps(a: IntArray, b: IntArray): Boolean = a[0] < b[2] && a[2] > b[0] && a[1] < b[3] && a[3] > b[1]

private fun placeInspector(s: HudEditorScreen, b: HudBox, iw: Int, nat: Int, uiW: Int, uiH: Int, target: FloatArray?): IntArray {
    val pad = HudEditorScreen.PAD; val gap = HudEditorScreen.GAP
    val maxX = max(pad, uiW - pad - iw)
    val br = s.barHome.takeIf { s.barRect != null }
    fun barMinY(x: Int): Int = if (br != null && s.settings().barPinned && x < br[2] + 2 && x + iw > br[0] - 2) br[3] + pad else pad
    class Candidate(val side: Int, val x: Int, val y: Int, val height: Int, val fits: Boolean) {
        fun rect(): FloatArray = floatArrayOf(x.toFloat(), y.toFloat(), (x + iw).toFloat(), (y + height).toFloat())
    }
    fun at(side: Int, alt: Boolean = false): Candidate {
        if (side == 0 || side == 1) {
            val right = if (alt && target != null) max(b.x1, target[2]) else b.x1
            val left = if (alt && target != null) min(b.x0, target[0]) else b.x0
            val x = (if (side == 0) right.roundToInt() + gap else left.roundToInt() - gap - iw).coerceIn(pad, maxX)
            val minY = barMinY(x)
            val ih = min(nat, max(40, uiH - minY - pad))
            val y = b.y0.roundToInt().coerceIn(minY, max(minY, uiH - pad - ih))
            return Candidate(side, x, y, ih, if (side == 0) right + gap + iw <= uiW - pad else left - gap - iw >= pad)
        }
        val x = (if (alt) b.x1.roundToInt() - iw else b.x0.roundToInt()).coerceIn(pad, maxX)
        val minY = barMinY(x)
        val need = min(nat, 120)
        if (side == 2) {
            val y = max(minY, b.y1.roundToInt() + gap)
            return Candidate(side, x, y, min(nat, max(40, uiH - pad - y)), y + need <= uiH - pad)
        }
        val ih = min(nat, max(40, b.y0.roundToInt() - gap - minY))
        return Candidate(side, x, b.y0.roundToInt() - gap - ih, ih, b.y0 - gap - need >= minY)
    }
    fun other(side: Int): Int = if (side == 0) 1 else 0
    var c = at(if (s.inspRight) 0 else 1)
    if (!c.fits) { val o = at(other(c.side)); c = if (o.fits) o else at(if (uiW - b.x1 >= b.x0) 0 else 1) }
    if (target != null && HudLayout.overlaps(c.rect(), target)) {
        val alternatives = listOf(at(other(c.side)), at(c.side, true), at(other(c.side), true), at(2), at(2, true), at(3), at(3, true))
        alternatives.filter { it.fits && !HudLayout.overlaps(it.rect(), target) && !HudLayout.overlaps(it.rect(), b.rect()) }.maxByOrNull { it.height }?.let { c = it }
    }
    if (c.side == 0 || c.side == 1) s.inspRight = c.side == 0
    return intArrayOf(c.x, c.y, c.x + iw, c.y + c.height)
}
