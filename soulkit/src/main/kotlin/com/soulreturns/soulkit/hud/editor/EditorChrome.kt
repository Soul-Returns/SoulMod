package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.hud.HudAxis
import com.soulreturns.soulkit.hud.HudBox
import com.soulreturns.soulkit.hud.HudEdits
import com.soulreturns.soulkit.hud.HudFontChoice
import com.soulreturns.soulkit.hud.HudFontMode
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
import com.soulreturns.soulkit.hud.VanillaIds
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun KitBuilder.editorChrome(s: HudEditorScreen) {
    add(EditorLayer { root, ctx -> placeChrome(s, root, ctx) }) {
        add(EditorCanvas(s)).key("canvas")
        if (s.pick != null) {
            slot("pick") { pickBar(s) }
            return@add
        }
        if (s.settings().controlsOpen) slot("keys", fade = { if (s.keysHome == null) 0f else s.keysAlpha }, interactive = { false }) { controls(s) }
        if (s.drag != null) return@add
        val selected = s.sel?.let(s::hud)
        if (selected != null) {
            slot("selection", interactive = { !s.inspOpen }) { selection(s, selected) }
            if (s.inspOpen) slot("inspector") { inspector(s, selected) }
        }
        slot("bar", interactive = { s.barSlide == 0f }) { topBar(s) }
        if (s.handleShown() && s.barSlide >= 1f) slot("handle") {
            val direction = if (s.barBelow) "arrow_up" else "arrow_down"
            iconButton(KitIcons[direction], "Show editor bar", onClick = s::showHandleBar).sized(40, 18).filled = true
        }
        if (s.cogOpen) slot("cog") { editorSettings(s) }
    }
}

private fun KitBuilder.slot(key: String, fade: () -> Float = { 1f }, interactive: () -> Boolean = { true }, body: KitBuilder.() -> Unit): Slot =
    add(Slot(), body).key(key).also { it.fade = fade; it.interactive = interactive }

private fun KitBuilder.topBar(s: HudEditorScreen) {
    val tabs = s.tabs()
    val current = if (s.showAll) null else s.activeTab
    val options = buildList<DropdownOption<EditorTab?>> {
        add(DropdownOption(null, "All HUDs"))
        val multipleMods = tabs.firstOrNull()?.modId != tabs.lastOrNull()?.modId
        for (tab in tabs) {
            val title = s.tabTitle(tab)
            add(DropdownOption(tab, if (multipleMods) "${HudMods.displayName(tab.modId)} · $title" else title))
        }
    }
    val available = (s.screenW.toInt() - 2 * EditorGeometry.PAD).coerceAtLeast(1)
    val wrap = available < 386
    val title = available >= 516
    fun KitBuilder.arrow(back: Boolean) {
        val label = if (back) "Previous category" else "Next category"
        iconButton(KitIcons[if (back) "left" else "right"], label) {
            s.chooseTab(EditorMath.adjacentTab(tabs, current, back))
        }.sized(28, 28).enabled(tabs.size > 1 || current == null && tabs.isNotEmpty())
    }
    fun KitBuilder.actions() {
        iconButton(KitIcons["gear"], "Editor settings") {
            s.commitFocusedField()
            s.cogOpen = !s.cogOpen
            s.dirty()
        }.sized(28, 28).key("cog-button")
        button("Done", variant = ButtonVariant.ACCENT, onClick = s::onClose)
    }
    surface(SurfaceStyle.POPUP, gap = 6) {
        row(gap = 6) {
            if (title) row(gap = 7) {
                icon(KitIcons["move"], color = s.tree.theme.accentLight)
                text("HUD editor", Tokens.Type.TITLE)
            }.padHV(7, 0)
            arrow(true)
            dropdown(current, options, "Mod and group", s::chooseTab)
                .limits(maxW = 192).key("group")
            arrow(false)
            if (!wrap) actions()
        }
        if (wrap) row(gap = 6, justify = Justify.END) { actions() }
    }.pad(6).limits(maxW = available)
}

private fun KitBuilder.editorSettings(s: HudEditorScreen) {
    surface(SurfaceStyle.POPUP, gap = 8) {
        row(gap = 6) {
            text("Editor settings", Tokens.Type.TITLE).grow()
            iconButton(KitIcons["close"], "Close editor settings") { s.cogOpen = false; s.dirty() }.sized(24, 24)
        }.pad(0, 0, 8, 0)
        scroll {
            column(gap = 8) {
                fun KitBuilder.setting(label: String, id: String, max: Float, get: () -> Float, set: (Float) -> Unit) {
                    row(gap = 4) {
                        text(label, Tokens.Type.SMALL).grow()
                        button("-", variant = ButtonVariant.GHOST) { set(EditorMath.halfPx(get() - 1f, max)) }.fixedWidth(26).label("Decrease $label")
                        editorField(s, id, cog = true, arrows = false, get = get, apply = { v, _ -> set(EditorMath.halfPx(v, max)) }).fixedWidth(48).label(label)
                        button("+", variant = ButtonVariant.GHOST) { set(EditorMath.halfPx(get() + 1f, max)) }.fixedWidth(26).label("Increase $label")
                        text("px", Tokens.Type.SMALL)
                    }
                }
                row(gap = 6) {
                    button("Undo", KitIcons["left"], onClick = s::undo).grow().enabled(s.history.canUndo).tooltip("Ctrl+Z")
                    button("Redo", KitIcons["right"], onClick = s::redo).grow().enabled(s.history.canRedo).tooltip("Ctrl+Y")
                }
                separator()
                toggleRow("Snap", HudEditor.snap, "Hold Alt to move freely without attaching") {
                    HudEditor.snap = it
                    s.dirty()
                }
                setting("Edge snap", "edge-snap", EditorMath.EDGE_SNAP_MAX, { s.settings().edgeSnap }) { v -> s.updateSettings { it.copy(edgeSnap = v) } }
                setting("Link gap", "link-gap", EditorMath.LINK_GAP_MAX, { s.settings().linkGap }) { v -> s.updateSettings { it.copy(linkGap = v) } }
                separator()
                toggleRow("Pin toolbar", s.settings().barPinned) { s.togglePin() }
                toggleRow("Confirm before detaching", s.settings().confirmDetach, "Ask when the link icon on a HUD is clicked") { v -> s.updateSettings { it.copy(confirmDetach = v) } }
                toggleRow("Open settings when selecting", s.settings().openOnSelect, "Otherwise use Adjust or right-click") { v -> s.updateSettings { it.copy(openOnSelect = v) } }
                toggleRow("Show controls", s.settings().controlsOpen) { v -> s.updateSettings { it.copy(controlsOpen = v) } }
                collapsible("Advanced controls", open = s.settings().controlsAdvanced, onToggle = { v -> s.updateSettings { it.copy(controlsAdvanced = v) } }) {
                    column(gap = 5) {
                        fun KitBuilder.hint(label: String, keys: String) {
                            row(gap = 8) {
                                text(label, Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true).grow()
                                text(keys, Tokens.Type.SMALL)
                            }
                        }
                        hint("Select", "Click or Tab")
                        hint("Next HUD in Adjust", "Ctrl+Tab")
                        hint("Adjust", "Right-click or Enter")
                        hint("Focus controls / HUD", "F6")
                        hint("Scale / Fine scale", "Scroll / Shift+Scroll")
                        hint("Attach", "Drop next to it")
                        hint("Detach", "Pull away or link icon")
                        hint("Undo / Redo", "Ctrl+Z / Ctrl+Y")
                        hint("Cancel / Done", "Esc")
                    }
                }
                separator()
                row(gap = 6, justify = Justify.SPACE_BETWEEN) {
                    button("Defaults", variant = ButtonVariant.GHOST) {
                        s.updateSettings { it.copy(edgeSnap = 5f, linkGap = 5f, confirmDetach = true, openOnSelect = false) }
                    }.tooltip("Restore snap distances and selection preferences")
                    button(if (s.resetAll()) "Reset all" else "Reset group", KitIcons["restart"]) { s.confirmReset(s.resetAll()) }
                        .tooltip("Reset placements · hold Shift to reset all groups")
                }
            }.pad(0, 0, 8, 0)
        }.grow()
    }.pad(12, 12, 4, 12).fixedWidth((s.screenW.toInt() - 2 * EditorGeometry.PAD).coerceIn(1, 300))
}

private fun KitBuilder.controls(s: HudEditorScreen) {
    val moving = s.drag != null
    surface(SurfaceStyle.POPUP, gap = 4) {
        row(gap = 6) {
            kbd(if (moving) "Esc" else "Drag")
            text(if (moving) "Cancel move" else "Move")
            kbd("Alt")
            text("Free placement")
        }
        if (!moving) row(gap = 6) {
            kbd("Arrows")
            text("1 px")
            kbd("Shift")
            text("10 px")
        }
    }.padHV(10, 7)
}

private fun KitBuilder.pickBar(s: HudEditorScreen) {
    surface(SurfaceStyle.POPUP) {
        row(gap = 8) {
            icon(KitIcons["target"], 13)
            text("Click what ${s.pick?.let(s::name)} attaches to: any HUD or vanilla element", Tokens.Type.SMALL, wrap = true).shrinks()
            kbd("Esc")
            button("Cancel", variant = ButtonVariant.GHOST) { s.pick = null; s.dirty() }
        }
    }.pad(6).limits(maxW = (s.screenW.toInt() - 24).coerceAtLeast(1))
}

private fun KitBuilder.selection(s: HudEditorScreen, hud: MovableHud) {
    val b = s.box(hud.key) ?: return
    val t = s.tree.theme
    val linked = hud.readTransform().link != null
    box(9f, t.surfacePopup, t.borderControl, gap = 7) {
        icon(KitIcons[if (linked) "attach" else "move"], 14, t.accentLight)
        text(hud.displayName, Tokens.Type.TOOL_TITLE).shrinks().tooltip(s.hudLabel(hud.key))
        if (s.inspOpen) text(coordinates(b), Tokens.Type.DETAIL, t.textSecondary)
        else button("Adjust", KitIcons["sliders"]) { s.toggleInsp(hud.key) }.fixedHeight(24)
    }.padHV(6, 2).fixedHeight(32).limits(maxW = min(280, s.screenW.toInt()).coerceAtLeast(1))
}

internal fun coordinates(b: HudBox): String = "${EditorMath.fmt(b.x0)}, ${EditorMath.fmt(b.y0)} px"

private fun KitBuilder.inspector(s: HudEditorScreen, hud: MovableHud) {
    val id = hud.key
    val t = hud.readTransform()
    val b = s.box(id) ?: return
    val toggles = hud.menuToggles()
    val background = toggles.firstOrNull { it.label == "Backdrop" || it.label == "Background" }
    val extras = toggles.filterNot { it === background }
    surface(SurfaceStyle.POPUP, gap = 9) {
        row(gap = 7) {
            icon(KitIcons["sliders"], color = s.tree.theme.accentLight)
            text(hud.displayName, Tokens.Type.TITLE).grow().tooltip(s.hudLabel(id))
            iconButton(KitIcons["close"], "Close adjustments", onClick = s::closeInspector).sized(24, 24)
        }.pad(0, 0, 8, 0)
        scroll {
            column(gap = 9) {
                row(gap = 7) {
                    text("X")
                    editorField(s, "x:$id", get = { s.box(id)?.x0 ?: 0f }) { value, key ->
                        s.edit(key, id) { s.box(id)?.let { s.edits.moveBy(id, value - it.x0, 0f, true) } }
                    }.grow().label("X")
                    text("Y")
                    editorField(s, "y:$id", get = { s.box(id)?.y0 ?: 0f }) { value, key ->
                        s.edit(key, id) { s.box(id)?.let { s.edits.moveBy(id, 0f, value - it.y0, true) } }
                    }.grow().label("Y")
                }
                column(gap = 2) {
                    text("Scale")
                    val step = EditorMath.sliderScale(t.scale)
                    slider(t.scale.toDouble(), 0.25, 4.0, 0.05, label = "HUD scale", ticks = true, format = { value ->
                        // Advanced can hold a multiplier between stops; show that exact percentage at rest.
                        val scale = if (value.toFloat() == step) t.scale else value.toFloat()
                        "${(scale * 100).roundToInt()}%"
                    }) {
                        s.sliderScale(id, it.toFloat())
                    }.key("scale:$id")
                }
                placementNotes(s, hud, b, t)
                separator()
                val link = t.link
                if (link == null) {
                    anchors(s, id, t)
                    if (s.layout.vanilla[VanillaIds.HOTBAR]?.hidden == false) {
                        button("Attach above hotbar", KitIcons["attach"]) {
                            s.edit(focus = id) { s.edits.attachAboveHotbar(id); s.glow(id) }
                        }
                    } else button("Attach to…", KitIcons["attach"]) { s.togglePick(id) }
                } else {
                    row(gap = 6) {
                        icon(KitIcons["attach"], 14, s.tree.theme.accentLight)
                        text("${sideWord(link)} ${s.targetName(link.target)}", wrap = true).grow()
                        button("Detach") { s.edit(focus = id) { s.edits.detach(id) } }
                    }
                    if (link.mainAxis != HudAxis.NONE) linkField(s, hud, "Gap", "gap", HudEdits.GAP, { it.gap ?: 0f }, "px")
                }
                row(gap = 6) {
                    if (background != null) {
                        text(background.label).shrinks()
                        toggle(background.get(), background.label) { background.toggle(); s.relayout(); s.dirty() }
                    }
                    gap().grow()
                    button("Reset", KitIcons["restart"], ButtonVariant.GHOST) { s.edit(focus = id) { s.store.set(id, hud.defaultTransform()) } }
                }
                if (hud.supportsFontOverride() || hud.supportsTextShadow() || extras.isNotEmpty()) {
                    collapsible("Style", open = HudEditor.styleOpen, onToggle = { HudEditor.styleOpen = it; s.dirty() }, trailing = {
                        inspectorSummary(styleSummary(hud, t, extras))
                    }) {
                        column(gap = 6) {
                            if (hud.supportsFontOverride()) {
                                labeled("Font") {
                                    choice("font:$id", HudFontChoice.LABELS, t.fontChoice) { v -> s.edit(focus = id) { s.store.set(id, hud.readTransform().copy(fontChoice = v)) } }.grow()
                                }
                                text("Weight", Tokens.Type.SMALL, Tokens.Text.DIM)
                                segmented(HudFontMode.LABELS, t.fontMode, "Weight") { v -> s.edit(focus = id) { s.store.set(id, hud.readTransform().copy(fontMode = v)) } }
                            }
                            if (hud.supportsTextShadow()) {
                                text("Shadow", Tokens.Type.SMALL, Tokens.Text.DIM)
                                segmented(HudTextShadowMode.LABELS, t.textShadowMode, "Text shadow") { v -> s.edit(focus = id) { s.store.set(id, hud.readTransform().copy(textShadowMode = v)) } }
                            }
                            for (toggle in extras) toggleRow(toggle.label, toggle.get()) { toggle.toggle(); s.relayout(); s.dirty() }
                        }
                    }
                }
                collapsible("Advanced", open = HudEditor.advancedOpen, onToggle = { HudEditor.advancedOpen = it; s.dirty() }, trailing = {
                    inspectorSummary(advancedSummary(t))
                }) { column(gap = 7) { advanced(s, hud, t) } }
                if (s.settingsAvailable.getOrPut(id) { hud.settingsScreen(null) != null }) {
                    button("Settings…", KitIcons["gear"], ButtonVariant.GHOST) { s.openSettings(hud) }
                }
            }.pad(0, 0, 8, 0)
        }.apply { step = 24 }.grow().key("settings:$id")
    }.pad(12, 12, 4, 12).fixedWidth(EditorGeometry.inspectorWidth(s.screenW.toInt()))
}

private fun KitBuilder.placementNotes(s: HudEditorScreen, hud: MovableHud, b: HudBox, t: HudTransform) {
    val i = b.info
    fun KitBuilder.warn(message: String) { text(message, Tokens.Type.DETAIL, s.tree.theme.stateWarn, wrap = true) }
    if (b.w > s.screenW || b.h > s.screenH) {
        val size = s.store.size(hud.key)
        val fit = EditorMath.fitScale(size[0], size[1], s.screenW, s.screenH)
        row(gap = 6) {
            text("Larger than screen", Tokens.Type.DETAIL, s.tree.theme.stateWarn, wrap = true).grow()
            button("Fit") { s.edit(focus = hud.key) { s.store.set(hud.key, t.copy(scale = fit)) } }.enabled(fit < t.scale)
        }
    } else if (abs(i.clampX) > 0.5f || abs(i.clampY) > 0.5f) warn("Kept on screen · ${i.pushed().roundToInt()} px")
    i.hiddenTarget?.let { warn("${s.targetName(it)} is hidden: using the screen anchor.") }
    if (i.cycle != null) warn("Link cycle: using the screen anchor.")
    if (i.flipped && t.link != null) warn("${sideWord(t.link, flipped = true)} ${s.targetName(t.link.target)} until there's room.")
    i.tookPlaceOf?.let { warn("${s.targetName(it)} is hidden: took its place.") }
}

private fun KitBuilder.anchors(s: HudEditorScreen, id: String, t: HudTransform) {
    row(gap = 12) {
        surface(SurfaceStyle.FIELD) {
            for (v in 0..2) row {
                for (h in 0..2) add(AnchorPoint(h, v, t.hAnchor == h && t.vAnchor == v) {
                    s.edit(focus = id) { s.edits.setScreenAnchor(id, h, v) }
                })
            }
        }.pad(3)
        column(gap = 6) {
            text("Screen anchor", wrap = true)
            checkbox(t.autoAnchor, "Auto") { s.edit(focus = id) { s.edits.toggleAutoAnchor(id) } }
                .tooltip("Pick the nearest screen region each time you drop this HUD")
            text("Fixed point on resize", Tokens.Type.DETAIL, s.tree.theme.textSecondary, wrap = true)
        }.grow()
    }
}

private fun KitBuilder.advanced(s: HudEditorScreen, hud: MovableHud, t: HudTransform) {
    val id = hud.key
    val link = t.link
    labeled("To") {
        add(EditorSelect(link?.let { s.targetName(it.target) } ?: "Screen") { targetOptions(s, id, hud.readTransform().link?.target) })
            .key("target:$id").label("Link target").grow()
        iconButton(KitIcons["target"], "Pick a HUD or vanilla element on screen") { s.togglePick(id) }.sized(24, 24)
    }
    if (link != null) {
        val m = link.mainAxis
        if (m != HudAxis.NONE) {
            val along = if (m == HudAxis.X) "y" else "x"
            val mode = HudEdits.followMode(link)
            text("Along $along", Tokens.Type.SMALL, Tokens.Text.DIM)
            segmented(listOf("Auto", "Follow", "Fixed"), mode, "Follow mode") { v -> s.edit(focus = id) { s.edits.setFollowMode(id, v) } }
            val why = if (mode == HudEdits.FOLLOW_AUTO) {
                if (link.follow) "Lined up with its ${if ((if (m == HudAxis.X) link.v else link.h) == 1) "center" else "edge"}: follows its moves and its size."
                else "Not lined up: follows its moves, not its size."
            } else if (mode == HudEdits.FOLLOW_ON) "Follows its moves and its size." else "Fixed: stays on its own screen anchor."
            text(why, Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true)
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
        anchors(s, id, t)
        text(if (link.fixed) "Used on the fixed axis and while the target is hidden." else "Used only while the target is hidden.", Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true)
    }
    text(screenText(t), Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
    labeled("Scale") {
        editorField(s, "scale:$id", scale = true, get = { hud.readTransform().scale }) { value, key ->
            s.edit(key, id) { s.store.set(id, hud.readTransform().copy(scale = EditorMath.typedScale(value))) }
        }.fixedWidth(76).label("Exact scale multiplier")
        text("×")
    }
    val followers = s.edits.directFollowers(id, HudRegistry.all().filter { it.configuredOn() }.map { it.key })
    if (followers.isNotEmpty()) text("Followed by ${followers.joinToString(", ", transform = s::name)}", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
}

private fun KitBuilder.linkField(s: HudEditorScreen, hud: MovableHud, label: String, field: String, kind: Int, get: (HudLink) -> Float, unit: String) {
    row(gap = 7) {
        text(label).grow()
        editorField(s, "$field:${hud.key}", get = { hud.readTransform().link?.let(get) ?: 0f }) { v, key ->
            s.edit(key, hud.key) { s.edits.setLinkField(hud.key, kind, v) }
        }.fixedWidth(68).label(label)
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

private fun KitBuilder.choice(key: String, labels: List<String>, current: Int, change: (Int) -> Unit): Dropdown<Int> =
    dropdown(current.coerceIn(labels.indices), labels.mapIndexed { i, label -> DropdownOption(i, label) }, key.substringBefore(':'), change).key(key)

private fun KitBuilder.editorField(s: HudEditorScreen, id: String, cog: Boolean = false, arrows: Boolean = true, scale: Boolean = false, get: () -> Float, apply: (Float, String?) -> Unit): EditorField =
    add(EditorField(FieldSpec(id, cog, arrows, { if (scale) EditorMath.formatScale(get()) else EditorMath.fmt(get()) }, { apply(it, null) }, { dir, shift ->
        val step = EditorMath.fieldStep(scale, shift)
        val v = if (scale) EditorMath.bump(get(), dir, step) else get() + dir * step
        apply(v, if (cog) null else "bump:$id")
    }), s))

private fun KitBuilder.labeled(label: String, body: KitBuilder.() -> Unit) {
    row(gap = 6) { text(label, Tokens.Type.SMALL, Tokens.Text.DIM).fixedWidth(48); body() }
}

private fun KitBuilder.toggleRow(label: String, on: Boolean, sub: String? = null, change: (Boolean) -> Unit) {
    row(gap = 8) {
        column(gap = 2) { text(label, Tokens.Type.SMALL, wrap = true); if (sub != null) text(sub, Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true) }.grow()
        toggle(on, label, change)
    }
}

private fun sideWord(link: HudLink, flipped: Boolean = false): String =
    if (link.mainAxis == HudAxis.X) (if ((link.h == HudPlace.OUT_START) != flipped) "Left of" else "Right of")
    else if (link.mainAxis == HudAxis.Y) (if ((link.v == HudPlace.OUT_START) != flipped) "Above" else "Below") else "On top of"

private fun KitBuilder.inspectorSummary(value: String) {
    // Leave room for the disclosure title even with a long font name or link offset.
    text(value, Tokens.Type.SMALL, Tokens.Text.DIM).limits(maxW = 84).tooltip(value)
}

private fun styleSummary(hud: MovableHud, t: HudTransform, extras: List<HudMenuToggle>): String {
    val parts = ArrayList<String>()
    if (hud.supportsFontOverride()) {
        if (t.fontChoice != 0) parts += HudFontChoice.LABELS[t.fontChoice.coerceIn(HudFontChoice.LABELS.indices)]
        if (t.fontMode != 0) parts += HudFontMode.LABELS[t.fontMode.coerceIn(HudFontMode.LABELS.indices)]
    }
    if (hud.supportsTextShadow() && t.textShadowMode != 0) parts += if (t.textShadowMode == HudTextShadowMode.ON) "Shadow" else "No shadow"
    val style = parts.joinToString(" · ").ifEmpty { "Default" }
    return (listOf(style) + extras.filter { it.get() }.map { it.label }).joinToString(" · ")
}

private fun advancedSummary(t: HudTransform): String {
    val link = t.link
    if (link == null) return AnchorPoint.nameAt(t.hAnchor.coerceIn(0, 2), t.vAnchor.coerceIn(0, 2))
    if (link.mainAxis == HudAxis.NONE) return "On top of it"
    return "Gap ${EditorMath.fmt(link.gap ?: 0f)} px · ${listOf("auto", "follow", "fixed")[HudEdits.followMode(link)]}"
}

private fun screenText(t: HudTransform): String {
    val hx = if (t.hAnchor == 0) "${EditorMath.fmt(t.offsetX)} px from the left" else if (t.hAnchor == 2) "${EditorMath.fmt(-t.offsetX)} px from the right" else "centered${if (t.offsetX == 0f) "" else " ${if (t.offsetX > 0f) "+" else ""}${EditorMath.fmt(t.offsetX)} px"}"
    val vy = if (t.vAnchor == 0) "${EditorMath.fmt(t.offsetY)} px from the top" else if (t.vAnchor == 2) "${EditorMath.fmt(-t.offsetY)} px from the bottom" else "middle${if (t.offsetY == 0f) "" else " ${if (t.offsetY > 0f) "+" else ""}${EditorMath.fmt(t.offsetY)} px"}"
    return "$hx, $vy"
}

private fun placeChrome(s: HudEditorScreen, root: EditorLayer, ctx: LayoutContext) {
    val w = root.w; val h = root.h
    val pad = EditorGeometry.PAD
    val maxW = max(1, w - pad * 2); val maxH = max(1, h - pad * 2)
    fun put(node: Node, r: IntArray) = root.put(node, r[0], r[1], max(1, r[2] - r[0]), max(1, r[3] - r[1]), ctx)
    root.child("canvas")?.let { root.measure(it, w, h, ctx); root.put(it, 0, 0, w, h, ctx) }
    val selected = s.sel?.let(s::box)
    var below = false
    s.barRect = null; s.cogButton = null
    root.child("bar")?.let { bar ->
        val size = root.measure(bar, maxW, maxH, ctx)
        val x = (w - size[0]) / 2
        below = EditorGeometry.toolbarBelow(selected, x, size[0], size[1])
        if (s.barBelow != below) {
            s.barBelow = below
            if (s.barSlide == 1f) s.dirty()
        }
        val home = if (below) max(pad, h - size[1] - min(59, h / 6)) else pad
        val away = if (below) h + 10 else -size[1] - 10
        val eased = s.barSlide * s.barSlide * (3f - 2f * s.barSlide)
        val y = home + ((away - home) * eased).roundToInt()
        val r = intArrayOf(x, y, x + size[0], y + size[1])
        put(bar, r)
        s.barRect = r.takeIf { s.barSlide == 0f }
        s.cogButton = findKey(bar, "cog-button")?.let { intArrayOf(it.x, it.y, it.x + it.w, it.y + it.h) }
    }
    s.handleRect = null
    root.child("handle")?.let {
        root.measure(it, maxW, 18, ctx)
        val y = if (below) h - 18 else 0
        val r = intArrayOf((w - 40) / 2, y, (w + 40) / 2, y + 18)
        put(it, r)
        s.handleRect = r.takeIf { s.barSlide >= 1f }
    }
    s.cogRect = null
    root.child("cog")?.let { node ->
        val size = root.measure(node, maxW, maxH, ctx)
        val bar = s.barRect
        val x = ((bar?.get(2) ?: w - pad) - size[0]).coerceIn(pad, max(pad, w - pad - size[0]))
        val bottom = if (below && bar != null) bar[1] - 4 else h - pad
        val top = if (!below && bar != null) bar[3] + 4 else pad
        val height = min(size[1], max(1, bottom - top))
        val y = if (below) bottom - height else top
        s.cogRect = intArrayOf(x, y, x + size[0], y + height).also { put(node, it) }
    }
    s.inspRect = null
    root.child("inspector")?.let { node ->
        if (selected != null) {
            val size = root.measure(node, maxW, maxH, ctx)
            val held = s.scalingRect?.takeIf { it[2] <= w && it[3] <= h }
            val r = held ?: EditorGeometry.inspector(selected, w, h, size[1], s.barRect, below)
            put(node, r)
            s.inspRect = r
        }
    }
    s.labelRect = null
    root.child("selection")?.let { node ->
        if (selected != null) {
            val size = root.measure(node, w, h, ctx)
            val r = EditorGeometry.label(selected, w, h, size[0], size[1], s.barRect, s.inspRect)
            put(node, r)
            s.labelRect = r
        }
    }
    s.keysHome = null
    root.child("keys")?.let { node ->
        val size = root.measure(node, maxW, maxH, ctx)
        val r = intArrayOf(pad, h - 14 - size[1], pad + size[0], h - 14)
        val blocked = below || r[2] > w || r[1] < 0 || s.inspRect?.let { EditorGeometry.overlaps(r, it) } == true ||
            s.labelRect?.let { EditorGeometry.overlaps(r, it) } == true || s.drag == null && selected != null && EditorGeometry.overlaps(r, selected)
        if (!blocked) s.keysHome = r
        put(node, r)
    }
    s.pickBarRect = null
    root.child("pick")?.let { node ->
        val size = root.measure(node, maxW, maxH, ctx)
        s.pickBarRect = intArrayOf((w - size[0]) / 2, pad, (w + size[0]) / 2, pad + size[1]).also { put(node, it) }
    }
}

private fun findKey(node: Node, key: String): Node? {
    if (node.key == key) return node
    for (child in node.children) findKey(child, key)?.let { return it }
    return null
}
