package com.soulreturns.soulkit.hud.tracker

import com.soulreturns.soulkit.hud.MovableHud
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.COLUMN_GAP
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.CONTROL
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.DETAIL
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.GAP
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.HEADER
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.PAD
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.ROW
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.ROW_STEP
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.SEPARATOR
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.TABS
import com.soulreturns.soulkit.hud.tracker.TrackerTheme.TINT
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.text.MsdfFont
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.text.SoulText
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Wrap
import com.soulreturns.soulkit.ui.draw
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import org.joml.Matrix3x2f
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A movable tracker with a live header, sortable rows and totals. [TrackerHudHost] adds controls in the
 * player's own inventory; other containers hide the tracker. Supply pure, cheap [TrackerSpec] callbacks:
 * the HUD and its editor may measure the panel several times before drawing it.
 */
public abstract class TrackerHud<T : Any>(
    modId: String,
    id: String,
    displayName: String,
    group: String,
) : MovableHud(modId, id, displayName, group) {
    /** What the panel shows. */
    public abstract val spec: TrackerSpec<T>

    /** The panel's UI state (tab, sort, filter, columns). */
    public abstract val settings: TrackerSettings

    /** Whether the panel draws its background card. */
    public abstract fun drawBackground(): Boolean

    /** Background fill, when [drawBackground]. */
    public abstract fun backgroundColor(): Int

    /** Panel metrics. */
    public companion object {
        /** Default height of the scrollable row viewport. */
        public const val LIST_HEIGHT: Float = 140f

        private const val ICON = 16
        private const val ITEM = 10
        private const val ITEM_GAP = 3
        private const val SCROLL_STEP = 10f
    }

    private val hover = TrackerHover()
    private var controls: TrackerControls<T>? = null
    private var measured: Frame? = null
    private var live: Frame? = null
    private var lastWidth = 0
    private var lastHeight = 0
    private var lastScale = 1f
    private var pressedRow: T? = null

    private val interactive: Boolean get() = TrackerHudHost.inventoryOpen && hover.expanded

    final override fun isEnabled(): Boolean = spec.isVisible() &&
        (TrackerHudHost.drawingOverlay || Minecraft.getInstance().gui.screen() !is AbstractContainerScreen<*>)

    final override fun isDrawn(): Boolean {
        if (!spec.isVisible()) return false
        val screen = Minecraft.getInstance().gui.screen()
        return screen !is AbstractContainerScreen<*> || screen is InventoryScreen
    }

    final override fun contentSize(preview: Boolean): Pair<Int, Int> {
        val frame = Frame(!preview && interactive)
        measured = frame
        return spec.width to frame.height
    }

    final override fun drawContent(g: GuiGraphicsExtractor, preview: Boolean) {
        val expanded = !preview && interactive
        val frame = measured?.takeIf { it.expanded == expanded } ?: Frame(expanded)
        measured = null
        if (!preview) {
            lastWidth = spec.width
            lastHeight = frame.height
            lastScale = readTransform().scale.coerceAtLeast(0.0001f)
            live = if (TrackerHudHost.inventoryOpen) frame else null
        }
        if (drawBackground()) {
            SoulPanel.draw(g, 0, 0, spec.width, frame.height, Tokens.Radius.TILE, backgroundColor(), Tokens.Border.WINDOW)
        }
        val mx = localX(TrackerHudHost.mouseX)
        val my = localY(TrackerHudHost.mouseY)
        frame.draw(g, mx, my)
        if (expanded) {
            val ui = controls ?: TrackerControls(spec, settings) { TrackerHudHost.askReset(this) }.also { controls = it }
            ui.update(frame.height, frame.headerHeight, frame.extraHeight, frame.variants, frame.visible, frame.sorts, frame.canReset)
            ui.tree.pointerMoved(mx, my)
            ui.tree.updateHover()
            ui.tree.draw(g)
        }
    }

    private fun localX(x: Float): Float = (x - drawnX) / lastScale
    private fun localY(y: Float): Float = (y - drawnY) / lastScale

    internal fun contains(x: Float, y: Float): Boolean =
        x >= drawnX && x < drawnX + lastWidth * lastScale && y >= drawnY && y < drawnY + lastHeight * lastScale

    internal fun updateHover(always: Boolean, inside: Boolean, held: Boolean, now: Long) {
        hover.update(always, inside, held || hasPopup || keyboardFocus, now)
        if (!hover.expanded) controls = null
    }

    internal fun collapse() {
        hover.clear()
        live = null
        measured = null
        pressedRow = null
        controls?.let {
            it.tree.closeTop()
            it.syncPopup()
            controls = null
        }
    }

    internal fun clearFocus() {
        controls?.tree?.setFocus(null, false)
    }

    internal fun dismissPopup() {
        val ui = controls ?: return
        if (ui.tree.hasOverlay) {
            ui.tree.closeTop()
            ui.syncPopup()
        }
    }

    internal fun confirmReset(tree: KitTree) {
        tree.confirmTrackerReset(spec, settings)
    }

    internal fun handlePress(x: Float, y: Float, button: Int, mods: Int): Boolean {
        val frame = live ?: return false
        val ui = controls ?: return false
        if (!contains(x, y) || !spec.isVisible()) return false
        val mx = localX(x)
        val my = localY(y)
        if (!ui.tree.pointerDown(mx, my, button, mods) && button == Keys.MOUSE_LEFT) pressedRow = frame.removableAt(mx, my)
        ui.syncPopup()
        // Disabled controls and the popup backdrop must not pass clicks to slots below the card.
        return true
    }

    internal fun handleDrag(x: Float, y: Float) {
        controls?.tree?.pointerDragged(localX(x), localY(y))
    }

    internal fun handleRelease(x: Float, y: Float, button: Int) {
        val row = pressedRow
        pressedRow = null
        if (!spec.isVisible()) {
            collapse()
            return
        }
        val mx = localX(x)
        val my = localY(y)
        controls?.let {
            it.tree.pointerUp(mx, my, button)
            it.syncPopup()
        }
        if (row != null && row == live?.removableAt(mx, my)) spec.onRowRemove?.invoke(row)
    }

    internal fun handleScroll(x: Float, y: Float, dx: Float, dy: Float): Boolean {
        val frame = live ?: return false
        if (!contains(x, y) || !spec.isVisible()) return false
        val mx = localX(x)
        val my = localY(y)
        val tree = controls?.tree
        if (tree != null && (tree.scroll(mx, my, dx, dy) || tree.hasOverlay)) return true
        if (frame.maxScroll <= 0 || mx < PAD || mx >= frame.right || my < frame.listTop || my >= frame.listBottom) return false
        val current = settings.scrollOffset
        val max = frame.maxScroll.toFloat()
        val next = (current.coerceIn(0f, max) - dy * SCROLL_STEP).coerceIn(0f, max)
        if (next != current) {
            settings.scrollOffset = next
            settings.markDirty()
        }
        return true
    }

    internal val hasPopup: Boolean get() = controls?.tree?.hasOverlay == true
    internal val keyboardFocus: Boolean get() = controls?.tree?.focusVisible == true

    internal fun handleKey(key: Int, mods: Int): Boolean {
        val ui = controls ?: return false
        if (!spec.isVisible()) return false
        val taken = ui.tree.key(key, mods)
        ui.syncPopup()
        return taken
    }

    internal fun handleKeyRelease(key: Int): Boolean = controls?.tree?.keyUp(key) == true

    private class Chip(val text: String, val width: Int, val color: Int, val line: Int, var x: Int = 0)

    /** One measurement and its draw share the same rows, labels and settings, including hit targets. */
    private inner class Frame(val expanded: Boolean) : LayoutContext {
        private val choice = fontChoiceIndex()
        private val shadow = textShadow()
        private val bold = MsdfFonts.semiboldFor(choice)
        private val body = if (boldFont()) bold else MsdfFonts.regularFor(choice)
        private val width = spec.width
        val right = width - PAD
        private val innerWidth = right - PAD
        private val tab = settings.tab
        private val scope = spec.tabLabel(tab)
        private val timer = spec.timerLine?.invoke()
        private val headerExtra = spec.headerExtra?.invoke().orEmpty()
        val headerHeight = HEADER + headerExtra.count { it.isNotEmpty() } * ROW_STEP
        private val tabsHeight = if (expanded && spec.tabs.size > 1) TABS + GAP else 0
        private val headerBottom = PAD + headerHeight + tabsHeight
        private val hidden = spec.hideList()
        private val banner = if (!hidden && spec.shouldOverrideList()) spec.listOverride?.invoke().orEmpty() else null
        val visible = spec.visibleColumns(settings)
        val sorts = spec.visibleSorts(visible)
        private val raw = if (hidden || banner != null) null else spec.rowsProvider(tab)
        private val filtered = settings.filter
        val variants = if (expanded || filtered.isNotEmpty()) spec.filterVariants() else emptyList()
        private val rows = orderedRows()
        private val empty = raw != null && rows.isEmpty()
        val canReset = (expanded || empty) && spec.canReset(tab, raw)
        private val emptyHint = when {
            !empty -> null
            !raw.isNullOrEmpty() -> "Change the filter or show all."
            tab == TrackerTab.Session && TrackerTab.Total in spec.tabs && spec.onResetSession != null && !canReset -> "Your all-time totals are safe."
            else -> null
        }
        private val emptyLabel = if (empty) {
            val message = if (raw.isNullOrEmpty()) spec.emptyText() else "No matching rows"
            Wrap.lines(message, innerWidth, Tokens.Type.BODY, this)
        } else emptyList()
        private val emptyHeight = ICON + GAP + emptyLabel.size * ROW_STEP + if (emptyHint != null) DETAIL + GAP else 0
        private val cellWidth = visible.sumOf { it.cellWidth.roundToInt() } + (visible.size - 1).coerceAtLeast(0) * COLUMN_GAP
        private val contentHeight = (rows.size * ROW_STEP - 1).coerceAtLeast(0)
        private val viewport = when {
            hidden -> 0
            banner != null -> spec.listHeight.roundToInt()
            spec.scrollableList() -> maxOf(spec.listHeight.roundToInt(), if (empty) emptyHeight else 0)
            empty -> emptyHeight + 2 * GAP
            else -> contentHeight
        }
        val listTop = headerBottom + if (hidden) 0 else SEPARATOR
        val listBottom = listTop + viewport
        val maxScroll = (contentHeight - viewport).coerceAtLeast(0)
        private val offset = settings.scrollOffset.coerceIn(0f, maxScroll.toFloat())
        private val firstRow = listTop + (viewport - contentHeight).coerceAtLeast(0) / 2 - offset.roundToInt()
        private val custom = if (raw != null) spec.chipOverride?.invoke() else null
        private val chips = if (raw != null && custom == null) summary() else emptyList()
        private val summaryHeight = when {
            custom != null -> SEPARATOR + ROW
            chips.isNotEmpty() -> SEPARATOR + (chips.last().line + 1) * DETAIL
            else -> 0
        }
        private val footerExtra = if (expanded) spec.footerExtra?.invoke().orEmpty() else emptyList()
        val extraHeight = footerExtra.count { it.isNotEmpty() } * (ROW + GAP)
        private val selectors = if (expanded) spec.footerSelects.count { it.options.isNotEmpty() } else 0
        private val footerRows = if (expanded) selectors + (if (variants.isEmpty()) 0 else 1) +
            (if (sorts.isEmpty() && spec.columns.isEmpty()) 0 else 1) + (if (spec.onResetSession == null) 0 else 1) else 0
        val height = listBottom + summaryHeight + extraHeight + footerRows * (CONTROL + GAP) + PAD

        private fun orderedRows(): List<T> {
            val source = raw ?: return emptyList()
            val filtering = variants.isNotEmpty() && filtered.isNotEmpty()
            if (!filtering && source.size < 2) return source
            val result = if (filtering) source.filterTo(ArrayList<T>()) { spec.filterPredicate(it, filtered) } else source.toMutableList()
            if (result.size > 1) {
                val order = sorts.activeSort(settings.sortId)?.comparator
                val byLabel = compareBy<T>(spec.rowLabel)
                result.sortWith(order?.then(byLabel) ?: byLabel)
            }
            return result
        }

        private fun summary(): List<Chip> {
            val columns = visible.filter { it.chipShouldRender() }
            if (columns.isEmpty()) return emptyList()
            val totals = LongArray(columns.size) { columns[it].totalValue(rows, tab) }
            val chips = ArrayList<Chip>(columns.size)
            var line = 0
            var start = PAD + measure(scope, Tokens.Type.DETAIL) + GAP
            var end = right
            for ((i, column) in columns.withIndex()) {
                val of = column.chipPercentageOfColumn
                val denominator = if (of == null) 0L else totals.getOrNull(columns.indexOfFirst { it.id == of }) ?: 0L
                val count = totals[i]
                val value = column.formatChipTotal(count)
                val percent = if (denominator > 0) String.format(Locale.ROOT, " (%.1f%%)", count * 100.0 / denominator) else ""
                val text = "$value ${column.chipLabel}$percent"
                val w = measure(text, Tokens.Type.DETAIL)
                if (end - w < start) {
                    line++
                    start = PAD
                    end = right
                }
                chips.add(Chip(text, w, if (column.isCaption) TINT else Tokens.Text.STRONG, line))
                end -= w + GAP
            }
            // Right-align each line as a group without reversing the consumer's column order.
            var cursor = right
            for (i in chips.indices.reversed()) {
                val chip = chips[i]
                if (i < chips.lastIndex && chip.line != chips[i + 1].line) cursor = right
                chip.x = cursor - chip.width
                cursor = chip.x - GAP
            }
            return chips
        }

        fun draw(g: GuiGraphicsExtractor, mx: Float, my: Float) {
            drawHeader(g)
            if (!hidden) {
                divider(g, headerBottom + GAP)
                if (banner != null) {
                    var y = listTop + (viewport - banner.size * ROW_STEP) / 2
                    for (line in banner) {
                        segments(g, line, y, centered = true)
                        y += ROW_STEP
                    }
                } else drawList(g, mx, my)
                if (summaryHeight > 0) {
                    divider(g, listBottom + GAP)
                    val top = listBottom + SEPARATOR
                    if (custom != null) segments(g, custom, top, font = bold) else {
                        label(g, scope, PAD, top + DETAIL / 2, Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                        for (chip in chips) {
                            label(g, chip.text, chip.x, top + chip.line * DETAIL + DETAIL / 2, Tokens.Type.DETAIL, chip.color)
                        }
                    }
                }
            }
            var y = listBottom + summaryHeight + selectors * (CONTROL + GAP)
            for (line in footerExtra) if (line.isNotEmpty()) {
                segments(g, line, y + GAP)
                y += ROW + GAP
            }
        }

        private fun drawHeader(g: GuiGraphicsExtractor) {
            val cy = PAD + HEADER / 2
            KitIcons.draw(g, spec.icon ?: KitIcons["chart"], PAD.toFloat(), PAD.toFloat(), ICON.toFloat(), TINT)
            val status = when {
                timer == null -> scope
                timer.paused -> "${timer.text} (Paused)"
                else -> timer.text
            }
            val statusX = right - measure(status, Tokens.Type.DETAIL)
            label(g, status, statusX, cy, Tokens.Type.DETAIL, if (timer?.paused == true) Tokens.State.WARN else Tokens.Text.SECONDARY)
            val titleX = PAD + ICON + COLUMN_GAP
            val title = spec.titleText?.invoke() ?: spec.title
            val showScope = timer != null && chips.isEmpty() && tabsHeight == 0
            val scopeWidth = if (showScope) measure(scope, Tokens.Type.DETAIL) + COLUMN_GAP else 0
            val shown = Wrap.ellipsize(title, statusX - titleX - scopeWidth - GAP, Tokens.Type.TITLE, this)
            label(g, shown, titleX, cy, Tokens.Type.TITLE, Tokens.Text.STRONG)
            if (showScope) label(g, scope, statusX - scopeWidth, cy, Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
            var y = PAD + HEADER
            for (line in headerExtra) if (line.isNotEmpty()) {
                segments(g, line, y, centered = true)
                y += ROW_STEP
            }
        }

        private fun drawList(g: GuiGraphicsExtractor, mx: Float, my: Float) {
            val clip = beginClip(g) ?: return
            try {
                if (empty) {
                    var y = listTop + (viewport - emptyHeight) / 2
                    KitIcons.draw(g, spec.icon ?: KitIcons["chart"], (width - ICON) / 2f, y.toFloat(), ICON.toFloat(), TINT, scissor = clip)
                    y += ICON + GAP
                    for (line in emptyLabel) {
                        label(g, line, (width - measure(line, Tokens.Type.BODY)) / 2, y + ROW / 2, Tokens.Type.BODY, Tokens.Text.PRIMARY, clip)
                        y += ROW_STEP
                    }
                    if (emptyHint != null) {
                        val hint = Wrap.ellipsize(emptyHint, innerWidth, Tokens.Type.DETAIL, this)
                        label(g, hint, (width - measure(hint, Tokens.Type.DETAIL)) / 2, y + GAP + DETAIL / 2, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, clip)
                    }
                } else {
                    val first = offset.toInt() / ROW_STEP
                    val last = minOf(rows.lastIndex, (listBottom - firstRow - 1) / ROW_STEP)
                    for (i in first..last) drawRow(g, rows[i], firstRow + i * ROW_STEP, clip, mx, my)
                }
            } finally {
                g.disableScissor()
            }
        }

        fun removableAt(x: Float, y: Float): T? {
            if (!expanded || spec.onRowRemove == null || x < PAD || x >= PAD + ROW || y < firstRow) return null
            val index = (y - firstRow).toInt() / ROW_STEP
            val ry = firstRow + index * ROW_STEP
            if (ry < listTop || ry + ROW > listBottom || y >= ry + ROW) return null
            return rows.getOrNull(index)
        }

        private fun drawRow(g: GuiGraphicsExtractor, row: T, y: Int, clip: ScreenRectangle, mx: Float, my: Float) {
            var x = PAD
            val cy = y + ROW / 2
            if (expanded && spec.onRowRemove != null) {
                val hovered = !hasPopup && removableAt(mx, my) === row
                KitIcons.draw(g, KitIcons["close"], x + 1f, y + 1f, 12f, if (hovered) Tokens.State.DANGER else Tokens.Text.SECONDARY, scissor = clip)
                x += ROW + ITEM_GAP
            }
            val icon = spec.rowIcon
            if (icon != null) {
                icon(row)?.takeUnless { it.isEmpty }?.let { stack ->
                    g.pose().pushMatrix()
                    g.pose().translate(x.toFloat(), cy - ITEM / 2f)
                    g.pose().scale(ITEM / 16f, ITEM / 16f)
                    g.fakeItem(stack, 0, 0)
                    g.pose().popMatrix()
                }
                x += ITEM + ITEM_GAP
            }
            val room = right - cellWidth - COLUMN_GAP - x
            if (room > 0) {
                val text = Wrap.ellipsize(spec.rowLabel(row), room, Tokens.Type.BODY, this)
                label(g, text, x, cy, Tokens.Type.BODY, spec.rowLabelColor(row), clip)
            }
            var end = right
            for (i in visible.indices.reversed()) {
                val column = visible[i]
                val w = column.cellWidth.roundToInt()
                val text = column.formatCell(column.cellValue(row, tab))
                val style = if (column.isCaption) Tokens.Type.DETAIL else Tokens.Type.BODY
                val font = if (column.isCaption) body else bold
                val measured = SoulText.width(text, style.size, font, fontChoice = choice)
                val size = if (measured > w && measured > 0) style.size * w / measured else style.size
                SoulText.drawVCentered(g, text, end - minOf(w, measured), cy, size, column.resolvedCellColor(), font,
                    shadow = shadow, scissor = clip, fontChoice = choice)
                end -= w + COLUMN_GAP
            }
        }

        private fun divider(g: GuiGraphicsExtractor, y: Int) {
            g.fill(PAD, y, right, y + 1, Tokens.Border.CONTROL)
        }

        private fun label(g: GuiGraphicsExtractor, text: String, x: Int, cy: Int, style: TypeStyle, color: Int, clip: ScreenRectangle? = null) {
            SoulText.drawVCentered(g, text, x, cy, style.size, color, if (style.bold) bold else body,
                shadow = shadow, scissor = clip, fontChoice = choice)
        }

        override fun textWidth(text: String, style: TypeStyle): Float = measure(text, style).toFloat()

        private fun measure(text: String, style: TypeStyle): Int =
            SoulText.width(text, style.size, if (style.bold) bold else body, fontChoice = choice)

        private fun segments(g: GuiGraphicsExtractor, line: TrackerSegments, y: Int, centered: Boolean = false, font: MsdfFont = body) {
            val size = Tokens.Type.BODY.size
            val w = line.sumOf { SoulText.width(it.first, size, font, fontChoice = choice) }
            val scale = if (w > innerWidth) innerWidth.toFloat() / w else 1f
            val x = if (centered) (width - (w * scale).roundToInt()) / 2 else PAD
            val pen = SoulText.Line(g, x, y + 3, size * scale, fontChoice = choice)
            for ((text, color) in line) pen.text(text, color, font, shadow)
        }

        // Clamp in local space before pushing the vanilla scissor. A zero-sized clip crashes the render pass.
        private fun beginClip(g: GuiGraphicsExtractor): ScreenRectangle? {
            val m = Matrix3x2f(g.pose())
            if (m.m00 <= 0f || m.m11 <= 0f) return null
            val x0 = maxOf(PAD, ceil(-m.m20 / m.m00).toInt())
            val y0 = maxOf(listTop, ceil(-m.m21 / m.m11).toInt())
            val x1 = minOf(right, floor((g.guiWidth() - m.m20) / m.m00).toInt())
            val y1 = minOf(listBottom, floor((g.guiHeight() - m.m21) / m.m11).toInt())
            if (x1 <= x0 || y1 <= y0) return null
            val clip = ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(m)
            if (clip.width <= 0 || clip.height <= 0) return null
            g.enableScissor(x0, y0, x1, y1)
            return clip
        }
    }
}
