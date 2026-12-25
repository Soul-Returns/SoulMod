package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.hud.HudTransform
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

/** The HUD editor's number rules (pure): scale steps, field steps, editor settings, formatting, selection walks. */
internal object EditorMath {
    const val SCALE_MIN = 0.25f
    const val SCALE_MAX = 4f
    const val EDGE_SNAP_MAX = 20f
    const val LINK_GAP_MAX = 40f

    /** Wheel over a HUD: ±0.1 (Shift 0.05), rounded to the step and to 0.01, kept in [SCALE_MIN]..[SCALE_MAX]. */
    fun wheelScale(scale: Float, dir: Int, shift: Boolean): Float {
        val step = if (shift) 0.05f else 0.1f
        val next = Math.round((scale + dir * step) / step) * step
        return (Math.round(next * 100f) / 100f).coerceIn(SCALE_MIN, SCALE_MAX)
    }

    /** The scale slider: 20 stops per unit. */
    fun sliderScale(value: Float): Float = (Math.round(value * 20f) / 20f).coerceIn(SCALE_MIN, SCALE_MAX)

    /** Largest five-percent step that fits both axes, subject to the editor's scale limits. */
    fun fitScale(w: Float, h: Float, screenW: Float, screenH: Float): Float =
        (floor(minOf(screenW / w, screenH / h) * 20f) / 20f).coerceIn(SCALE_MIN, SCALE_MAX)

    /** A typed scale: rounded to 0.01 and kept in range. */
    fun typedScale(value: Float): Float = (Math.round(value * 100f) / 100f).coerceIn(SCALE_MIN, SCALE_MAX)

    /** An editor setting (edge snap, link gap): half px within 0..[max]. */
    fun halfPx(value: Float, max: Float): Float = ((value * 2f).roundToInt() / 2f).coerceIn(0f, max)

    /** A stepper's next value: [value] moved by [dir] steps of [step], on the step grid. */
    fun bump(value: Float, dir: Int, step: Float): Float = Math.round((value + dir * step) / step) * step

    /** The step of a field: scale 0.1 (Shift 0.05), the rest 1 (Shift 10). */
    fun fieldStep(isScale: Boolean, shift: Boolean): Float = if (isScale) (if (shift) 0.05f else 0.1f) else if (shift) 10f else 1f

    /** A field's text as a number (`,` taken as `.`), or null. */
    fun parse(text: String): Float? = text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }

    /** [v] with at most two decimals and no trailing zeros. */
    fun fmt(v: Float): String {
        val r = (v * 100f).roundToInt() / 100f
        return if (r == r.toInt().toFloat()) r.toInt().toString() else String.format(Locale.ROOT, "%.2f", r).trimEnd('0').trimEnd('.')
    }

    /** A scale as shown in its field (`1.0`, `1.25`). */
    fun formatScale(v: Float): String {
        val s = String.format(Locale.ROOT, "%.2f", v).trimEnd('0')
        return if (s.endsWith('.')) s + "0" else s
    }

    /** HUDs under a point: [drawOrder] reversed (top-most first), the [selected] one first when it is under it. */
    fun stackAt(drawOrder: List<String>, selected: String?, under: (String) -> Boolean): List<String> {
        val ids = drawOrder.filter(under).asReversed()
        return if (selected != null && selected in ids) listOf(selected) + (ids - selected) else ids
    }

    /** The next overlapping HUD in stable reverse draw order, wrapping (independent of selection-on-top drawing). */
    fun cycle(drawOrder: List<String>, selected: String?, under: (String) -> Boolean): String? {
        val ids = drawOrder.asReversed().filter(under)
        if (ids.isEmpty()) return null
        return ids[(ids.indexOf(selected) + 1) % ids.size]
    }

    fun defaultTab(tabs: List<EditorTab>): EditorTab? = tabs.firstOrNull { it.groupId == "general" } ?: tabs.firstOrNull()

    fun adjacentTab(tabs: List<EditorTab>, current: EditorTab?, back: Boolean): EditorTab? {
        if (tabs.isEmpty()) return null
        val index = tabs.indexOf(current)
        if (index < 0) return if (back) tabs.last() else tabs.first()
        return tabs[(index + if (back) tabs.size - 1 else 1) % tabs.size]
    }

    /** Tab / Shift+Tab through the [visible] HUDs in registration order, wrapping; index 0 when nothing is selected. */
    fun tabNext(visible: List<String>, selected: String?, back: Boolean): String? {
        if (visible.isEmpty()) return null
        val i = visible.indexOf(selected)
        if (i < 0) return visible[0]
        return visible[(i + if (back) visible.size - 1 else 1) % visible.size]
    }

    /** An arrow key's nudge (1 px, Shift 10) as (dx, dy); [dir] 0 left, 1 right, 2 up, 3 down. */
    fun nudge(dir: Int, shift: Boolean): FloatArray {
        val step = if (shift) 10f else 1f
        return when (dir) {
            0 -> floatArrayOf(-step, 0f)
            1 -> floatArrayOf(step, 0f)
            2 -> floatArrayOf(0f, -step)
            else -> floatArrayOf(0f, step)
        }
    }
}

/**
 * The editor's undo and redo: one [Step] holds every HUD's transform before and after an edit and the HUD it touched.
 * Steps with the same non-null key within [MERGE_MS] merge (a wheel, nudge or stepper burst on one HUD is one step); a
 * step that changes nothing is dropped; a new step clears redo.
 */
internal class EditorHistory(private val clock: () -> Long = System::currentTimeMillis) {
    class Step(val before: Map<String, HudTransform>, var after: Map<String, HudTransform>, val key: String?, var at: Long, val focus: String?)

    private val undoStack = ArrayList<Step>()
    private val redoStack = ArrayList<Step>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Records an edit from [before] to [after]; returns whether anything was recorded. */
    fun push(before: Map<String, HudTransform>, after: Map<String, HudTransform>, key: String?, focus: String?): Boolean {
        if (before == after) return false
        val now = clock()
        val last = undoStack.lastOrNull()
        if (key != null && last != null && last.key == key && now - last.at < MERGE_MS) {
            last.after = after
            last.at = now
        } else {
            undoStack.add(Step(before, after, key, now, focus))
        }
        redoStack.clear()
        return true
    }

    /** The step to undo (its [Step.before] is to be restored), moved to redo; null when there is none. */
    fun undo(): Step? = undoStack.removeLastOrNull()?.also { redoStack.add(it) }

    /** The step to redo (its [Step.after] is to be restored), moved back to undo; null when there is none. */
    fun redo(): Step? = redoStack.removeLastOrNull()?.also { undoStack.add(it) }

    companion object {
        const val MERGE_MS = 800L
    }
}
