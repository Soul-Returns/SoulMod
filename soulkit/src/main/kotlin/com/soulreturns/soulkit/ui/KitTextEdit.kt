package com.soulreturns.soulkit.ui

/**
 * The editing model behind SoulKit's text inputs: the [text], a [caret] and a selection [anchor], and the edits a
 * keyboard makes (typing, Backspace/Delete, word moves and word deletes with Ctrl or Alt, Home/End, Shift to extend,
 * Ctrl+A, copy/cut/paste through [KitClipboard], undo and redo). Pure: no drawing and no Minecraft, so it is unit-tested
 * on its own; [TextField] draws it.
 *
 * Indices are UTF-16 offsets into [text]; moves never stop inside a surrogate pair. Every change, to the text or the
 * caret, bumps [version].
 */
public class KitTextEdit(
    text: String = "",
    /** Most UTF-16 chars the text may hold; typing and pasting stop there. */
    public var maxLength: Int = Int.MAX_VALUE,
    /** Whether Enter and pasted line breaks become newlines (a text area); otherwise they become spaces. */
    public var multiline: Boolean = false,
) {
    /** Which code points may be typed or pasted (null: any printable one); rejected ones are dropped. */
    public var allow: ((Int) -> Boolean)? = null

    /** A masked field: copy and cut do nothing, and word moves jump over the whole text. */
    public var secret: Boolean = false

    /** The text. */
    public var text: String = clip(text)
        private set

    /** The caret, 0..[text].length; also the moving end of the selection. */
    public var caret: Int = this.text.length
        private set

    /** The fixed end of the selection; equal to [caret] when nothing is selected. */
    public var anchor: Int = caret
        private set

    /** Bumped on every change of the text, the caret or the selection. */
    public var version: Int = 0
        private set

    /** Start of the selection (the smaller of [caret] and [anchor]). */
    public val selectionStart: Int get() = minOf(caret, anchor)

    /** End of the selection. */
    public val selectionEnd: Int get() = maxOf(caret, anchor)

    /** Whether some text is selected. */
    public val hasSelection: Boolean get() = caret != anchor

    /** The selected text ("" when none). */
    public val selectedText: String get() = text.substring(selectionStart, selectionEnd)

    private class Snapshot(val text: String, val caret: Int, val anchor: Int)

    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private var lastKind = KIND_OTHER

    // ---------------------------------------------------------------- setting

    /**
     * Replaces the text from outside (a new value flowing in): the caret goes to the end, the selection and the undo
     * history are dropped. Nothing is filtered; only [maxLength] applies.
     */
    public fun reset(value: String) {
        text = clip(value)
        caret = text.length
        anchor = caret
        undoStack.clear()
        redoStack.clear()
        lastKind = KIND_OTHER
        version++
    }

    /** Replaces the whole text as one undoable edit (a stepper, a clear button), caret at the end. */
    public fun replaceAll(value: String): Boolean {
        val v = clip(value)
        if (v == text) return false
        remember(KIND_OTHER)
        text = v
        caret = v.length
        anchor = caret
        version++
        return true
    }

    private fun clip(value: String): String = if (value.length <= maxLength) value else value.substring(0, safeCut(value, maxLength))

    // ---------------------------------------------------------------- caret and selection

    /** Moves the caret to [index] (clamped, never inside a surrogate pair), extending the selection when [extend]. */
    public fun moveTo(index: Int, extend: Boolean = false) {
        val i = snap(index.coerceIn(0, text.length))
        if (i == caret && (extend || anchor == caret)) return
        caret = i
        if (!extend) anchor = i
        lastKind = KIND_OTHER
        version++
    }

    /** Selects [anchor]..[caret] (each clamped). */
    public fun select(anchor: Int, caret: Int) {
        val a = snap(anchor.coerceIn(0, text.length))
        val c = snap(caret.coerceIn(0, text.length))
        if (a == this.anchor && c == this.caret) return
        this.anchor = a
        this.caret = c
        lastKind = KIND_OTHER
        version++
    }

    /** Selects the whole text. */
    public fun selectAll(): Unit = select(0, text.length)

    /** Selects the word at [index] (a double click), or the run of spaces or the single symbol there. */
    public fun selectWordAt(index: Int) {
        val i = index.coerceIn(0, text.length)
        if (text.isEmpty()) return
        if (secret) return selectAll()
        // The char under the pointer: the one after the index, or the one before at the end of the text.
        val at = if (i < text.length) i else i - 1
        val c = text[at]
        var s = at
        var e = at + 1
        if (isWord(c)) {
            while (s > 0 && isWord(text[s - 1])) s--
            while (e < text.length && isWord(text[e])) e++
        } else if (c == ' ') {
            while (s > 0 && text[s - 1] == ' ') s--
            while (e < text.length && text[e] == ' ') e++
        } else if (c == '\n') {
            e = at
        }
        select(s, e)
    }

    /** The index a Ctrl+Left from [from] lands on: the start of the word before it. */
    public fun wordLeft(from: Int): Int {
        if (secret) return 0
        var i = from.coerceIn(0, text.length)
        while (i > 0 && !isWord(text[i - 1])) i--
        while (i > 0 && isWord(text[i - 1])) i--
        return i
    }

    /** The index a Ctrl+Right from [from] lands on: the end of the word after it. */
    public fun wordRight(from: Int): Int {
        if (secret) return text.length
        var i = from.coerceIn(0, text.length)
        while (i < text.length && !isWord(text[i])) i++
        while (i < text.length && isWord(text[i])) i++
        return i
    }

    /** One step left: a character, or a word when [word]; without [extend] a selection collapses to its start. */
    public fun moveLeft(extend: Boolean = false, word: Boolean = false) {
        if (!extend && hasSelection && !word) return moveTo(selectionStart)
        moveTo(if (word) wordLeft(caret) else previous(caret), extend)
    }

    /** One step right: a character, or a word when [word]; without [extend] a selection collapses to its end. */
    public fun moveRight(extend: Boolean = false, word: Boolean = false) {
        if (!extend && hasSelection && !word) return moveTo(selectionEnd)
        moveTo(if (word) wordRight(caret) else next(caret), extend)
    }

    /** To the start of the text. */
    public fun moveHome(extend: Boolean = false): Unit = moveTo(0, extend)

    /** To the end of the text. */
    public fun moveEnd(extend: Boolean = false): Unit = moveTo(text.length, extend)

    // ---------------------------------------------------------------- editing

    /**
     * Types or pastes [s] over the selection: line breaks become newlines in a [multiline] model and spaces otherwise,
     * tabs become spaces, other control characters and those [allow] rejects are dropped, and the rest is cut at
     * [maxLength]. Returns whether anything changed; input that is dropped whole leaves the selection alone.
     */
    public fun insert(s: String): Boolean = insert(s, KIND_OTHER)

    private fun insert(s: String, kind: Int): Boolean {
        val clean = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            var cp = s.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == '\r'.code) {
                // \r\n is one break; a lone \r is one too.
                if (i < s.length && s[i] == '\n') continue
                cp = '\n'.code
            }
            if (cp == '\n'.code && !multiline) cp = ' '.code
            if (cp == '\t'.code) cp = ' '.code
            if (cp != '\n'.code && (cp < 0x20 || cp == 0x7F)) continue
            val a = allow
            if (a != null && cp != '\n'.code && !a(cp)) continue
            clean.appendCodePoint(cp)
        }
        val room = maxLength - (text.length - (selectionEnd - selectionStart))
        if (room <= 0 || clean.isEmpty()) return false
        val add = if (clean.length <= room) clean.toString() else clean.substring(0, safeCut(clean, room))
        if (add.isEmpty()) return false
        remember(kind, add)
        val start = selectionStart
        text = text.substring(0, start) + add + text.substring(selectionEnd)
        caret = start + add.length
        anchor = caret
        version++
        return true
    }

    /** Backspace: deletes the selection, or the character (or with [word] the word) before the caret. */
    public fun deleteBackward(word: Boolean = false): Boolean {
        if (hasSelection) return deleteRange(selectionStart, selectionEnd, KIND_OTHER)
        if (caret == 0) return false
        return deleteRange(if (word) wordLeft(caret) else previous(caret), caret, KIND_DELETE)
    }

    /** Delete: deletes the selection, or the character (or with [word] the word) after the caret. */
    public fun deleteForward(word: Boolean = false): Boolean {
        if (hasSelection) return deleteRange(selectionStart, selectionEnd, KIND_OTHER)
        if (caret == text.length) return false
        return deleteRange(caret, if (word) wordRight(caret) else next(caret), KIND_DELETE)
    }

    private fun deleteRange(start: Int, end: Int, kind: Int): Boolean {
        if (end <= start) return false
        remember(kind)
        text = text.substring(0, start) + text.substring(end)
        caret = start
        anchor = start
        version++
        return true
    }

    // ---------------------------------------------------------------- clipboard

    /** Copies the selection to [KitClipboard]; false when nothing is selected or the model is [secret]. */
    public fun copy(): Boolean {
        if (!hasSelection || secret) return false
        KitClipboard.write(selectedText)
        return true
    }

    /** Copies and deletes the selection. */
    public fun cut(): Boolean {
        if (!copy()) return false
        return deleteRange(selectionStart, selectionEnd, KIND_OTHER)
    }

    /** Pastes [KitClipboard]'s text over the selection (filtered like [insert]). */
    public fun paste(): Boolean {
        val clip = KitClipboard.read()
        if (clip.isEmpty()) return false
        return insert(clip, KIND_OTHER)
    }

    // ---------------------------------------------------------------- undo

    /** Whether [undo] would change something. */
    public val canUndo: Boolean get() = undoStack.isNotEmpty()

    /** Whether [redo] would change something. */
    public val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Takes back the last edit (typing in a row is one edit, up to a space). */
    public fun undo(): Boolean {
        val s = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(Snapshot(text, caret, anchor))
        restore(s)
        return true
    }

    /** Does the last undone edit again. */
    public fun redo(): Boolean {
        val s = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(Snapshot(text, caret, anchor))
        restore(s)
        return true
    }

    private fun restore(s: Snapshot) {
        text = s.text
        caret = s.caret
        anchor = s.anchor
        lastKind = KIND_OTHER
        version++
    }

    /** Records the state before an edit of [kind]; typing (or deleting) in a row extends the last record. */
    private fun remember(kind: Int, typed: String = "") {
        redoStack.clear()
        // A space starts a new step, so undo takes back a word at a time.
        val continues = kind != KIND_OTHER && kind == lastKind && !hasSelection && !(kind == KIND_TYPE && typed == " ")
        lastKind = kind
        if (continues && undoStack.isNotEmpty()) return
        undoStack.addLast(Snapshot(text, caret, anchor))
        if (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
    }

    // ---------------------------------------------------------------- keyboard

    /**
     * The standard editing keys: arrows Left/Right (Ctrl or Alt: by word, Shift: extend), Home/End, Backspace/Delete
     * (Ctrl or Alt: a word), Ctrl+A/C/X/V, Ctrl+Z undo, Ctrl+Y or Ctrl+Shift+Z redo (Ctrl or Super). Up, Down and Enter
     * are the input's own. Returns whether the key is an editing key (also when it changed nothing, so Left at the
     * start does not move focus away).
     */
    public fun key(key: Int, modifiers: Int): Boolean {
        val shift = modifiers and Keys.SHIFT != 0
        val shortcut = modifiers and (Keys.CTRL or Keys.SUPER) != 0
        val word = modifiers and (Keys.CTRL or Keys.ALT) != 0
        if (key == Keys.LEFT) {
            moveLeft(shift, word)
            return true
        }
        if (key == Keys.RIGHT) {
            moveRight(shift, word)
            return true
        }
        if (key == Keys.HOME) {
            moveHome(shift)
            return true
        }
        if (key == Keys.END) {
            moveEnd(shift)
            return true
        }
        if (key == Keys.BACKSPACE) {
            deleteBackward(word)
            return true
        }
        if (key == Keys.DELETE) {
            deleteForward(word)
            return true
        }
        if (!shortcut) return false
        if (key == Keys.A) {
            selectAll()
            return true
        }
        if (key == Keys.A + ('C' - 'A')) return copy() || true
        if (key == Keys.A + ('X' - 'A')) return cut() || true
        if (key == Keys.A + ('V' - 'A')) return paste() || true
        if (key == Keys.A + ('Z' - 'A')) return (if (shift) redo() else undo()) || true
        if (key == Keys.A + ('Y' - 'A')) return redo() || true
        return false
    }

    /** A typed character: inserted over the selection. */
    public fun char(codepoint: Int): Boolean {
        if (!Character.isValidCodePoint(codepoint)) return false
        return insert(String(Character.toChars(codepoint)), KIND_TYPE)
    }

    // ---------------------------------------------------------------- helpers

    private fun previous(i: Int): Int {
        if (i <= 0) return 0
        return if (i >= 2 && Character.isLowSurrogate(text[i - 1]) && Character.isHighSurrogate(text[i - 2])) i - 2 else i - 1
    }

    private fun next(i: Int): Int {
        if (i >= text.length) return text.length
        return if (i + 1 < text.length && Character.isHighSurrogate(text[i]) && Character.isLowSurrogate(text[i + 1])) i + 2 else i + 1
    }

    private fun snap(i: Int): Int =
        if (i in 1 until text.length && Character.isLowSurrogate(text[i]) && Character.isHighSurrogate(text[i - 1])) i - 1 else i

    private companion object {
        const val KIND_OTHER = 0
        const val KIND_TYPE = 1
        const val KIND_DELETE = 2
        const val UNDO_LIMIT = 100

        fun isWord(c: Char): Boolean = Character.isLetterOrDigit(c) || c == '_'

        /** [n] or one less, so a cut never splits a surrogate pair. */
        fun safeCut(s: CharSequence, n: Int): Int = if (n in 1 until s.length && Character.isHighSurrogate(s[n - 1])) n - 1 else n
    }
}
