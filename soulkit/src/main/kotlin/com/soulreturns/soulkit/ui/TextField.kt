package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * A text input (the mock's `.fake` field): one line that scrolls sideways to keep the caret in view, or with
 * [multiline] a text area that wraps to its width and scrolls down inside [maxRows]. Typing, the editing keys and the
 * clipboard are [KitTextEdit]'s; a click places the caret, a drag, Shift+click or double click selects (a triple click
 * selects all, or the line in an area). Optional: a [placeholder], a leading [icon], a clear button, masked input
 * ([masked], with a reveal button), and an error state from [error] or [validator] (red ring, message under the field).
 *
 * Values flow in, changes flow out: [value] is the text of this build, [onChange] hears every edit. The text being
 * edited lives in the retained state, so a rebuild with the value the field reported keeps the caret; a value that
 * changed from outside replaces the text.
 */
public open class TextField(
    value: String,
    /** Called with the whole text after every edit. */
    public val onChange: (String) -> Unit,
    /** A text area: Enter inserts a newline, lines wrap, Up/Down move by visual line. */
    public val multiline: Boolean = false,
) : Node() {
    private val initial = value

    /** The state a bound field shows (`textField(state, …)`); null shows this build's text. */
    internal var source: KitState<String>? = null

    /** The text: this build's, or the bound state's current one. */
    public val value: String get() = source?.peek() ?: initial

    /** Dim text shown while the field is empty. */
    public var placeholder: String = ""

    /** An icon before the text, or null. */
    public var icon: KitIcon? = null

    /**
     * Fixed dim text right before the input that is not part of the value (a command field's `/`), or null. The caret and
     * the selection never enter it.
     */
    public var prefix: String? = null

    /** Draws dots instead of the characters; copy and cut are off. */
    public var masked: Boolean = false

    /** In [masked] mode, an eye button that shows the text while toggled. */
    public var revealable: Boolean = true

    /** Shows a clear button (x) while the single-line field holds text. */
    public var clearable: Boolean = true

    /** Most chars the text may hold. */
    public var maxLength: Int = Int.MAX_VALUE

    /** Shows the character count and finite [maxLength] at the end of a plain single-line input. */
    public var showLength: Boolean = false

    /** Keep error styling and narration but let the form display the message elsewhere. */
    public var externalError: Boolean = false

    /** Which code points may be typed (null: any printable one). */
    public var allow: ((Int) -> Boolean)? = null

    /** Guidance below the field, replaced by an error while the input is invalid. */
    public var hint: String? = null

    /** An error message from the caller (shown under the field, ring in red), or null. */
    public var error: String? = null

    /** Returns the problem with a text, or null when it is fine; checked as the player types. */
    public var validator: ((String) -> String?)? = null

    /** Called with valid text when Enter is pressed in a single-line field. */
    public var onSubmit: ((String) -> Unit)? = null

    /** Sees every key first (a palette's Up/Down/Enter); return true to take it. */
    public var onKey: ((key: Int, modifiers: Int) -> Boolean)? = null

    /** Takes focus (without the keyboard ring) the first time it is shown. */
    public var autoFocus: Boolean = false

    /** The type style of the text. */
    public var style: TypeStyle = Tokens.Type.BODY

    /** No box, ring or padding: the field is part of a larger surface (a palette's search line). */
    public var bare: Boolean = false

    /** Height of a single-line field's box in px. */
    public var fieldHeight: Int = FIELD_H

    /** Fewest rows a text area shows. */
    public var minRows: Int = 3

    /** Most rows a text area grows to before it scrolls. */
    public var maxRows: Int = 8

    override fun newState(): NodeState = TextFieldState()

    override fun accepts(state: NodeState): Boolean = state is TextFieldState

    private val st: TextFieldState get() = state as TextFieldState

    /** The editing model (text, caret, selection); valid once mounted. */
    protected val model: KitTextEdit get() = sync().edit

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled

    override val pressable: Boolean get() = enabled

    override val radius: Float get() = Tokens.Radius.CONTROL

    override val ringInsetBottom: Int get() = h - boxH()

    private val lineH: Int get() = lineHeightOf(style)

    private val padX: Int get() = if (bare) 0 else PAD_X

    // ---------------------------------------------------------------- value in

    private var synced = false

    /** The bound state changed (an edit's echo, or a write from outside): take the value in again. */
    override fun boundChanged() {
        synced = false
        drawVersion++
    }

    private fun sync(): TextFieldState {
        val s = st
        if (synced) return s
        synced = true
        val e = s.edit
        e.maxLength = maxLength
        e.multiline = multiline
        e.allow = allow
        e.secret = masked
        val last = s.lastValue
        if (last == null || value != last) {
            // A new value that is not the echo of what this field reported came from outside: it replaces the text,
            // unless the text already stands for it.
            val outside = last == null || value != s.echo
            s.echo = null
            if (outside && !represents(e.text) && e.text != value) e.reset(value)
        }
        s.lastValue = value
        if (autoFocus && !s.autoFocused && enabled && forced == null) {
            s.autoFocused = true
            tree?.setFocus(this, false)
        }
        return s
    }

    /** Whether [text] (being edited) already stands for [value], so a rebuild keeps it (a number field: "1." for 1). */
    protected open fun represents(text: String): Boolean = text == value

    /** The player changed the text to [text]; by default reports it through [onChange]. Overrides call [echo]. */
    protected open fun edited(text: String) {
        echo(text)
        onChange(text)
    }

    /** Notes [reported], the value string this field is about to report, so its echo in the next build keeps the text. */
    protected fun echo(reported: String) {
        sync().echo = reported
    }

    /** The problem with [text] to show under the field, or null. */
    protected open fun problem(text: String): String? = error ?: validator?.invoke(text)

    /** Optional action beside the current problem, such as restoring the last valid value. */
    protected open fun recoveryLabel(): String? = null

    /** Runs the action named by [recoveryLabel]. */
    protected open fun recover() {}

    /** Recheck a problem that changed independently of the text, for example after a commit attempt. */
    protected fun refreshProblem() {
        errFor = null
        drawVersion++
        tree?.requestLayout()
    }

    /** Focus left the field (a number field commits its text here). */
    protected open fun blurred() {}

    internal fun lostFocus() = blurred()

    /** Enter in a single-line field, before [onSubmit]; return true when the key is taken without [onSubmit]. */
    protected open fun submitted(): Boolean = false

    /** Up or Down ([dir] -1 or 1) in a single-line field; return true when taken (a number field steps). */
    protected open fun stepKey(dir: Int, modifiers: Int): Boolean = false

    /** The wheel over a single-line field; return true when taken. */
    protected open fun wheel(dy: Float): Boolean = false

    /**
     * Runs [block] on the model and reports what changed: a new text goes to [edited], any change redraws and restarts
     * the caret blink. Returns [block]'s result.
     */
    protected fun applyEdit(block: (KitTextEdit) -> Boolean): Boolean {
        val s = sync()
        val e = s.edit
        val before = e.text
        val v0 = e.version
        val taken = block(e)
        if (e.version != v0) {
            drawVersion++
            s.blinkStart = Motion.now()
            s.goalX = -1f
            if (e.text != before) {
                edited(e.text)
                val err = currentError()
                if (err != measuredError || err != null && recoveryLabel() != s.recovery ||
                    multiline && rowsFor(e.text) != s.rows
                ) tree?.requestLayout()
            }
        }
        return taken
    }

    /** The caret's index in the text being edited; 0 while the field is not shown. It stays put while focus is elsewhere. */
    public val caret: Int get() = if (retained == null) 0 else model.caret

    /**
     * Puts [text] at the caret, over the selection, as typing or pasting would (filtered the same way, reported through
     * [onChange], one undo step); the caret ends after it. For a toolbar next to the field (a code or placeholder inserted
     * where the player was typing): the caret keeps its place while the toolbar's button has focus. Returns the index the
     * text went to, or -1 when the field is not shown or nothing went in.
     */
    public fun insert(text: String): Int {
        if (retained == null) return -1
        var at = -1
        applyEdit { e ->
            val start = e.selectionStart
            if (e.insert(text)) at = start
            true
        }
        return at
    }

    /**
     * Replaces the characters [start] until [end] (clamped to the text) with [text], as [insert] does: a value put in
     * earlier and now picked again (a color code changed while its picker is open). The caret ends after it.
     */
    public fun replace(start: Int, end: Int, text: String) {
        if (retained == null) return
        applyEdit { e ->
            val n = e.text.length
            val a = start.coerceIn(0, n)
            e.select(a, end.coerceIn(a, n))
            if (text.isNotEmpty()) e.insert(text) else if (e.hasSelection) e.deleteBackward()
            true
        }
    }

    private var errFor: String? = null
    private var errText: String? = null

    /** The error shown now (cached per text). */
    public fun currentError(): String? {
        val t = sync().edit.text
        if (t !== errFor) {
            errFor = t
            errText = problem(t)
        }
        return errText
    }

    // ---------------------------------------------------------------- metrics

    private var mText: String? = null
    private var mWrap = -1
    private var mMask = false
    private var xs = FloatArray(1)
    private var starts = IntArray(1)
    private var ends = IntArray(1)
    private var widths = FloatArray(1)
    private var soft = BooleanArray(1)
    private var texts: Array<String> = arrayOf("")
    private var lineCount = 1

    private fun ctx(): LayoutContext = tree?.metrics ?: KitText.metrics

    private val showDots: Boolean get() = masked && (!showEye || !st.revealed)

    private fun prefixWidth(): Int = prefix?.let { ceil(ctx().textWidth(it, style)).toInt() + PREFIX_GAP } ?: 0

    private fun textLeft(): Int = x + padX + (if (icon != null) ICON + ICON_GAP else 0) + prefixWidth()

    private fun textRight(): Int = x + w - padX - trailingWidth() - if (trailingWidth() > 0) 4 else 0

    private fun viewW(): Int = (textRight() - textLeft()).coerceAtLeast(1)

    private fun rowsShown(): Int = if (multiline) lineCount.coerceIn(minRows, maxOf(minRows, maxRows)) else 1

    private fun boxH(): Int = if (multiline) rowsShown() * lineH + PAD_Y * 2 else fieldHeight

    private fun textTop(): Int = if (multiline) y + PAD_Y else y + (fieldHeight - lineH) / 2

    private fun metrics(wrapAt: Int = if (multiline) viewW() else Int.MAX_VALUE) {
        val text = sync().edit.text
        val dots = showDots
        if (text === mText && wrapAt == mWrap && dots == mMask) return
        mText = text
        mWrap = wrapAt
        mMask = dots
        val n = text.length
        if (xs.size < n + 1) xs = FloatArray(n + 1)
        val c = ctx()
        if (!multiline) {
            lineCount = 1
            starts[0] = 0
            ends[0] = n
            soft[0] = false
            texts[0] = text
            for (i in 0..n) xs[i] = if (dots) i * DOT_ADV.toFloat() else if (i == 0) 0f else c.textWidth(text.substring(0, i), style)
            widths[0] = xs[n]
            return
        }
        val breaks = EditLines.lines(text, wrapAt) { a, b -> c.textWidth(text.substring(a, b), style) }
        lineCount = breaks.size / 2
        if (starts.size < lineCount) {
            starts = IntArray(lineCount)
            ends = IntArray(lineCount)
            widths = FloatArray(lineCount)
            soft = BooleanArray(lineCount)
        }
        texts = Array(lineCount) { "" }
        for (k in 0 until lineCount) {
            val s = breaks[k * 2]
            val e = breaks[k * 2 + 1]
            starts[k] = s
            ends[k] = e
            soft[k] = k + 1 < lineCount && breaks[k * 2 + 2] == e
            val line = text.substring(s, e)
            texts[k] = line
            for (i in s..e) xs[i] = if (i == s) 0f else c.textWidth(line.substring(0, i - s), style)
            widths[k] = xs[e]
        }
    }

    private fun rowsFor(text: String): Int {
        if (!multiline || w <= 0) return st.rows
        val c = ctx()
        val lines = EditLines.lines(text, viewW()) { a, b -> c.textWidth(text.substring(a, b), style) }.size / 2
        return lines.coerceIn(minRows, maxOf(minRows, maxRows))
    }

    private fun lineOf(index: Int): Int {
        var lo = 0
        var hi = lineCount - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= index) lo = mid else hi = mid - 1
        }
        return lo
    }

    private fun xAt(line: Int, index: Int): Float = if (index >= ends[line]) widths[line] else xs[index]

    /** The last index the caret can take on [line]: a soft-wrapped line hands its end to the next one. */
    private fun lineLimit(line: Int): Int = if (soft[line]) maxOf(starts[line], ends[line] - 1) else ends[line]

    private fun indexAt(line: Int, lx: Float): Int {
        val s = starts[line]
        val e = lineLimit(line)
        var best = s
        var bestD = Float.MAX_VALUE
        for (i in s..e) {
            val dd = abs(xAt(line, i) - lx)
            if (dd < bestD) {
                bestD = dd
                best = i
            }
        }
        return best
    }

    private fun hit(px: Float, py: Float): Int {
        metrics()
        val s = st
        val line = if (multiline) floor((py - textTop() + s.scrollY) / lineH).toInt().coerceIn(0, lineCount - 1) else 0
        return indexAt(line, px - textLeft() + s.scrollX)
    }

    private fun reveal() {
        val s = st
        val e = s.edit
        val vw = viewW()
        if (e.version == s.revealedVersion && vw == s.revealedW) return
        s.revealedVersion = e.version
        s.revealedW = vw
        val line = lineOf(e.caret)
        if (!multiline) {
            val cx = xAt(0, e.caret)
            if (cx - s.scrollX > vw - 1) s.scrollX = cx - vw + 1
            if (cx < s.scrollX) s.scrollX = cx
            s.scrollX = s.scrollX.coerceIn(0f, maxOf(0f, widths[0] - vw + 1))
            return
        }
        s.scrollX = 0f
        val viewH = rowsShown() * lineH
        val top = line * lineH
        if (top < s.scrollY) s.scrollY = top.toFloat()
        if (top + lineH > s.scrollY + viewH) s.scrollY = (top + lineH - viewH).toFloat()
        s.scrollY = s.scrollY.coerceIn(0f, maxOf(0f, (lineCount * lineH - viewH).toFloat()))
    }

    // ---------------------------------------------------------------- layout

    private var measuredError: String? = null
    private var messageLines: List<String> = emptyList()
    private var actionBelow = false
    private var actions: List<FieldAction>? = null

    override val children: List<Node>
        get() {
            actions?.let { return it }
            if (retained == null) return emptyList()
            // Recreate the previous action before the tree restores keyboard focus by path.
            val initial = when {
                showEye && st.recovery != null -> listOf(FieldAction(true), FieldAction(false))
                showEye -> listOf(FieldAction(true))
                st.recovery != null -> listOf(FieldAction(false))
                else -> emptyList()
            }
            actions = initial
            return initial
        }

    private fun measureMessage(fw: Int, ctx: LayoutContext): Int {
        val err = currentError()
        measuredError = err
        val s = st
        val action = if (err != null && !externalError) recoveryLabel() else null
        if (action != s.recovery) {
            val previous = actions?.lastOrNull()?.takeUnless { it.eye }
            s.recovery = action
            if (action == null && previous != null) {
                actions = actions!!.dropLast(1)
                tree?.unmountLazy(previous)
            } else if (action != null && previous == null) {
                val child = FieldAction(false)
                actions = actions.orEmpty() + child
                tree?.mountLazy(child, this)
            } else if (previous != null) {
                previous.drawVersion++
            }
        }
        val message = if (externalError && err != null) null else err ?: hint
        if (message == null) {
            messageLines = emptyList()
            return 0
        }
        val available = (fw - 4).coerceAtLeast(1)
        messageLines = Wrap.lines(message, available, ERR_STYLE, ctx)
        val messageH = messageLines.size * lineHeightOf(ERR_STYLE)
        if (action == null) return ERR_GAP + messageH
        val child = actions!!.last()
        child.measure(available, UNBOUNDED, ctx)
        actionBelow = messageLines.size > 1 || ctx.textWidth(message, ERR_STYLE) + 10 + child.mw > available
        return ERR_GAP + if (actionBelow) messageH + ERR_GAP + child.mh else maxOf(messageH, child.mh)
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val s = sync()
        val fw = if (width >= 0) maxW else minOf(maxW, DEFAULT_W)
        var h: Int
        if (multiline) {
            val view = (fw - padX * 2 - (if (icon != null) ICON + ICON_GAP else 0) - prefixWidth()).coerceAtLeast(1)
            val text = s.edit.text
            val lines = EditLines.lines(text, view) { a, b -> ctx.textWidth(text.substring(a, b), style) }.size / 2
            s.rows = lines.coerceIn(minRows, maxOf(minRows, maxRows))
            h = s.rows * lineH + PAD_Y * 2
        } else {
            h = fieldHeight
        }
        return size(fw, h + measureMessage(fw, ctx))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = minOf(natural, MIN_W)

    override fun layoutContent(ctx: LayoutContext) {
        // A rebuild may keep the edited text; the new box may wrap it differently.
        mWrap = -1
        val buttons = actions ?: return
        for (i in buttons.indices) {
            val child = buttons[i]
            if (child.eye) {
                val side = minOf(EYE_W, fieldHeight, w)
                child.place(x + w - padX - side, y + (fieldHeight - side) / 2, side, side, ctx)
            } else {
                val left = if (actionBelow) x + 2 else x + w - 2 - child.mw
                child.place(left, y + h - child.mh, child.mw, child.mh, ctx)
            }
        }
    }

    // ---------------------------------------------------------------- drawing

    override fun dynamic(now: Long): Boolean {
        val s = retained as? TextFieldState ?: return false
        val focusedNow = s.focused && enabled
        if (focusedNow != s.wasFocused) return true
        if (focusedNow && forced == null && !Motion.reduced) return true
        return s.hovered && trailingWidth() > 0
    }

    override fun drawSelf(d: KitDraw) {
        val s = sync()
        val e = s.edit
        val t = d.theme
        val focusedNow = s.focused && enabled
        s.wasFocused = focusedNow
        s.active.to(if (focusedNow) 1f else 0f, Tokens.Motion.QUICK, now = d.now)
        metrics()
        reveal()
        val a = s.active.value(d.now)
        val hov = if (enabled) s.hover.value(d.now) else 0f
        val err = currentError()
        val bh = boxH()
        val x1 = x + w
        if (!bare) {
            val tone = if (err != null) t.stateDanger else t.accent
            val halo = a * (1f - s.focus.value(d.now))
            if (halo > 0.01f) {
                d.panel(x - 3, y - 3, x1 + 3, y + bh + 3, SoulPanel.outer(radius, 3f), 0, d.color(tone, Tokens.Glow.FOCUS.alpha * halo), 3f)
            }
            val ring = if (err != null) {
                Lerp.color(d.color(t.stateDanger, 0.7f), t.stateDanger, maxOf(a, hov))
            } else {
                Lerp.color(Lerp.color(t.borderControl, t.surfaceControlHover, hov), t.accent, a)
            }
            d.panel(x, y, x1, y + bh, radius, t.surfaceField, ring)
        }
        val ic = icon
        if (ic != null) {
            val iy = if (multiline) y + PAD_Y + (lineH - ICON) / 2f else y + (bh - ICON) / 2f
            d.icon(ic, (x + padX).toFloat(), iy, ICON.toFloat(), Lerp.color(t.textDim, t.accentLight, a))
        }
        val pre = prefix
        if (pre != null) {
            val py = if (multiline) (y + PAD_Y).toFloat() else textTop().toFloat()
            d.text(pre, (textLeft() - prefixWidth()).toFloat(), py, style, t.textSecondary)
        }
        val left = textLeft()
        val right = textRight()
        val outer = d.scissor
        val clipTop = if (multiline) y + 2 else y
        val clip = s.clip.clip(d, left - 1, clipTop, right - left + 2, (if (multiline) bh - 4 else bh), outer)
        if (clip != null) {
            d.scissor = clip
            drawText(d, s, e, left, right, clipTop, bh, focusedNow)
            d.scissor = outer
        }
        if (multiline && lineCount > rowsShown()) {
            val viewH = rowsShown() * lineH
            val total = lineCount * lineH
            val th = maxOf(12, viewH * viewH / total)
            val ty = y + PAD_Y + ((viewH - th) * (s.scrollY / (total - viewH))).toInt()
            d.panel(x1 - 4, ty, x1 - 2, ty + th, SoulPanel.PILL, d.color(t.textFaint))
        }
        val tw = trailingWidth()
        if (tw > 0) drawTrailing(d, x1 - padX - tw, y, x1 - padX, y + bh)
        val messageColor = if (err != null) t.stateDanger else t.textDim
        for (i in messageLines.indices) {
            d.text(messageLines[i], x + 2f, (y + bh + ERR_GAP + i * lineHeightOf(ERR_STYLE)).toFloat(), ERR_STYLE, messageColor)
        }
    }

    /** The placeholder or the text, its selection and the caret, inside the clip set by [drawSelf]. */
    private fun drawText(d: KitDraw, s: TextFieldState, e: KitTextEdit, left: Int, right: Int, clipTop: Int, bh: Int, focusedNow: Boolean) {
        val t = d.theme
        val top = textTop()
        val ox = left - s.scrollX
        val oy = top - s.scrollY
        if (e.text.isEmpty()) {
            if (placeholder.isNotEmpty()) d.text(placeholder, left.toFloat(), top.toFloat(), style, t.textDim)
        } else {
            if (e.hasSelection) {
                val selColor = if (focusedNow) d.color(t.accent, 0.38f) else d.color(t.textFaint, 0.5f)
                for (k in 0 until lineCount) {
                    val ly = oy + k * lineH
                    if (ly + lineH < clipTop || ly > y + bh) continue
                    val a0 = maxOf(e.selectionStart, starts[k])
                    val a1 = minOf(e.selectionEnd, ends[k])
                    if (a0 > a1 || e.selectionEnd < starts[k] || e.selectionStart > ends[k]) continue
                    val sx0 = xAt(k, a0)
                    var sx1 = xAt(k, a1)
                    // A selection running on past a hard line end shows a sliver for the newline.
                    if (e.selectionEnd > ends[k] && !soft[k]) sx1 += NEWLINE_W
                    if (sx1 <= sx0) continue
                    d.panel((ox + sx0).toInt(), ly.toInt(), ceil(ox + sx1).toInt(), (ly + lineH).toInt(), 2f, selColor)
                }
            }
            val color = if (enabled) t.textPrimary else t.textSecondary
            if (showDots) {
                val cy = top + lineH / 2
                val first = maxOf(0, ((s.scrollX - DOT_ADV) / DOT_ADV).toInt())
                val last = minOf(e.text.length, first + (right - left) / DOT_ADV + 3)
                for (i in first until last) {
                    val dx = (ox + i * DOT_ADV + 1).toInt()
                    d.panel(dx, cy - DOT / 2, dx + DOT, cy - DOT / 2 + DOT, SoulPanel.PILL, color)
                }
            } else {
                for (k in 0 until lineCount) {
                    val ly = oy + k * lineH
                    if (ly + lineH < clipTop || ly > y + bh) continue
                    d.text(texts[k], ox, ly, style, color)
                }
            }
        }
        val caretOn = focusedNow && (forced != null || Motion.reduced || ((d.now - s.blinkStart) / BLINK) % 2L == 0L)
        if (caretOn) {
            val k = lineOf(e.caret)
            val cx = (ox + xAt(k, e.caret)).toInt()
            val cy = (oy + k * lineH).toInt()
            d.panel(cx, cy + 1, cx + 1, cy + lineH - 1, 0f, t.accent)
        }
    }

    // ---------------------------------------------------------------- trailing buttons

    private val showClear: Boolean get() = clearable && !multiline && !bare && enabled && st.edit.text.isNotEmpty()

    private val showEye: Boolean get() = masked && revealable && !multiline

    private inner class FieldAction(val eye: Boolean) : Node() {
        private var lines: List<String> = emptyList()
        private val caption: String
            get() = if (!eye) st.recovery.orEmpty() else if (st.revealed) "Hide password" else "Show password"

        init {
            key = if (eye) "reveal" else "recover"
            onClick = {
                val host = this@TextField
                if (eye) {
                    st.revealed = !st.revealed
                    st.revealedVersion = -1
                    host.drawVersion++
                    drawVersion++
                    if (tree?.focusVisible == false) tree?.setFocus(host, false)
                } else {
                    recover()
                    tree?.setFocus(host, tree?.focusVisible == true)
                }
            }
        }

        override val focusable: Boolean get() = this@TextField.enabled && this@TextField.forced == null
        override val pressable: Boolean get() = focusable
        override val hoverable: Boolean get() = focusable
        override fun activate(): Boolean = focusable && super.activate()
        override fun narration(): String = named(caption, "button")

        override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
            if (eye) return size(EYE_W, EYE_W)
            lines = Wrap.lines(caption, maxW, ERR_STYLE, ctx)
            val width = minOf(maxW, ceil(ctx.textWidth(caption, ERR_STYLE)).toInt())
            return size(width, lines.size * lineHeightOf(ERR_STYLE))
        }

        override fun drawSelf(d: KitDraw) {
            val t = d.theme
            val hover = state.hover.value(d.now)
            if (eye) {
                d.panel(x, y, x + w, y + h, radius, d.color(t.surfaceIconNeutralHover, hover))
                d.icon(if (st.revealed) EYE_OFF_ICON else EYE_ICON, x + (w - ICON) / 2f, y + (h - ICON) / 2f,
                    ICON.toFloat(), Lerp.color(t.textDim, t.textStrong, hover))
            } else {
                val color = Lerp.color(t.accentLight, t.textStrong, hover)
                for (i in lines.indices) d.text(lines[i], x.toFloat(), (y + i * lineHeightOf(ERR_STYLE)).toFloat(), ERR_STYLE, color)
            }
        }
    }

    private var counted = -1
    private var countedMax = 0
    private var countText = ""
    private var countWidth = 0

    private fun counterWidth(): Int {
        if (!showLength || multiline || masked || bare || maxLength == Int.MAX_VALUE) return 0
        val length = st.edit.text.length
        if (length != counted || countedMax != maxLength) {
            counted = length
            countedMax = maxLength
            countText = "$length/$maxLength"
            countWidth = ceil(ctx().textWidth(countText, Tokens.Type.DETAIL)).toInt()
        }
        val slot = countWidth + if (showClear) 5 else 0
        return if (x + w - padX - slot - SLOT >= textLeft() + 28) slot else 0
    }

    /** Width in px reserved at the right end of the box (count, clear, reveal, a stepper). */
    protected open fun trailingWidth(): Int = counterWidth() + (if (showClear) SLOT else 0) + (if (showEye) EYE_W else 0)

    /** Draws the trailing buttons in ([x0], [y0])..([x1], [y1]). */
    protected open fun drawTrailing(d: KitDraw, x0: Int, y0: Int, x1: Int, y1: Int) {
        val mid = (y0 + y1) / 2f
        val count = counterWidth()
        if (count > 0) {
            d.text(countText, x0.toFloat(), mid - lineHeightOf(Tokens.Type.DETAIL) / 2f, Tokens.Type.DETAIL, d.theme.textDim)
        }
        if (showClear) slotIcon(d, CLOSE_ICON, x0 + count, mid, d.theme.textDim, d.theme.textStrong)
    }

    /** Draws [ic] centered in the [SLOT] wide slot at [sx], brighter while the pointer is over it. */
    internal fun slotIcon(d: KitDraw, ic: KitIcon, sx: Int, cy: Float, rest: Int, over: Int, size: Float = 11f) {
        val hot = d.hasPointer && state.hovered && d.pointerX >= sx && d.pointerX < sx + SLOT &&
            d.pointerY >= y && d.pointerY < y + boxH()
        d.icon(ic, sx + (SLOT - size) / 2f, cy - size / 2f, size, if (hot) over else rest)
    }

    /** A press on the trailing buttons at ([px], [py]); [x0] is their left edge. */
    protected open fun pressTrailing(px: Float, py: Float, x0: Int) {
        if (!showClear) return
        val left = x0 + counterWidth()
        if (px >= left && px < left + SLOT) applyEdit { it.replaceAll("") }
    }

    // ---------------------------------------------------------------- input

    override fun wantsPress(px: Float, py: Float): Boolean = enabled && py < y + boxH()

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        val s = sync()
        if (button != Keys.MOUSE_LEFT) return false
        val tw = trailingWidth()
        val tx = x + w - padX - tw
        if (tw > 0 && px >= tx) {
            pressTrailing(px, py, tx)
            return false
        }
        val idx = hit(px, py)
        val now = Motion.now()
        s.clicks = if (now - s.lastClick < DOUBLE_MS && abs(idx - s.clickIndex) <= 1) s.clicks + 1 else 1
        s.lastClick = now
        s.clickIndex = idx
        val shift = (tree?.pointerModifiers ?: 0) and Keys.SHIFT != 0
        applyEdit { e ->
            if (s.clicks == 2) {
                e.selectWordAt(idx)
            } else if (s.clicks >= 3) {
                if (multiline) {
                    val k = lineOf(idx)
                    e.select(starts[k], ends[k])
                } else {
                    e.selectAll()
                }
            } else {
                e.moveTo(idx, shift)
            }
            true
        }
        s.dragging = s.clicks == 1
        return true
    }

    override fun pointerDrag(px: Float, py: Float) {
        val s = st
        if (!s.dragging) return
        val idx = hit(px, py)
        applyEdit { it.moveTo(idx, true); true }
    }

    override fun pointerUp(px: Float, py: Float) {
        st.dragging = false
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        if (!enabled) return false
        if (!multiline) return wheel(dy)
        metrics()
        val s = st
        val viewH = rowsShown() * lineH
        val max = maxOf(0f, (lineCount * lineH - viewH).toFloat())
        if (max <= 0f || dy == 0f) return false
        val before = s.scrollY
        s.scrollY = (s.scrollY - dy * lineH * 3).coerceIn(0f, max)
        if (s.scrollY != before) drawVersion++
        return s.scrollY != before
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (!enabled) return false
        val s = sync()
        onKey?.let { if (it(key, modifiers)) return true }
        if (key == Keys.ENTER || key == Keys.KP_ENTER) {
            if (multiline) {
                applyEdit { it.insert("\n") }
                return true
            }
            val taken = submitted()
            if (currentError() != null) return true
            val submit = onSubmit ?: return taken
            submit(s.edit.text)
            return true
        }
        if (multiline) {
            metrics()
            val shift = modifiers and Keys.SHIFT != 0
            val ctrl = modifiers and (Keys.CTRL or Keys.SUPER) != 0
            if (key == Keys.UP || key == Keys.DOWN) {
                vertical(if (key == Keys.UP) -1 else 1, shift, 1)
                return true
            }
            if (key == Keys.PAGE_UP || key == Keys.PAGE_DOWN) {
                vertical(if (key == Keys.PAGE_UP) -1 else 1, shift, maxOf(1, rowsShown() - 1))
                return true
            }
            if ((key == Keys.HOME || key == Keys.END) && !ctrl) {
                val k = lineOf(s.edit.caret)
                applyEdit { it.moveTo(if (key == Keys.HOME) starts[k] else lineLimit(k), shift); true }
                return true
            }
        } else if (key == Keys.UP || key == Keys.DOWN) {
            return stepKey(if (key == Keys.UP) 1 else -1, modifiers)
        }
        return applyEdit { it.key(key, modifiers) }
    }

    private fun vertical(dir: Int, extend: Boolean, lines: Int) {
        val s = st
        val e = s.edit
        val k = lineOf(e.caret)
        val gx = if (s.goalX >= 0f) s.goalX else xAt(k, e.caret)
        val target = k + dir * lines
        val idx = if (target < 0) 0 else if (target >= lineCount) e.text.length else indexAt(target, gx)
        applyEdit { it.moveTo(idx, extend); true }
        s.goalX = gx
    }

    override fun char(codepoint: Int): Boolean {
        if (!enabled) return false
        return applyEdit { it.char(codepoint) }
    }

    override val takesText: Boolean get() = enabled

    override fun narration(): String {
        val e = sync().edit
        val kind = if (multiline) "text area" else if (masked) "password field" else "text field"
        val v = if (e.text.isEmpty()) "empty" else if (masked) "${e.text.length} characters" else e.text
        val message = currentError() ?: hint
        val s = named(label ?: placeholder, kind) + ", " + v
        return if (message == null) s else "$s, $message"
    }

    /** Sizes and timings of text inputs. */
    public companion object {
        /** Height of a single-line field. */
        public const val FIELD_H: Int = 30

        /** Natural width of a field that is not stretched or sized. */
        public const val DEFAULT_W: Int = 220

        /** Narrowest a field gives way to in a tight row. */
        public const val MIN_W: Int = 80

        /** Width of one trailing button slot. */
        public const val SLOT: Int = 16

        internal const val PAD_X = 10
        internal const val PAD_Y = 7
        internal const val ICON = 14
        internal const val EYE_W = 22
        internal const val ICON_GAP = 7
        internal const val PREFIX_GAP = 1
        internal const val ERR_GAP = 4
        internal const val DOT = 5
        internal const val DOT_ADV = 7
        internal const val NEWLINE_W = 4f
        internal const val BLINK = 530L
        internal const val DOUBLE_MS = 400L
        internal val CLOSE_ICON: KitIcon by lazy { KitIcons["close"] }
        internal val EYE_ICON: KitIcon by lazy { KitIcons["eye"] }
        internal val EYE_OFF_ICON: KitIcon by lazy { KitIcons["eyeoff"] }
        internal val ERR_STYLE: TypeStyle = Tokens.Type.SMALL
    }
}

/** What a [TextField] keeps across rebuilds: the editing model, scroll offsets, the focus look and click tracking. */
internal open class TextFieldState : NodeState() {
    /** The text being edited, with caret, selection and undo. */
    public val edit: KitTextEdit = KitTextEdit()

    /** 0..1: the focused look (accent ring, halo). */
    public val active: Tween = Tween(0f)

    internal var lastValue: String? = null
    internal var echo: String? = null
    internal var scrollX = 0f
    internal var scrollY = 0f
    internal var revealedVersion = -1
    internal var revealedW = -1
    internal var blinkStart = 0L
    internal var wasFocused = false
    internal var autoFocused = false
    internal var revealed = false
    internal var lastClick = 0L
    internal var clicks = 0
    internal var clickIndex = -1
    internal var goalX = -1f
    internal var dragging = false
    internal var rows = 1
    internal var recovery: String? = null
    internal val clip = ClipCache()

    override fun running(now: Long): Boolean = super.running(now) || active.running(now)
}

/** Visual lines of an edited text: pure line breaking that keeps every index (unlike [Wrap], which drops spaces). */
internal object EditLines {
    /**
     * Start and end index of each line of [text] at most [maxW] px wide, packed (start0, end0, start1, end1, …).
     * Lines break after a space (the space stays on the line before), a word longer than the line breaks where it
     * stops fitting, and a newline ends a line (it belongs to neither). [width] measures text[a, b).
     */
    fun lines(text: String, maxW: Int, width: (Int, Int) -> Float): IntArray {
        val out = ArrayList<Int>()
        var p = 0
        while (true) {
            val nl = text.indexOf('\n', p)
            val pe = if (nl < 0) text.length else nl
            var s = p
            while (true) {
                if (s >= pe || width(s, pe) <= maxW + 0.5f) {
                    out.add(s)
                    out.add(pe)
                    break
                }
                // The longest prefix that fits, by binary search (widths grow with length).
                var lo = s + 1
                var hi = pe
                while (lo < hi) {
                    val mid = (lo + hi + 1) / 2
                    if (width(s, mid) <= maxW + 0.5f) lo = mid else hi = mid - 1
                }
                var cut = lo
                if (cut < pe && text[cut] == ' ') {
                    cut++
                } else {
                    val space = text.lastIndexOf(' ', cut - 1)
                    if (space >= s && space + 1 > s) cut = space + 1
                }
                if (cut <= s) cut = s + 1
                out.add(s)
                out.add(cut)
                s = cut
            }
            if (nl < 0) break
            p = nl + 1
        }
        return out.toIntArray()
    }
}

// ---------------------------------------------------------------- DSL

/** A persistent label above [block]'s field, also used in narration. An error takes the place of [hint]. */
public fun KitBuilder.formField(label: String, hint: String? = null, block: KitBuilder.() -> TextField): Flex =
    column(gap = 4) {
        text(label, Tokens.Type.LABEL, wrap = true)
        block().also {
            it.label = label
            it.hint = hint
        }
    }

/** A single-line text field showing [value]; [onChange] hears every edit. */
public fun KitBuilder.textField(value: String, placeholder: String = "", icon: KitIcon? = null, onChange: (String) -> Unit): TextField =
    add(TextField(value, onChange).also { it.placeholder = placeholder; it.icon = icon })

/**
 * A single-line text field bound to [state]: it shows the state's text and writes every edit to it (then calls
 * [onChange], if given). Typing does not rebuild the page around it; only the field redraws, and scopes that read the
 * state rebuild (a list the field filters).
 */
public fun KitBuilder.textField(state: KitState<String>, placeholder: String = "", icon: KitIcon? = null, onChange: ((String) -> Unit)? = null): TextField =
    add(bound(TextField(state.peek(), boundWrite(state, onChange)), state).also { it.placeholder = placeholder; it.icon = icon })

/** A masked field (dots, an eye button to reveal, no copy). */
public fun KitBuilder.passwordField(value: String, placeholder: String = "", onChange: (String) -> Unit): TextField =
    add(TextField(value, onChange).also { it.placeholder = placeholder; it.masked = true; it.clearable = false })

/** A masked field bound to [state] (see the bound [textField]). */
public fun KitBuilder.passwordField(state: KitState<String>, placeholder: String = "", onChange: ((String) -> Unit)? = null): TextField =
    add(bound(TextField(state.peek(), boundWrite(state, onChange)), state).also { it.placeholder = placeholder; it.masked = true; it.clearable = false })

/** A text area: wraps to its width, grows from [minRows] to [maxRows] and then scrolls. */
public fun KitBuilder.textArea(value: String, placeholder: String = "", minRows: Int = 3, maxRows: Int = 8, onChange: (String) -> Unit): TextField =
    add(TextField(value, onChange, multiline = true).also { it.placeholder = placeholder; it.minRows = minRows; it.maxRows = maxRows; it.clearable = false })

/** A text area bound to [state] (see the bound [textField]). */
public fun KitBuilder.textArea(state: KitState<String>, placeholder: String = "", minRows: Int = 3, maxRows: Int = 8, onChange: ((String) -> Unit)? = null): TextField =
    add(
        bound(TextField(state.peek(), boundWrite(state, onChange), multiline = true), state)
            .also { it.placeholder = placeholder; it.minRows = minRows; it.maxRows = maxRows; it.clearable = false },
    )

private fun boundWrite(state: KitState<String>, onChange: ((String) -> Unit)?): (String) -> Unit = { v ->
    state.value = v
    onChange?.invoke(v)
}

private fun bound(field: TextField, state: KitState<String>): TextField {
    field.source = state
    field.bindState(state)
    return field
}

/** Checks the text as it is typed: [check] returns the problem to show under the field, or null. */
public fun <T : TextField> T.validate(check: (String) -> String?): T = apply { validator = check }

/** Shows [message] under the field and rings it in red (null: no error). */
public fun <T : TextField> T.invalid(message: String?): T = apply { error = message }

/** Caps the text at [n] chars. */
public fun <T : TextField> T.maxLength(n: Int): T = apply { maxLength = n }

/** Lets only code points [test] accepts be typed or pasted. */
public fun <T : TextField> T.allow(test: (Int) -> Boolean): T = apply { allow = test }

/** Runs [action] with valid text on Enter. */
public fun <T : TextField> T.onSubmit(action: (String) -> Unit): T = apply { onSubmit = action }
