package com.soulreturns.soulkit.hud.editor

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.soulkit.hud.HudAxis
import com.soulreturns.soulkit.hud.HudBackdrop
import com.soulreturns.soulkit.hud.HudBox
import com.soulreturns.soulkit.hud.HudEditStore
import com.soulreturns.soulkit.hud.HudEditorSettings
import com.soulreturns.soulkit.hud.HudEdits
import com.soulreturns.soulkit.hud.HudGroup
import com.soulreturns.soulkit.hud.HudGroups
import com.soulreturns.soulkit.hud.HudLayout
import com.soulreturns.soulkit.hud.HudLayouts
import com.soulreturns.soulkit.hud.HudMods
import com.soulreturns.soulkit.hud.HudPlace
import com.soulreturns.soulkit.hud.HudPlacements
import com.soulreturns.soulkit.hud.HudRegistry
import com.soulreturns.soulkit.hud.HudSnap
import com.soulreturns.soulkit.hud.HudTargets
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.MovableHud
import com.soulreturns.soulkit.hud.VanillaIds
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.ui.DialogAction
import com.soulreturns.soulkit.ui.DialogRole
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.Slider
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.dialog
import com.soulreturns.soulkit.ui.state
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
//? if >=26.3 {
/*import net.minecraft.client.input.KeyEvent as KeyEventAlias
*///?} else {
import org.lwjgl.glfw.GLFW
//?}

/**
 * The HUD editor, drawn 1:1 over the running game: all enabled HUDs or just one group's HUDs render exactly where
 * they will be, resolved by the same [HudLayout] as the live HUD, next to the real vanilla HUD under a light dim.
 *
 * Dragging snaps to guides (screen edges at the edge-snap distance, centers, other HUDs, the vanilla HUD, a group's
 * backdrop frame; Alt ignores them) and attaches a HUD dropped next to another element; an attached HUD slides along its
 * target's edge, glues to an edge or the center, and detaches when pulled more than [HudSnap.UNLINK_PX] away. Every
 * position edit goes through [HudEdits] and is undoable. Everything is in SoulKit px, the space transforms are stored in.
 */
internal class HudEditorScreen(private val parent: Screen? = null) : KitScreen(Component.literal("HUD editor")) {
    override val backdrop: Boolean = false

    // ---------------------------------------------------------------- model

    internal fun hud(key: String): MovableHud? = HudRegistry.byKey(key)

    private val sizes = HashMap<String, FloatArray>()

    /** Whether a HUD has a settings screen (asked once per HUD; building one per frame would be wasteful). */
    internal val settingsAvailable = HashMap<String, Boolean>()

    internal val store: HudEditStore =
        object : HudEditStore {
            override fun ids(): List<String> = HudRegistry.all().map { it.key }

            override fun transform(id: String): HudTransform? = hud(id)?.readTransform()

            override fun size(id: String): FloatArray =
                sizes.getOrPut(id) { hud(id)!!.contentSize(true).let { floatArrayOf(it.first.toFloat(), it.second.toFloat()) } }

            override fun shown(id: String): Boolean = hud(id)?.configuredOn() == true

            override fun set(id: String, transform: HudTransform) {
                val h = hud(id) ?: return
                if (h.readTransform() != transform) h.writeTransform(transform)
            }

            override fun layout(): HudLayout = HudLayouts.build(this, dragOverride())
        }

    internal val edits = HudEdits(store) { settings().linkGap }

    internal fun settings(): HudEditorSettings = HudPlacements.editor

    internal fun updateSettings(change: (HudEditorSettings) -> HudEditorSettings) {
        HudPlacements.updateEditor(change)
        dirty()
    }

    /** This frame's layout (rebuilt after every edit). */
    internal var layout: HudLayout = store.layout()
        private set

    internal fun relayout() {
        sizes.clear()
        layout = store.layout()
    }

    internal val screenW: Float get() = layout.screenW
    internal val screenH: Float get() = layout.screenH

    internal fun tabOf(h: MovableHud): EditorTab = EditorTab(h.modId, h.group)

    /** Mods with a switched-on HUD, by name. */
    internal fun mods(): List<String> =
        HudRegistry.all().filter { it.configuredOn() }.map { it.modId }.distinct().sortedBy { HudMods.displayName(it).lowercase(java.util.Locale.ROOT) }

    /** Tabs with a switched-on HUD: mods by name, each mod's groups in its order. */
    internal fun tabs(): List<EditorTab> {
        val on = HudRegistry.all().filter { it.configuredOn() }
        val out = ArrayList<EditorTab>()
        for (m in mods()) for (g in HudGroups.ordered(m, on.filter { it.modId == m }.map { it.group }.toSet())) out += EditorTab(m, g.id)
        return out
    }

    internal fun group(tab: EditorTab): HudGroup = HudGroups.of(tab.modId, tab.groupId)

    internal fun tabTitle(tab: EditorTab): String = group(tab).title

    internal fun multiMod(): Boolean = mods().size > 1

    internal fun inView(h: MovableHud): Boolean = h.configuredOn() && (HudEditor.showAll || pick != null || tabOf(h) == activeTab)

    /** HUDs drawn and editable now, in draw order. */
    internal fun visibleIds(): List<String> = HudRegistry.all().filter(::inView).map { it.key }

    internal fun box(id: String): HudBox? = layout.box(id)

    /** HUDs under a point, top-most (last drawn, the selection on top) first. */
    internal fun hudsAt(x: Float, y: Float): List<String> = EditorMath.stackAt(visibleIds(), sel) { box(it)?.contains(x, y) == true }

    internal fun name(id: String): String = hud(id)?.displayName ?: id

    /** Where a HUD lives, for labels: "Group" or "Mod · Group" when several mods have HUDs. */
    internal fun placeOf(id: String): String {
        val h = hud(id) ?: return ""
        val g = tabTitle(tabOf(h))
        return if (multiMod()) HudMods.displayName(h.modId) + " · " + g else g
    }

    internal fun targetName(to: String): String =
        HudTargets.vanillaId(to)?.let { v -> layout.vanilla[v]?.name ?: v } ?: HudTargets.hudId(to)?.let(::name) ?: to

    internal fun hudLabel(id: String): String = if (HudEditor.showAll || pick != null) "${name(id)} · ${placeOf(id)}" else name(id)

    /** The active group's backdrop, or the first available one when showing all HUDs or picking. */
    internal fun backdrop(): HudBackdrop? {
        if (HudEditor.showAll || pick != null) {
            for (id in visibleIds()) hud(id)?.let { group(tabOf(it)).backdrop }?.let { return it }
            return null
        }
        return activeTab?.let { group(it).backdrop }
    }

    /** The backdrop's frame in SoulKit px, or null. */
    internal fun backdropFrame(): FloatArray? {
        val b = backdrop() ?: return null
        val f = SoulUi.factor()
        val r = b.frame(width, height)
        return floatArrayOf(r[0] / f, r[1] / f, r[2] / f, r[3] / f)
    }

    // ---------------------------------------------------------------- state

    internal var activeTab: EditorTab? = HudEditor.lastTab
    internal var sel: String? = null
    internal var inspOpen = false
    private var initialSelection = true
    private var lastTabs: List<EditorTab> = emptyList()
    private var hadHotbar = false
    internal var cogOpen = false

    /** The HUD whose link target is being picked on screen (crosshair), or null. */
    internal var pick: String? = null

    internal var peek = false
    internal var barLeftAt = 0L
    internal var barSlide = 0f
    internal var barBelow = false
    internal var keysAlpha = 1f
    private var lastFrameAt = System.currentTimeMillis()
    internal var touchId: String? = null
    internal var touchUntil = 0L
    internal var glowId: String? = null
    internal var glowUntil = 0L
    private var shiftWas = false

    internal class Press(val id: String, val x: Float, val y: Float, val cycle: Boolean, val under: List<String>)

    internal class Slide(val axis: Int, val main0: Float, val target: FloatArray, val name: String)

    internal class Drag(val id: String, val px: Float, val py: Float, val start: HudBox, val slide: Slide?) {
        var box: HudBox = start
        val guidesX = ArrayList<Float>()
        val guidesY = ArrayList<Float>()
        var link: HudSnap.Attach? = null
        var keep = false
        var glue: Int? = null
    }

    internal var press: Press? = null
    internal var drag: Drag? = null

    private fun dragOverride(): Map<String, HudBox> = drag?.let { mapOf(it.id to it.box) } ?: emptyMap()

    /** Transforms before a scale-slider drag, pushed as one step on release. */
    private var sliderBefore: Map<String, HudTransform>? = null
    private var sliderHud: String? = null
    private var mouseDown = false

    // Panel rects of the last layout (SoulKit px, x0 y0 x1 y1), null = not shown or not taking input.
    internal var barRect: IntArray? = null
    internal var labelRect: IntArray? = null
    internal var handleRect: IntArray? = null
    internal var inspRect: IntArray? = null
    internal var cogRect: IntArray? = null
    internal var keysHome: IntArray? = null
    internal var pickBarRect: IntArray? = null
    internal var cogButton: IntArray? = null

    internal var scalingRect: IntArray? = null
        private set

    internal fun dirty() = tree.invalidate()

    internal fun shiftDown(): Boolean = minecraft?.hasShiftDown() == true

    private fun altDown(): Boolean = minecraft?.hasAltDown() == true

    init {
        tree.onEscape = { escape() }
    }

    override fun KitBuilder.build() {
        editorChrome(this@HudEditorScreen)
    }

    // ---------------------------------------------------------------- undo

    internal val history = EditorHistory()

    internal fun snapshot(): Map<String, HudTransform> = HudRegistry.all().associate { it.key to it.readTransform() }

    /** One undoable step; same-[key] steps in quick succession merge (scroll / nudge / steppers). */
    internal fun edit(key: String? = null, focus: String? = sel, change: () -> Unit) {
        val before = snapshot()
        val ks = edits.anchorKs()
        change()
        relayout()
        edits.rebaseFollowers(ks)
        relayout()
        history.push(before, snapshot(), key, focus)
        dirty()
    }

    private fun restore(state: Map<String, HudTransform>) {
        for ((id, t) in state) store.set(id, t)
        relayout()
        dirty()
    }

    internal fun undo() {
        val step = history.undo() ?: return
        restore(step.before)
        focusStep(step.focus)
    }

    internal fun redo() {
        val step = history.redo() ?: return
        restore(step.after)
        focusStep(step.focus)
    }

    /** Show what an undo/redo touched: select that HUD (switching tab). */
    private fun focusStep(focus: String?) {
        val h = focus?.let(::hud) ?: return
        if (!h.configuredOn()) return
        if (!HudEditor.showAll) activeTab = tabOf(h)
        sel = h.key
        dirty()
    }

    internal fun resetHuds(ids: List<String>) {
        for (id in ids) hud(id)?.let { store.set(id, it.defaultTransform()) }
    }

    // ---------------------------------------------------------------- frame

    //? if >=26.4 {
    /*override fun extractBackground(g: GuiGraphicsExtractor) {
        background(g)
    }

    override fun extractRenderState(g: GuiGraphicsExtractor) {
        beforeFrame(g, g.mouseX(), g.mouseY())
        super.extractRenderState(g)
    }
    *///?} else {
    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        background(g)
    }

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        beforeFrame(g, mouseX, mouseY)
        super.extractRenderState(g, mouseX, mouseY, partialTick)
    }
    //?}

    /** A light dim instead of the menu blur, so the game and its HUD stay readable underneath; subtitles still show. */
    private fun background(g: GuiGraphicsExtractor) {
        g.fill(0, 0, width, height, DIM)
        minecraft?.gui?.hud?.extractDeferredSubtitles()
    }

    /** Housekeeping, the bar's slide, the Controls fade and the backdrop, before the tree lays out and draws. */
    private fun beforeFrame(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val s = SoulUi.factor()
        val mx = mouseX / s
        val my = mouseY / s
        val now = System.currentTimeMillis()
        val dt = (now - lastFrameAt).coerceIn(0L, 100L).toFloat()
        lastFrameAt = now
        relayout()

        val tabs = tabs()
        val hasHotbar = layout.vanilla[VanillaIds.HOTBAR]?.hidden == false
        if (tabs != lastTabs || hasHotbar != hadHotbar) {
            if (lastTabs.isEmpty()) initialSelection = true
            lastTabs = tabs
            hadHotbar = hasHotbar
            if (activeTab !in tabs) activeTab = tabs.firstOrNull()
            dirty()
        }
        HudEditor.lastTab = activeTab
        if (initialSelection || sel?.let { hud(it)?.let(::inView) != true } == true) {
            sel = HudRegistry.all().firstOrNull(::inView)?.key
            initialSelection = false
            dirty()
        }
        if (sel == null && inspOpen) { inspOpen = false; dirty() }
        if (pick != null && (pick != sel || !inspOpen)) { pick = null; dirty() }
        val shift = shiftDown()
        if (cogOpen && shift != shiftWas) {
            shiftWas = shift
            dirty()
        }

        backdrop()?.let { b ->
            val r = b.frame(width, height)
            b.draw(g, r, mouseX, mouseY)
        }

        val slideBefore = barSlide
        updateBar(dt, mx, my)
        updateKeys(dt)
        if (barSlide != slideBefore) tree.requestLayout()
        if (drag == null) {
            val b = sel?.let(::box)
            val old = lastBox
            if (b != null && (old == null || b.x0 != old.x0 || b.y0 != old.y0 || b.w != old.w || b.h != old.h ||
                    !b.info.target.contentEquals(old.info.target) || b.info.hiddenTarget != old.info.hiddenTarget ||
                    b.info.flipped != old.info.flipped || b.info.clampX != old.info.clampX || b.info.clampY != old.info.clampY)) {
                if (inspOpen) dirty() else tree.requestLayout()
            }
            lastBox = b
        }
    }

    private var lastBox: HudBox? = null

    /** True when the point is on a visible panel that takes input (clicks and hover belong to it then). */
    internal fun onPanel(x: Float, y: Float): Boolean {
        fun within(r: IntArray?) = r != null && x >= r[0] && x <= r[2] && y >= r[1] && y <= r[3]
        return within(barRect) || within(handleRect) || (!inspOpen && within(labelRect)) || within(inspRect) || within(cogRect) || within(pickBarRect)
    }

    /** Whether the overlay reacts to the pointer (hover outlines, labels): nothing modal, dragged, pressed or under it. */
    internal fun free(x: Float, y: Float): Boolean =
        !tree.hasOverlay && drag == null && press == null && sliderBefore == null && !onPanel(x, y)

    // ---------------------------------------------------------------- top bar

    internal fun resetAll(): Boolean = shiftDown() || HudEditor.showAll

    /** An unpinned bar hides after the pointer leaves; a menu or keyboard navigation keeps it available. */
    private fun updateBar(dt: Float, mx: Float, my: Float) {
        val now = System.currentTimeMillis()
        val pinned = settings().barPinned
        if (!pinned) {
            val overBar = barRect?.let { mx >= it[0] && mx <= it[2] && my >= it[1] && my <= it[3] + 2 } == true
            val overHandle = handleRect?.let { mx >= it[0] && mx <= it[2] && my >= it[1] && my <= it[3] } == true
            if (overHandle && !peek) {
                peek = true
                dirty()
            }
            if (overBar || overHandle) barLeftAt = now
            if (peek && now - barLeftAt > BAR_HIDE_MS) {
                peek = false
                dirty()
            }
        }
        val away = !pinned && !peek && !cogOpen && !tree.hasOverlay && !tree.focusVisible
        val target = if (away) 1f else 0f
        val step = if (Motion.reduced) 1f else dt / SLIDE_MS
        val before = barSlide
        barSlide = if (barSlide < target) min(target, barSlide + step) else max(target, barSlide - step)
        // The handle shows (and the bar takes input) only at the ends of the slide.
        if ((before == 1f) != (barSlide == 1f) || (before == 0f) != (barSlide == 0f)) dirty()
    }

    /** Whether the bar's handle shows: unpinned, not peeking, the cog closed. */
    internal fun handleShown(): Boolean = !settings().barPinned && !peek && !cogOpen

    internal fun togglePin() {
        updateSettings { it.copy(barPinned = !it.barPinned) }
        // Unpinned with the pointer on it: it slides away once the pointer leaves.
        peek = !settings().barPinned
        barLeftAt = System.currentTimeMillis()
    }

    internal fun showHandleBar() {
        peek = true
        barLeftAt = System.currentTimeMillis()
        dirty()
    }

    internal fun chooseTab(tab: EditorTab?) {
        HudEditor.showAll = tab == null
        if (tab != null) activeTab = tab
        if (sel?.let(::hud)?.let(::inView) != true) sel = HudRegistry.all().firstOrNull(::inView)?.key
        closePopups()
        dirty()
    }

    internal fun confirmReset(all: Boolean) {
        cogOpen = false
        dirty()
        dismissTransientEditors()
        if (all) {
            tree.confirm(
                "Reset all HUDs",
                "Every HUD in every group goes back to its default position, size, anchor and font. Ctrl+Z undoes it.",
                "Reset all",
            ) { edit { resetHuds(HudRegistry.all().map { it.key }) } }
        } else {
            val tab = activeTab ?: return
            val title = tabTitle(tab)
            tree.confirm(
                "Reset $title",
                "Every $title HUD goes back to its default position, size, anchor and font. Hold Shift to reset all groups instead. Ctrl+Z undoes it.",
                "Reset",
            ) { edit { resetHuds(HudRegistry.all().filter { tabOf(it) == tab }.map { it.key }) } }
        }
    }

    // ---------------------------------------------------------------- Controls fade

    /** Fades the Controls out (and lets clicks through) while a HUD near it is dragged, pressed, scaled or nudged. */
    private fun updateKeys(dt: Float) {
        val r = keysHome
        val now = System.currentTimeMillis()
        val act = drag?.id ?: press?.id ?: touchId?.takeIf { now < touchUntil }
        val ab = act?.let { a -> drag?.box?.takeIf { drag?.id == a } ?: box(a) }
        val near = r != null && ab != null && ab.x0 < r[2] + KEYS_NEAR && ab.x1 > r[0] - KEYS_NEAR && ab.y0 < r[3] + KEYS_NEAR && ab.y1 > r[1] - KEYS_NEAR
        val target = if (near) 0f else 1f
        val step = if (Motion.reduced) 1f else dt / FADE_MS
        keysAlpha = if (keysAlpha < target) min(target, keysAlpha + step) else max(target, keysAlpha - step)
    }

    internal fun touch(id: String) {
        touchId = id
        touchUntil = System.currentTimeMillis() + KEYS_LINGER_MS
    }

    // ---------------------------------------------------------------- selection and inspector

    /** Right-click, Adjust or Enter opens the selection's inspector. */
    internal fun toggleInsp(id: String) {
        if (id != sel) commitInspectorFields()
        inspOpen = !(inspOpen && id == sel)
        sel = id
        dirty()
    }

    /** Select [id]; opens the inspector only with "Open settings when selecting". */
    internal fun select(id: String) {
        if (id != sel) commitInspectorFields()
        sel = id
        if (settings().openOnSelect) inspOpen = true
        dirty()
    }

    internal fun cycleSel(under: List<String>) {
        val next = EditorMath.cycle(visibleIds(), sel) { it in under } ?: return
        select(next)
    }

    internal fun closeInspector() {
        commitInspectorFields()
        inspOpen = false
        dirty()
    }

    internal fun togglePick(id: String) {
        pick = if (pick == null) id else null
        closePopups()
        dirty()
    }

    internal fun glow(id: String) {
        glowId = id
        glowUntil = System.currentTimeMillis() + GLOW_MS
    }

    /** Link icon on a HUD: detach, after a confirmation unless the player turned it off. */
    internal fun askDetach(id: String) {
        val link = hud(id)?.readTransform()?.link ?: return
        if (!settings().confirmDetach) {
            edit(focus = id) { edits.detach(id) }
            return
        }
        dismissTransientEditors()
        val n = name(id)
        val target = targetName(link.target)
        val dontAsk = state(false)
        tree.dialog(
            "Detach $n from $target?",
            "$n stays where it is but no longer moves with $target. Ctrl+Z undoes it.",
            actions = listOf(
                DialogAction("Cancel", DialogRole.CANCEL) { true },
                DialogAction("Detach", DialogRole.PRIMARY) {
                    if (dontAsk.peek()) updateSettings { it.copy(confirmDetach = false) }
                    edit(focus = id) { edits.detach(id) }
                    true
                },
            ),
        ) {
            checkbox(dontAsk.value, "Don't show this again") { dontAsk.value = it }
        }
    }

    internal fun openSettings(h: MovableHud) {
        val s = h.settingsScreen(this) ?: return
        commitFocusedField()
        minecraft?.setScreenAndShow(s)
    }

    // ---------------------------------------------------------------- number fields

    internal fun focusedField(): EditorField? = tree.focused as? EditorField

    private var fieldAtPress: EditorField? = null

    internal fun isEditing(f: EditorField): Boolean = fieldAtPress?.spec?.id == f.spec.id

    /** Applies [f]'s typed text (bad text applies nothing) and ends the edit; the field shows the live value again. */
    internal fun commitField(f: EditorField) {
        val text = f.typed
        if (tree.focused === f) tree.setFocus(null, false)
        if (text != f.value) EditorMath.parse(text)?.let { f.spec.commit(it) }
        f.resetText(f.spec.display())
        dirty()
    }

    internal fun commitFocusedField() {
        focusedField()?.let(::commitField)
    }

    /** Esc in a field: ends the edit without applying; the live value shows again. */
    internal fun revertField(f: EditorField) {
        tree.setFocus(null, false)
        f.resetText(f.spec.display())
    }

    private fun commitInspectorFields() {
        val f = focusedField() ?: return
        if (!f.spec.cog) commitField(f)
    }

    /** Commits the focused field, ends every edit and closes dropdowns (before a dialog opens). */
    internal fun dismissTransientEditors() {
        commitFocusedField()
        closePopups()
    }

    internal fun closePopups() {
        for (o in tree.openOverlays.toList()) if (!o.modal) tree.close(o.key)
    }

    internal fun modalOpen(): Boolean = tree.openOverlays.any { it.modal }

    // ---------------------------------------------------------------- scale slider

    /** A scale from the slider: live while dragging (one step on release), at once from the keyboard. */
    internal fun sliderScale(id: String, value: Float) {
        val next = EditorMath.sliderScale(value)
        val t = hud(id)?.readTransform() ?: return
        if (t.scale == next) return
        if (!mouseDown) {
            edit("scale:$id", id) { store.set(id, t.copy(scale = next)) }
            return
        }
        if (sliderBefore == null) {
            sliderBefore = snapshot()
            sliderHud = id
            // Do not move the track under a held pointer as the preview grows or flips.
            scalingRect = inspRect
        }
        store.set(id, t.copy(scale = next))
        relayout()
        dirty()
    }

    // ---------------------------------------------------------------- drag and snapping

    /** Snap lines on one axis: the edge-snap lines and centers, other HUDs, the vanilla HUD, the backdrop frame. */
    private fun snapTargets(moving: String, horizontal: Boolean): List<Float> {
        val len = if (horizontal) screenW else screenH
        val e = settings().edgeSnap.coerceIn(0f, len / 2f)
        val out = arrayListOf(e, len / 2f, len - e)
        fun add(r: FloatArray) {
            val a0 = if (horizontal) r[0] else r[1]
            val a1 = if (horizontal) r[2] else r[3]
            out.add(a0)
            out.add((a0 + a1) / 2f)
            out.add(a1)
        }
        for (id in visibleIds()) if (id != moving && !edits.dependsOn(id, moving)) box(id)?.let { add(it.rect()) }
        for (v in layout.vanilla.values) if (!v.hidden) add(v.rect)
        backdropFrame()?.let(::add)
        return out
    }

    private fun linkCandidates(id: String): List<HudSnap.Candidate> {
        val out = ArrayList<HudSnap.Candidate>()
        for (v in layout.vanilla.values) if (!v.hidden) out += HudSnap.Candidate(HudTargets.vanilla(v.id), v.rect)
        for (o in visibleIds()) if (o != id && !edits.dependsOn(o, id)) box(o)?.let { out += HudSnap.Candidate(HudTargets.hud(o), it.rect()) }
        return out
    }

    internal fun startDrag(p: Press) {
        val b = box(p.id) ?: return
        val link = hud(p.id)?.readTransform()?.link
        val m = if (link != null && b.info.linked) link.mainAxis else HudAxis.NONE
        val target = b.info.target
        val slide = if (m != HudAxis.NONE && target != null) Slide(m, if (m == HudAxis.X) b.x0 else b.y0, target, targetName(link!!.target)) else null
        drag = Drag(p.id, p.x, p.y, b, slide)
        closePopups()
        dirty()
    }

    internal fun dragTo(px: Float, py: Float) {
        val d = drag ?: return
        val sb = d.start
        val w = sb.w
        val h = sb.h
        // The dragged box can not leave the screen either.
        var x0 = (sb.x0 + (px - d.px)).coerceIn(0f, max(0f, screenW - w))
        var y0 = (sb.y0 + (py - d.py)).coerceIn(0f, max(0f, screenH - h))
        d.guidesX.clear()
        d.guidesY.clear()
        val snap = HudEditor.snap && !altDown()
        // Attached: moving along the target's edge keeps it attached (slide); UNLINK_PX off the edge detaches (or
        // attaches elsewhere). Near one of the target's edges on the slide axis it glues.
        val sl = if (snap) d.slide else null
        d.keep = false
        d.glue = null
        if (sl != null && abs((if (sl.axis == HudAxis.X) x0 else y0) - sl.main0) <= HudSnap.UNLINK_PX) {
            val t = sl.target
            if (sl.axis == HudAxis.X) {
                x0 = sl.main0
                val gl = HudSnap.glueSnap(y0, h, t[1], t[3])
                if (gl != null) {
                    y0 = gl[0]
                    d.glue = gl[1].toInt()
                    d.guidesY += gl[2]
                } else {
                    val s = HudSnap.snapAxis(y0, h, snapTargets(d.id, false), d.guidesY)
                    y0 += s ?: (HudSnap.whole(y0) - y0)
                }
            } else {
                y0 = sl.main0
                val gl = HudSnap.glueSnap(x0, w, t[0], t[2])
                if (gl != null) {
                    x0 = gl[0]
                    d.glue = gl[1].toInt()
                    d.guidesX += gl[2]
                } else {
                    val s = HudSnap.snapAxis(x0, w, snapTargets(d.id, true), d.guidesX)
                    x0 += s ?: (HudSnap.whole(x0) - x0)
                }
            }
            d.box = clampedBox(x0, y0, w, h)
            d.link = null
            d.keep = true
            return
        }
        // An attach wins over plain snapping on its axis: flush against the target plus the gap.
        var lk = if (snap) HudSnap.findLink(HudBox(x0, y0, w, h), linkCandidates(d.id), settings().linkGap) else null
        if (lk != null) {
            val r = lk.rect
            val gap = settings().linkGap
            val fy = if (lk.v == HudPlace.OUT_END) r[3] + gap else if (lk.v == HudPlace.OUT_START) r[1] - h - gap else null
            val fx = if (fy == null) (if (lk.h == HudPlace.OUT_END) r[2] + gap else r[0] - w - gap) else null
            if (fy != null && fy >= -0.01f && fy + h <= screenH + 0.01f) y0 = fy
            else if (fx != null && fx >= -0.01f && fx + w <= screenW + 0.01f) x0 = fx
            else lk = null
        }
        val vert = lk != null && (lk.v == HudPlace.OUT_START || lk.v == HudPlace.OUT_END)
        val horz = lk != null && !vert
        // Attached: the other axis glues to one of the target's edges when it is that close.
        val glue = if (lk == null) null else if (vert) HudSnap.glueSnap(x0, w, lk.rect[0], lk.rect[2]) else HudSnap.glueSnap(y0, h, lk.rect[1], lk.rect[3])
        if (glue != null) {
            if (vert) {
                x0 = glue[0]
                d.guidesX += glue[2]
            } else {
                y0 = glue[0]
                d.guidesY += glue[2]
            }
        }
        val freeX = !horz && !(glue != null && vert)
        val freeY = !vert && !(glue != null && horz)
        if (freeX) {
            val s = if (snap) HudSnap.snapAxis(x0, w, snapTargets(d.id, true), d.guidesX) else null
            x0 += s ?: (HudSnap.whole(x0) - x0)
        }
        if (freeY) {
            val s = if (snap) HudSnap.snapAxis(y0, h, snapTargets(d.id, false), d.guidesY) else null
            y0 += s ?: (HudSnap.whole(y0) - y0)
        }
        d.box = clampedBox(x0, y0, w, h)
        if (lk != null) {
            val r = lk.rect
            lk.glue = glue?.get(1)?.toInt()
            if (vert) lk.h = glue?.get(1)?.toInt() ?: HudSnap.alignAxis(x0, x0 + w, r[0], r[2])
            else lk.v = glue?.get(1)?.toInt() ?: HudSnap.alignAxis(y0, y0 + h, r[1], r[3])
        }
        d.link = lk
    }

    private fun clampedBox(x: Float, y: Float, w: Float, h: Float): HudBox =
        HudBox(x.coerceIn(0f, max(0f, screenW - w)), y.coerceIn(0f, max(0f, screenH - h)), w, h)

    private fun cancelDrag() {
        press = null
        drag = null
        relayout()
        dirty()
    }

    internal fun finishDrag() {
        val d = drag ?: return
        drag = null
        relayout()
        val id = d.id
        val b = d.box
        val slide = d.slide
        if (d.keep && slide != null) {
            edit(focus = id) { edits.placeAlong(id, b, slide.target) }
            return
        }
        val lk = d.link
        edit(focus = id) {
            if (lk != null) {
                edits.attachTo(id, lk.to, lk.rect, lk.h, lk.v, b)
                glow(id)
            } else {
                val t = hud(id)!!.readTransform().copy(link = null)
                store.set(id, HudLayout.screenFromBox(t, b, screenW, screenH, true))
            }
        }
    }

    // ---------------------------------------------------------------- pick mode

    internal class PickCandidate(val to: String, val name: String, val rect: FloatArray, val disabled: Boolean)

    /** The HUD (any tab) or vanilla element under the pointer, other than the picking HUD. */
    internal fun pickCandidateAt(x: Float, y: Float): PickCandidate? {
        val me = pick ?: return null
        val near = { o: String -> if (HudEditor.showAll || hud(o)?.let(::tabOf) == activeTab) 0 else 1 }
        for (o in hudsAt(x, y).sortedBy(near)) {
            if (o == me) continue
            val b = box(o) ?: continue
            return PickCandidate(HudTargets.hud(o), name(o), b.rect(), edits.dependsOn(o, me))
        }
        var best: PickCandidate? = null
        var bestA = Float.MAX_VALUE
        for (v in layout.vanilla.values) {
            val r = v.rect
            if (v.hidden || x < r[0] || x > r[2] || y < r[1] || y > r[3]) continue
            val a = (r[2] - r[0]) * (r[3] - r[1])
            if (a < bestA) {
                bestA = a
                best = PickCandidate(HudTargets.vanilla(v.id), v.name, r, false)
            }
        }
        return best
    }

    /** A click in pick mode: link to the candidate under the pointer (left button), else nothing. */
    internal fun pickAt(x: Float, y: Float, left: Boolean) {
        val c = if (left) pickCandidateAt(x, y) else null
        if (c == null || c.disabled) return
        val pid = pick ?: return
        pick = null
        edit(focus = pid) { if (edits.setLinkTarget(pid, c.to)) glow(pid) }
    }

    // ---------------------------------------------------------------- canvas input (from EditorCanvas)

    /** A button went down on the canvas (no panel under it); returns whether it starts a press that may drag. */
    internal fun canvasDown(fx: Float, fy: Float, button: Int): Boolean {
        val left = button == Keys.MOUSE_LEFT
        val right = button == Keys.MOUSE_RIGHT
        if (pick != null) {
            pickAt(fx, fy, left)
            return false
        }
        val under = hudsAt(fx, fy)
        if (under.isEmpty()) {
            if (left) {
                commitInspectorFields()
                sel = null
                dirty()
            }
            return false
        }
        val current = sel
        val target = if (current != null && current in under) current else under.first()
        val cycle = target == current && under.size > 1
        if (right) {
            toggleInsp(target)
            return false
        }
        select(target)
        if (!left) {
            if (cycle) cycleSel(under)
            return false
        }
        press = Press(target, fx, fy, cycle, under)
        return true
    }

    internal fun canvasDrag(fx: Float, fy: Float) {
        val p = press ?: return
        if (drag == null) {
            if (hypot((fx - p.x).toDouble(), (fy - p.y).toDouble()) < DRAG_START) return
            startDrag(p)
        }
        dragTo(fx, fy)
    }

    internal fun canvasUp() {
        val p = press
        press = null
        if (drag != null) finishDrag() else if (p != null && p.cycle) cycleSel(p.under)
        dirty()
    }

    /** The wheel over the canvas: scales the HUD under the pointer. */
    internal fun canvasScroll(fx: Float, fy: Float, dx: Float, dy: Float): Boolean {
        if (press != null || drag != null) return true
        val shift = shiftDown()
        // Some platforms turn Shift+wheel into a horizontal scroll; only the sign counts.
        val raw = if (dy != 0f) dy else if (shift) dx else 0f
        if (raw == 0f) return true
        val dir = if (raw > 0f) 1 else -1
        val id = hudsAt(fx, fy).firstOrNull() ?: return true
        select(id)
        touch(id)
        edit("scale:$id", id) {
            val t = hud(id)!!.readTransform()
            store.set(id, t.copy(scale = EditorMath.wheelScale(t.scale, dir, shift)))
        }
        return true
    }

    // ---------------------------------------------------------------- input

    private fun logical(v: Double): Float = (v / SoulUi.factor()).toFloat()

    private fun inside(r: IntArray?, x: Float, y: Float): Boolean = r != null && x >= r[0] && x <= r[2] && y >= r[1] && y <= r[3]

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val fx = logical(click.x())
        val fy = logical(click.y())
        fieldAtPress = focusedField()
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) mouseDown = true
        if (!modalOpen()) {
            focusedField()?.let { f ->
                val sy = f.y - tree.scrollAbove(f)
                if (!(fx >= f.x && fx <= f.x + f.w && fy >= sy && fy <= sy + EditorField.H)) commitField(f)
            }
            // The cog menu closes on any click outside it (its own button toggles it).
            if (cogOpen && !inside(cogRect, fx, fy) && !inside(cogButton, fx, fy)) {
                cogOpen = false
                dirty()
            }
            // Only the canvas takes other buttons than the left one; on a panel they do nothing.
            if (click.button() != InputConstants.MOUSE_BUTTON_LEFT && !tree.hasOverlay && onPanel(fx, fy)) return true
        }
        return super.mouseClicked(click, doubleClick)
    }

    override fun mouseReleased(click: MouseButtonEvent): Boolean {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) mouseDown = false
        val handled = super.mouseReleased(click)
        val before = sliderBefore
        if (before != null && !mouseDown) {
            history.push(before, snapshot(), null, sliderHud)
            sliderBefore = null
            sliderHud = null
            scalingRect = null
            dirty()
        }
        return handled
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double): Boolean {
        if (tree.hasOverlay) {
            tree.scroll(logical(mouseX), logical(mouseY), horizontal.toFloat(), vertical.toFloat())
            return true
        }
        if (pick != null) return true
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val key = event.key()
        val shift = event.hasShiftDown()
        if (tree.hasOverlay) return super.keyPressed(event)
        if (press != null) {
            if (key == InputConstants.KEY_ESCAPE) cancelDrag()
            return true
        }
        sliderBefore?.let { before ->
            if (key == InputConstants.KEY_ESCAPE) {
                tree.pointerUp(tree.pointerX, tree.pointerY, Keys.MOUSE_LEFT)
                sliderBefore = null
                sliderHud = null
                scalingRect = null
                restore(before)
            }
            return true
        }
        if (pick != null) {
            if (key == InputConstants.KEY_ESCAPE) escape()
            return true
        }
        if (key == InputConstants.KEY_F6) {
            if (focusedField() != null) commitFocusedField()
            else if (tree.focusVisible) tree.setFocus(null, false)
            else tree.moveFocus(if (shift) -1 else 1)
            return true
        }
        val field = focusedField()
        if (field != null) {
            if (key != InputConstants.KEY_TAB) return super.keyPressed(event)
            if (field.typed != field.value) EditorMath.parse(field.typed)?.let(field.spec.commit)
            field.resetText(field.spec.display())
        }
        if (key == InputConstants.KEY_TAB) {
            if (!event.hasControlDownWithQuirk() && (inspOpen || cogOpen || tree.focusVisible)) {
                tree.moveFocus(if (shift) -1 else 1)
                focusedField()?.selectAllText()
            } else {
                tree.setFocus(null, false)
                EditorMath.tabNext(visibleIds(), sel, shift)?.let(::select)
            }
            return true
        }
        if (event.hasControlDownWithQuirk()) {
            // The layout's letter, so Ctrl+Z/Y follow the player's keyboard layout.
            val letter = keyLetter(event)
            if (letter == 'z') {
                if (shift) redo() else undo()
                return true
            }
            if (letter == 'y') {
                redo()
                return true
            }
        }
        if (tree.focusVisible || tree.focused is Slider) return super.keyPressed(event)
        val id = sel
        if (id != null) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                if (!inspOpen) toggleInsp(id) else tree.moveFocus(1)
                return true
            }
            val dir = when (key) {
                InputConstants.KEY_LEFT -> 0
                InputConstants.KEY_RIGHT -> 1
                InputConstants.KEY_UP -> 2
                InputConstants.KEY_DOWN -> 3
                else -> -1
            }
            if (dir >= 0) {
                val d = EditorMath.nudge(dir, shift)
                touch(id)
                edit("nudge:$id", id) { edits.moveBy(id, d[0], d[1], false) }
                return true
            }
        }
        return super.keyPressed(event)
    }

    /** The letter [event]'s key types in the player's keyboard layout (QWERTZ's Z is Y's key), or null. */
    private fun keyLetter(event: KeyEvent): Char? {
        //? if >=26.3 {
        /*val code = event.keycode()
        if (code in 'a'.code..'z'.code) return code.toChar()
        *///?} else {
        val name = GLFW.glfwGetKeyName(event.key(), event.scancode())
        if (name != null && name.length == 1) return name[0].lowercaseChar()
        //?}
        return if (event.key() == InputConstants.KEY_Z) 'z' else if (event.key() == InputConstants.KEY_Y) 'y' else null
    }

    /** Esc with nothing focused: pick → cog → inspector → close (dropdowns and dialogs close before, in the tree). */
    private fun escape() {
        when {
            pick != null -> pick = null
            cogOpen -> cogOpen = false
            inspOpen -> inspOpen = false
            else -> {
                onClose()
                return
            }
        }
        dirty()
    }

    override fun inspectState(): Map<String, Any?> = linkedMapOf(
        "selected" to sel,
        "inspector" to inspOpen,
        "tab" to activeTab?.let { it.modId + "/" + it.groupId },
        "tabs" to tabs().map { it.modId + "/" + it.groupId },
        "showAll" to HudEditor.showAll,
        "snap" to HudEditor.snap,
        "toolbarBounds" to barRect?.toList(),
        "selectionBounds" to labelRect?.toList(),
        "inspectorBounds" to inspRect?.toList(),
        "pick" to pick,
        "cog" to cogOpen,
        "canUndo" to history.canUndo,
        "canRedo" to history.canRedo,
        "huds" to visibleIds().mapNotNull { id ->
            val b = box(id) ?: return@mapNotNull null
            linkedMapOf("id" to id, "name" to name(id), "x" to b.x0, "y" to b.y0, "w" to b.w, "h" to b.h, "scale" to hud(id)?.readTransform()?.scale)
        },
    )

    override fun isPauseScreen(): Boolean = false

    override fun onClose() {
        if (modalOpen()) {
            tree.closeTop()
            return
        }
        commitFocusedField()
        val target = parent
        if (target != null) Minecraft.getInstance().setScreenAndShow(target) else super.onClose()
    }

    internal companion object {
        const val BAR_HIDE_MS = 1400L
        const val SLIDE_MS = 220f
        const val FADE_MS = 180f
        const val KEYS_NEAR = 24f
        const val KEYS_LINGER_MS = 600L
        const val GLOW_MS = 900L
        const val DRAG_START = 2.0
        const val DIM = 0x36080A16
    }
}
